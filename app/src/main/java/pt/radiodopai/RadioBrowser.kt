package pt.radiodopai

import android.app.Application
import android.content.SharedPreferences
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val SAVED_RADIOS = "radioBrowserStations"
private const val PAGE_SIZE = 60
private const val BROWSER = "Radio Browser"

class RadioApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        importedRadios = readImportedRadios(getSharedPreferences(PREFS, 0))
    }
}

internal data class BrowserQuery(
    val name: String = "",
    val country: String = "",
    val tag: String = "",
    val flacOnly: Boolean = false,
    val popular: Boolean = true,
    val language: String = ""
) {
    fun parameters(offset: Int, limit: Int = PAGE_SIZE) = mapOf(
        "name" to name.trim(),
        "countrycode" to country,
        "tag" to tag.trim(),
        "language" to language.trim(),
        "codec" to if (flacOnly) "FLAC" else "",
        "hidebroken" to "true",
        "order" to if (popular) "clickcount" else "name",
        "reverse" to popular.toString(),
        "limit" to limit.toString(),
        "offset" to offset.toString()
    ).filterValues { it.isNotEmpty() }
}

internal data class BrowserStream(
    val uuid: String,
    val name: String,
    val source: String,
    val format: String,
    val bitrate: Int,
    val country: String,
    val homepage: String,
    val logo: String
) {
    // Only group records when the name, country and broadcaster site agree.
    // A name alone is insufficient to identify an international station.
    val key: String get() = if (homepage.isBlank()) uuid else "${normalizedName(name)}|$country|$homepage"

    fun station() = Station(
        displayName(name),
        "rb-$uuid.${format.lowercase(Locale.ROOT)}",
        source,
        if (country == "PT") PT else BROWSER,
        listOf(BROWSER, countryName(country)).filter { it.isNotEmpty() }.joinToString(" · "),
        logo
    )
}

internal fun countryName(code: String): String = if (code.isBlank()) "" else Locale("", code).getDisplayCountry(Locale.forLanguageTag("pt-PT"))

private val formatSuffix = Regex("(?:\\s|[-–·(])+?(?:(?:\\d+\\s*k(?:bps)?\\s+)?(?:flac|mp3|aac\\+?)(?:\\s+\\d+\\s*k(?:bps)?)?)\\)?$", RegexOption.IGNORE_CASE)
private fun displayName(name: String) = name.trim().replace(Regex("\\s+"), " ").replace(formatSuffix, "").trim().ifEmpty { name.trim() }
private fun normalizedName(name: String) = displayName(name).lowercase(Locale.ROOT)

// Local broadcasters often include their FM frequency in directory names.
private fun portugueseRadioName(name: String) = normalizedName(name).replace(Regex("\\s+\\d{2,3}[.,]\\d(?:\\s*mhz|\\s*fm)?$"), "").trim()

internal fun webAddress(value: String): String? = runCatching {
    val uri = URI(value.trim())
    require(uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null)
    uri.toASCIIString()
}.getOrNull()

internal fun parseBrowserStreams(json: JSONArray): List<BrowserStream> = (0 until json.length()).mapNotNull { index ->
    val row = json.optJSONObject(index) ?: return@mapNotNull null
    val uuid = runCatching { UUID.fromString(row.optString("stationuuid")).toString() }.getOrNull() ?: return@mapNotNull null
    val format = when (row.optString("codec").uppercase(Locale.ROOT)) {
        "FLAC" -> "FLAC"
        "AAC", "AAC+", "HE-AAC" -> "AAC"
        "MP3" -> "MP3"
        else -> return@mapNotNull null
    }
    if (row.optInt("lastcheckok") != 1 || row.optInt("hls") != 0) return@mapNotNull null
    val source = webAddress(row.optString("url_resolved")) ?: webAddress(row.optString("url")) ?: return@mapNotNull null
    if (URI(source).path.endsWith(".m3u8", true)) return@mapNotNull null
    val name = row.optString("name").filterNot { it.isISOControl() }.trim().take(200).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    val homepage = webAddress(row.optString("homepage"))?.let { URI(it) }?.let {
        it.host.lowercase(Locale.ROOT).removePrefix("www.") + it.path.trimEnd('/')
    }.orEmpty()
    BrowserStream(
        uuid,
        name,
        source,
        format,
        row.optInt("bitrate"),
        row.optString("countrycode").uppercase(Locale.ROOT),
        homepage,
        webAddress(row.optString("favicon"))?.takeIf { it.startsWith("https://") }.orEmpty()
    )
}

