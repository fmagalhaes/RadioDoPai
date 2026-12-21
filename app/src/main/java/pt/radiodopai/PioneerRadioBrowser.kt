package pt.radiodopai

import android.content.SharedPreferences
import java.net.HttpURLConnection
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray

// A receiver needs the total number of entries before requesting pages. Keep a
// bounded snapshot of each query, so successive pages use the same ordering.
internal class PioneerRadioBrowser(
    private val prefs: SharedPreferences,
    private val fetch: (String, Map<String, String>) -> JSONArray = RadioBrowser::pioneerRequest,
    private val confirm: (Station) -> Unit = { station ->
        Feed(ConcurrentHashMap.newKeySet<HttpURLConnection>()) { !Thread.currentThread().isInterrupted }.probe(station)
    }
) : VtunerBrowser {
    private data class Cached<T>(val value: T, val expires: Long)

    private val categoryCache = mutableMapOf<VtunerCategoryType, Cached<List<VtunerCategory>>>()
    private val queries = LinkedHashMap<VtunerBrowserFilter, Cached<BrowserPage>>(16, 0.75f, true)
    private val known = LinkedHashMap<String, BrowserRadio>(200, 0.75f, true)
    private val recentPaths = LinkedHashMap<String, String>().apply {
        prefs.getString("pioneerBrowserPaths", "").orEmpty().split(',').filter(browserStationPath::matches).takeLast(2000).forEach { path ->
            put(vtunerStationId(path), path)
        }
    }

    private fun <T> cached(value: T) = Cached(value, System.nanoTime() + 10 * 60 * 1_000_000_000L)
    private fun <T> Cached<T>.fresh() = value.takeIf { System.nanoTime() < expires }

    @Synchronized
    override fun categories(type: VtunerCategoryType): List<VtunerCategory> {
        categoryCache[type]?.fresh()?.let { return it }
        val endpoint = when (type) {
            VtunerCategoryType.COUNTRY -> "countries"
            VtunerCategoryType.GENRE -> "tags"
            VtunerCategoryType.LANGUAGE -> "languages"
        }
        val rows = try {
            fetch(endpoint, mapOf("order" to "stationcount", "reverse" to "true", "hidebroken" to "true", "limit" to type.limit.toString()))
        } catch (e: Exception) {
            return categoryCache[type]?.value ?: throw e
        }
        val items = (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val count = row.optInt("stationcount").takeIf { it > 0 } ?: return@mapNotNull null
            val name = row.optString("name").trim()
            val key = if (type == VtunerCategoryType.COUNTRY) row.optString("iso_3166_1") else name
            if (key.isBlank() || key.length > 100 || key.any { it.isISOControl() } || (type == VtunerCategoryType.COUNTRY && !key.matches(Regex("[A-Z]{2}")))) return@mapNotNull null
            val title = when (type) {
                VtunerCategoryType.COUNTRY -> countryName(key)
                VtunerCategoryType.GENRE -> name.replaceFirstChar { it.titlecase(Locale.forLanguageTag("pt-PT")) }
                VtunerCategoryType.LANGUAGE -> row.optString("iso_639").takeIf { it.matches(Regex("[a-z]{2,3}")) }
                    ?.let { Locale(it).getDisplayLanguage(Locale.forLanguageTag("pt-PT")) } ?: name
            }
            VtunerCategory(key, title, count)
        }.distinctBy { it.key }.sortedWith(compareBy(java.text.Collator.getInstance(Locale.forLanguageTag("pt-PT"))) { it.title })
        categoryCache[type] = cached(items)
        return items
    }

    @Synchronized
    override fun radios(filter: VtunerBrowserFilter): VtunerBrowserPage {
        require(filter.country.isEmpty() || filter.country.matches(Regex("[A-Z]{2}")))
        val current = queries[filter]?.fresh() ?: run {
            val query = BrowserQuery(name = filter.name, country = filter.country, tag = filter.genre, flacOnly = filter.flacOnly, language = filter.language)
            val options = query.parameters(filter.offset, BROWSER_RESULT_LIMIT) + mapOf("tagExact" to "true", "languageExact" to "true")
            try {
                val rows = fetch("stations/search", options)
                val results = BrowserPage(browserRadios(parseBrowserStreams(rows)), (filter.offset + rows.length()).takeIf { rows.length() == BROWSER_RESULT_LIMIT })
                queries[filter] = cached(results)
                while (queries.size > 16) queries.remove(queries.keys.first())
                results
            } catch (e: Exception) {
                queries[filter]?.value ?: throw e
            }
        }
        val stations = current.radios.map { radio ->
            remember(radio)
            val candidate = radio.preferred.station()
            // A curated FLAC source can stand in for the corresponding MP3 record.
            // A discovered FLAC emission must retain FLAC even if its saved station uses MP3.
            existingBrowserRadio(radio)?.takeIf { candidate.format != "FLAC" || it.format == "FLAC" } ?: candidate
        }.distinctBy { it.path }
        saveRecentPaths()
        return VtunerBrowserPage(stations, current.nextOffset)
    }

    private fun remember(radio: BrowserRadio) {
        val path = radio.preferred.station().path
        known[path] = radio
        val id = vtunerStationId(path)
        recentPaths.remove(id)
        recentPaths[id] = path
        while (recentPaths.size > 2000) recentPaths.remove(recentPaths.keys.first())
        while (known.size > 2000) known.remove(known.keys.first())
    }

    private fun saveRecentPaths() {
        val value = recentPaths.values.joinToString(",")
        if (prefs.getString("pioneerBrowserPaths", "") != value) prefs.edit().putString("pioneerBrowserPaths", value).apply()
    }

    @Synchronized
    override fun resolveId(id: String): Station? = recentPaths[id]?.let(::resolve)

    @Synchronized
    override fun resolve(path: String): Station? {
        known[path]?.let { return it.preferred.station() }
        if (!browserStationPath.matches(path)) return null
        // A Pioneer favourite can retain the URL across app restarts. Re-resolve
        // the exact UUID and format using the directory, never a caller-supplied URL.
        val uuid = runCatching { UUID.fromString(path.removePrefix("rb-").substringBeforeLast('.')).toString() }.getOrNull() ?: return null
        if (!path.startsWith("rb-$uuid.") || path.substringAfterLast('.') !in setOf("flac", "mp3", "aac")) return null
        val result = parseBrowserStreams(fetch("stations/byuuid", mapOf("uuids" to uuid)))
            .firstOrNull { it.uuid == uuid && it.station().path == path } ?: return null
        val radio = browserRadios(listOf(result)).single()
        remember(radio)
        saveRecentPaths()
        return result.station()
    }

    override fun save(station: Station): Station {
        val radio = synchronized(this) { known[station.path] } ?: error("Estação indisponível")
        existingBrowserRadio(radio)?.let {
            if (station.format == "FLAC" && it.format != "FLAC") throw PreferredFormatUnavailable(it)
            return it
        }
        confirm(station)
        // The UUID exposed to the receiver is the preferred source. Store exactly
        // that confirmed source; the catalogue remains independent of the cache.
        return saveImportedRadio(prefs, ImportedRadio(radio.key, listOf(station)))
    }
}