internal data class BrowserRadio(val key: String, val streams: List<BrowserStream>) {
    val preferred get() = streams.first()
}

internal fun browserRadios(streams: List<BrowserStream>): List<BrowserRadio> = streams.groupBy { it.key }.map { (key, variants) ->
    BrowserRadio(
        key,
        variants.distinctBy { it.uuid }.sortedWith(
            compareBy<BrowserStream> {
                when (it.format) {
                    "FLAC" -> 0
                    "AAC" -> 1
                    else -> 2
                }
            }.thenByDescending { it.bitrate }.thenBy { it.uuid }
        )
    )
}

internal data class BrowserPage(val radios: List<BrowserRadio>, val nextOffset: Int?)

internal object RadioBrowser {
    private val mirrors = listOf("de1.api.radio-browser.info", "de2.api.radio-browser.info", "all.api.radio-browser.info")

    private fun search(parameters: Map<String, String>): JSONArray = request("stations/search", parameters)

    internal fun pioneerRequest(endpoint: String, parameters: Map<String, String>): JSONArray =
        request(endpoint, parameters, pioneer = true)

    private fun request(endpoint: String, parameters: Map<String, String>, pioneer: Boolean = false): JSONArray {
        require(endpoint in setOf("stations/search", "stations/byuuid", "countries", "tags", "languages"))
        val query = parameters.entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }
        var failure: Exception? = null
        for (mirror in if (pioneer) mirrors.take(2) else mirrors) {
            try {
                val connection = URL("https://$mirror/json/$endpoint?$query").openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = if (pioneer) 3000 else 5000
                    connection.readTimeout = if (pioneer) 4500 else 8000
                    connection.instanceFollowRedirects = false
                    connection.setRequestProperty("User-Agent", "RadioDoPai/0.3 (Android)")
                    connection.setRequestProperty("Accept", "application/json")
                    check(connection.responseCode == 200)
                    val data = connection.inputStream.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            check(output.size() + count <= 2 * 1024 * 1024)
                            output.write(buffer, 0, count)
                        }
                        output.toString("UTF-8")
                    }
                    return JSONArray(data)
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                failure = e
            }
        }
        throw IllegalStateException("Radio Browser indisponível", failure)
    }

    suspend fun find(query: BrowserQuery, offset: Int): BrowserPage = withContext(Dispatchers.IO) {
        val rows = search(query.parameters(offset))
        BrowserPage(browserRadios(parseBrowserStreams(rows)), (offset + rows.length()).takeIf { rows.length() == PAGE_SIZE })
    }

    suspend fun prepare(radio: BrowserRadio): ImportedRadio = withContext(Dispatchers.IO) {
        // A FLAC-only search omits the other formats. Look for related records
        // before import, without merging stations belonging to different broadcasters.
        val related = runCatching {
            parseBrowserStreams(search(BrowserQuery(name = normalizedName(radio.preferred.name), country = radio.preferred.country).parameters(0)))
                .filter { it.key == radio.key }
        }.getOrDefault(emptyList())
        val formats = browserRadios(radio.streams + related).single().streams.groupBy { it.format }.values.toList()
        val job = currentCoroutineContext()
        val feed = Feed(ConcurrentHashMap.newKeySet<HttpURLConnection>()) { job.isActive }
        fun confirmed(variants: List<BrowserStream>): Station? = variants.take(3).firstNotNullOfOrNull { stream ->
            job.ensureActive()
            stream.station().takeIf { runCatching { feed.probe(it) }.isSuccess }
        }
        // If no source of the preferred format works, preserve the user's quality choice.
        val preferred = requireNotNull(confirmed(formats.first()))
        val alternatives = formats.drop(1).mapNotNull(::confirmed)
        ImportedRadio(radio.key, listOf(preferred) + alternatives)
    }
}

// The directory sometimes records the HTTP version of the same stream already
// present in the curated catalogue as HTTPS. Keep its original path and source.
internal fun streamKey(address: String): String = runCatching {
    val uri = URI(address)
    val port = uri.port.takeUnless { it in listOf(-1, 80, 443) }?.let { ":$it" }.orEmpty()
    uri.host.lowercase(Locale.ROOT) + port + uri.rawPath.trimEnd('/') + uri.rawQuery?.let { "?$it" }.orEmpty()
}.getOrDefault(address)

private fun matchingStation(key: String, candidates: List<Station>): Station? {
    val sources = candidates.map { streamKey(it.source) }.toSet()
    val paths = candidates.map { it.path }.toSet()
    val portugueseNames = candidates.filter { it.group == PT }.map { portugueseRadioName(it.name) }.toSet()
    return importedRadios.firstOrNull { it.key == key }?.preferred ?: stations.firstOrNull { station ->
        val sameSource = stationFormats(station).any { it.path in paths || streamKey(it.source) in sources }
        val curatedPortuguese = !station.isImported && (station.group == PT || station.path == "smooth.aac")
        val sameName = curatedPortuguese && portugueseRadioName(station.name) in portugueseNames
        !station.isLocal && (sameSource || sameName)
    }
}

internal fun existingBrowserRadio(radio: BrowserRadio): Station? = matchingStation(radio.key, radio.streams.map { it.station() })

internal class PreferredFormatUnavailable(val saved: Station) : IllegalStateException()

internal fun readImportedRadios(prefs: SharedPreferences): List<ImportedRadio> = runCatching {
    val rows = JSONArray(prefs.getString(SAVED_RADIOS, "[]"))
    (0 until rows.length()).mapNotNull { index ->
        val row = rows.getJSONObject(index)
        val streams = row.getJSONArray("streams")
        val values = (0 until streams.length()).map { i ->
            val stream = streams.getJSONObject(i)
            Station(
                stream.getString("name"),
                stream.getString("path"),
                stream.getString("source"),
                stream.getString("group"),
                stream.optString("description"),
                stream.optString("logo")
            )
        }
        values.takeIf { it.isNotEmpty() }?.let { ImportedRadio(row.getString("key"), it) }
    }
}.getOrDefault(emptyList())

@Synchronized
internal fun saveImportedRadio(prefs: SharedPreferences, radio: ImportedRadio): Station {
    matchingStation(radio.key, radio.streams)?.let {
        if (radio.preferred.format == "FLAC" && it.format != "FLAC") throw PreferredFormatUnavailable(it)
        return it
    }
    persistImportedRadios(prefs, importedRadios + radio)
    return radio.preferred
}

private fun persistImportedRadios(prefs: SharedPreferences, next: List<ImportedRadio>) {
    val rows = JSONArray()
    for (entry in next) {
        val streams = JSONArray()
        for (stream in entry.streams) {
            streams.put(
                JSONObject().put("name", stream.name).put("path", stream.path).put("source", stream.source)
                    .put("group", stream.group).put("description", stream.description).put("logo", stream.logoUrl)
            )
        }
        rows.put(JSONObject().put("key", entry.key).put("streams", streams))
    }
    check(prefs.edit().putString(SAVED_RADIOS, rows.toString()).commit())
    importedRadios = next
}

@Synchronized
internal fun saveManualRadio(prefs: SharedPreferences, station: Station, editing: Boolean) {
    require(station.isManual && !station.isLocal)
    val duplicate = allStreams().firstOrNull {
        it.path != station.path && !it.isLocal && streamKey(it.source) == streamKey(station.source)
    }
    require(duplicate == null) { "Esta emissão já está guardada em ${duplicate?.name}." }
    val current = importedRadios
    val radio = ImportedRadio(station.path, listOf(station))
    if (editing) {
        require(current.any { it.preferred.path == station.path }) { "Esta rádio já foi removida." }
        persistImportedRadios(prefs, current.map { if (it.preferred.path == station.path) radio else it })
    } else {
        persistImportedRadios(prefs, current + radio)
    }
}

@Synchronized
internal fun deleteManualRadio(prefs: SharedPreferences, path: String) {
    require(path.startsWith("manual-"))
    persistImportedRadios(prefs, importedRadios.filterNot { it.preferred.path == path })
    prefs.saveFavoritePaths(prefs.favoritePaths())
    val bookmarks = prefs.getStringSet("vtunerBookmarks", emptySet()).orEmpty() - path
    prefs.edit().putStringSet("vtunerBookmarks", bookmarks).apply()
}
