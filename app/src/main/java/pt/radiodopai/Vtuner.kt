package pt.radiodopai

import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

const val INTERNET_RADIO_PORT = 8080

internal fun interface FlacPcmDecoder {
    fun decode(input: InputStream, send: (String, ByteArray, Int) -> Unit)
}

// vTuner XML and route conventions adapted from YTuner 1.2.6 (MIT).
// See app/src/main/assets/YTuner-LICENSE.txt.
internal data class VtunerRequest(val path: String, val query: Map<String, String>, val local: Boolean) {
    companion object {
        fun parse(target: String, host: String?, base: String): VtunerRequest? = runCatching {
            val uri = URI(target)
            val localUri = URI(base)
            val authority = if (uri.isAbsolute) uri else URI("http://${host ?: localUri.authority}")
            val name = requireNotNull(authority.host).lowercase(Locale.ROOT)
            val local = name == localUri.host && authority.port in listOf(-1, localUri.port)
            val vtuner = (
                name == "vtuner.com" || name.endsWith(".vtuner.com") ||
                    name == "radio-pioneer.com" || name.endsWith(".radio-pioneer.com")
                ) && authority.port in listOf(-1, 80)
            require(authority.scheme == "http" && authority.userInfo == null && (local || vtuner))
            require(uri.rawAuthority == null || uri.isAbsolute)
            require(uri.rawFragment == null && uri.path.startsWith('/'))
            val query = uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.associate {
                URLDecoder.decode(it.substringBefore('='), "UTF-8").lowercase(Locale.ROOT) to
                    URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
            VtunerRequest(uri.path, query, local)
        }.getOrNull()
    }
}

internal data class VtunerResponse(val body: String, val status: String = "200 OK", val redirect: String? = null)

internal const val BROWSER_RESULT_LIMIT = 200

internal enum class VtunerCategoryType(val path: String, val title: String, val limit: Int) {
    COUNTRY("country", "Países", 300),
    GENRE("genre", "Géneros", 1000),
    LANGUAGE("language", "Idiomas", 300)
}

internal data class VtunerCategory(val key: String, val title: String, val stationCount: Int)

internal data class VtunerBrowserFilter(
    val country: String = "",
    val genre: String = "",
    val language: String = "",
    val name: String = "",
    val flacOnly: Boolean = false,
    val offset: Int = 0
)

internal data class VtunerBrowserPage(val stations: List<Station>, val nextOffset: Int? = null)

internal val browserStationPath = Regex("rb-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.(flac|mp3|aac)")

internal fun vtunerStationId(path: String): String = "MS_" + MessageDigest.getInstance("MD5")
    .digest(path.toByteArray(Charsets.UTF_8)).take(6).joinToString("") { "%02X".format(it) }

internal interface VtunerBrowser {
    fun categories(type: VtunerCategoryType): List<VtunerCategory>
    fun radios(filter: VtunerBrowserFilter): VtunerBrowserPage
    fun resolveId(id: String): Station?
    fun resolve(path: String): Station?
    fun save(station: Station): Station
}

internal class VtunerCatalog(
    val base: String,
    private val token: String,
    bookmarks: Set<String>,
    private val favoritePaths: () -> List<String> = { defaultFavoritePaths },
    private val browser: VtunerBrowser? = null,
    private val saveBookmarks: (Set<String>) -> Unit
) {
    private val radios get() = stations.filterNot { it.isLocal }
    private val byId get() = stations.associateBy(::stationId)
    @Volatile private var saved = bookmarks.intersect(radios.map { it.path }.toSet())

    private fun stationId(station: Station): String = vtunerStationId(station.path)

    private fun station(id: String?): Station? {
        val canonical = id?.replaceFirst("MSB", "MS_") ?: return null
        return byId[canonical] ?: runCatching { browser?.resolveId(canonical) }.getOrNull()
    }

    private fun page(items: List<String>, query: Map<String, String> = emptyMap()): VtunerResponse {
        val first = (query["start"] ?: query["startitems"])?.toLongOrNull()?.coerceAtLeast(1) ?: 1L
        val start = (first - 1).coerceAtMost(items.size.toLong()).toInt()
        val count = query["howmany"]?.toLongOrNull()?.coerceAtLeast(0)
            ?: query["enditems"]?.toLongOrNull()?.coerceAtLeast(first)?.let { it - first + 1 }
            ?: items.size.toLong()
        val last = start + count.coerceAtMost((items.size - start).toLong()).toInt()
        return VtunerResponse(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><ListOfItems><ItemCount>${items.size}</ItemCount>" +
                items.subList(start, last).joinToString("") + "</ListOfItems>"
        )
    }

    private fun directory(title: String, path: String, count: Int): String {
        val url = esc("$base$path${if ('?' in path) '&' else '?'}ytuner=true")
        return "<Item><ItemType>Dir</ItemType><Title>${esc(title)}</Title><UrlDir>$url</UrlDir>" +
            "<UrlDirBackUp>$url</UrlDirBackUp><DirCount>$count</DirCount></Item>"
    }

    private fun item(station: Station, bookmark: Boolean = false): String {
        val id = stationId(station)
        val shownId = if (bookmark) id.replaceFirst("MS_", "MSB") else id
        val url = esc(streamUrl(station))
        val action = if (bookmark) "del" else "add"
        val bookmarkUrl = esc("$base/setupapp/favxml.asp?id=$id&fav=$action")
        val codec = station.format.takeIf { it == "MP3" || it == "AAC" }.orEmpty()
        return "<Item><ItemType>Station</ItemType><StationId>$shownId</StationId>" +
            "<StationName>${esc(station.label)}</StationName><StationUrl>$url</StationUrl>" +
            "<StationDesc>${esc(station.description)}</StationDesc><Logo/><StationFormat>${esc(station.group)}</StationFormat>" +
            "<StationLocation/><StationBandWidth/><StationMime>$codec</StationMime><Relia>3</Relia>" +
            "<Bookmark>${if (station.isLocal) "" else bookmarkUrl}</Bookmark></Item>"
    }

    private fun audioPath(station: Station) = "/ytuner/audio/" + if (station.format == "FLAC") {
        station.path.substringBeforeLast('.') + ".pcm"
    } else {
        station.path
    }

    private fun streamUrl(station: Station) = base + audioPath(station)

    private fun display(message: String) = page(listOf("<Item><ItemType>Display</ItemType><Display>${esc(message)}</Display></Item>"))

    fun audio(request: VtunerRequest): Station? {
        if (!request.local) return null
        stations.find { audioPath(it) == request.path }?.let { return it }
        val filename = request.path.removePrefix("/ytuner/audio/")
        if (!request.path.startsWith("/ytuner/audio/")) return null
        val path = if (filename.endsWith(".pcm")) filename.removeSuffix(".pcm") + ".flac" else filename
        if (!browserStationPath.matches(path) || filename.endsWith(".flac")) return null
        return runCatching { browser?.resolve(path)?.takeIf { it.isImported && it.path == path } }.getOrNull()
    }

    private fun browserPage(request: VtunerRequest, source: VtunerBrowser): VtunerResponse? {
        val path = request.path.trimEnd('/')
        val lower = path.lowercase(Locale.ROOT)
        val q = request.query
        val root = "/ytuner/radiobrowser"
        fun results(filter: VtunerBrowserFilter): VtunerResponse {
            val offset = q["offset"]?.toIntOrNull()?.coerceIn(0, Int.MAX_VALUE - BROWSER_RESULT_LIMIT) ?: 0
            val result = source.radios(filter.copy(offset = offset))
            val items = result.stations.distinctBy { it.path }.map { item(it) }
            val next = result.nextOffset?.takeIf { it > offset }?.let {
                val encoded = URI(null, null, path, null).toASCIIString()
                val search = filter.name.takeIf(String::isNotEmpty)?.let { term -> "&search=${URLEncoder.encode(term, "UTF-8")}" }.orEmpty()
                directory("Mais resultados", "$encoded?offset=$it$search", BROWSER_RESULT_LIMIT + 1)
            }
            val entries = items + listOfNotNull(next)
            return if (entries.isEmpty()) display("Sem rádios compatíveis") else page(entries, q)
        }
        if (lower == root || (lower.startsWith("/setupapp/") && lower.endsWith("/navxml.asp"))) {
            return page(
                VtunerCategoryType.entries.map { directory(it.title, "$root/${it.path}", it.limit) } +
                    listOf(directory("Mais ouvidas", "$root/popular", BROWSER_RESULT_LIMIT + 1), directory("FLAC", "$root/flac", BROWSER_RESULT_LIMIT + 1)),
                q
            )
        }
        if (lower == "$root/popular") return results(VtunerBrowserFilter())
        if (lower == "$root/flac") return results(VtunerBrowserFilter(flacOnly = true))
        if (lower == "/ytuner/search" || (lower.startsWith("/setupapp/") && lower.endsWith("/search.asp"))) {
            val term = q["search"].orEmpty().trim().take(100)
            if (q["ssearchtype"] == "3") return station(q["id"] ?: term)?.let { page(listOf(item(it))) } ?: display("Estação indisponível")
            return if (term.length < 2) display("Introduz o nome da rádio") else results(VtunerBrowserFilter(name = term))
        }
        for (type in VtunerCategoryType.entries) {
            val prefix = "$root/${type.path}"
            if (lower == prefix) {
                val categories = source.categories(type)
                return if (categories.isEmpty()) {
                    display("Sem categorias disponíveis")
                } else {
                    page(
                        categories.map { category ->
                            val encoded = URI(null, null, "/${category.key}", null).toASCIIString().removePrefix("/")
                            directory(category.title, "$prefix/$encoded", category.stationCount.coerceIn(1, BROWSER_RESULT_LIMIT + 1))
                        },
                        q
                    )
                }
            }
            if (lower.startsWith("$prefix/")) {
                val key = path.substring(prefix.length + 1).takeIf { it.isNotBlank() && it.length <= 100 } ?: return display("Categoria indisponível")
                val filter = when (type) {
                    VtunerCategoryType.COUNTRY -> VtunerBrowserFilter(country = key.uppercase(Locale.ROOT))
                    VtunerCategoryType.GENRE -> VtunerBrowserFilter(genre = key)
                    VtunerCategoryType.LANGUAGE -> VtunerBrowserFilter(language = key)
                }
                return results(filter)
            }
        }
        return null
    }

    private fun saveBookmark(selected: Station, action: String?): VtunerResponse {
        val station = if (action == "add" && selected !in stations) {
            try {
                requireNotNull(browser).save(selected)
            } catch (_: Exception) {
                return display("Não foi possível guardar a emissão")
            }
        } else {
            selected
        }
        synchronized(this) {
            val current = saved.intersect(radios.map { it.path }.toSet())
            val next = when (action) {
                "add" -> current + station.path
                "del" -> current - station.path
                else -> return display("Pedido inválido")
            }
            saveBookmarks(next)
            saved = next
        }
        return display(if (action == "add") "Marcador guardado" else "Marcador removido")
    }

    fun respond(request: VtunerRequest): VtunerResponse? {
        val path = request.path.lowercase(Locale.ROOT).trimEnd('/')
        val q = request.query
        if (browser != null && (path.startsWith("/ytuner/radiobrowser") || path == "/ytuner/search" || path.endsWith("/navxml.asp") || path.endsWith("/search.asp"))) {
            return try {
                browserPage(request, browser)
            } catch (_: Exception) {
                display("Radio Browser indisponível")
            }
        }
        val catalog = stations
        val favorites = favoriteEntries(favoritePaths(), catalog).map { catalog[it] }
        val portugal = entries(PT, catalog).map { catalog[it] }
        val bookmarked = radios.filter { it.path in saved }
        fun list(items: List<Station>, bookmark: Boolean = false) = page(items.map { item(it, bookmark) }, q)
        return when {
            path.startsWith("/setupapp/") && path.endsWith("/loginxml.asp") -> {
                if (q["token"] == "0") {
                    VtunerResponse("<EncryptedToken>${esc(token)}</EncryptedToken>")
                } else {
                    val menus = listOf(directory("Rádio do Pai", "/ytuner/mystations", 4), directory("Marcadores", "/ytuner/bookmark", bookmarked.size))
                    page(if (browser == null) menus else menus + directory("Radio Browser", "/ytuner/radiobrowser", 5), q)
                }
            }
            path == "/ytuner/mystations" -> page(
                listOf(
                    directory(FAV, "/ytuner/mystations/favoritas", favorites.size),
                    directory(PT, "/ytuner/mystations/portugal", portugal.size),
                    directory("Todas as rádios", "/ytuner/mystations/todas", radios.size),
                    directory("Diagnóstico", "/ytuner/mystations/diagnostico", 1)
                ),
                q
            )
            path == "/ytuner/mystations/favoritas" -> list(favorites)
            path == "/ytuner/mystations/portugal" -> list(portugal)
            path == "/ytuner/mystations/todas" -> list(radios)
            path == "/ytuner/mystations/diagnostico" -> list(listOf(stations[diagnosticIndex]))
            path == "/ytuner/bookmark" -> list(bookmarked, true)
            path.startsWith("/setupapp/") && path.endsWith("/statxml.asp") -> {
                val selected = station(q["id"])
                if (selected == null) display("Estação indisponível") else page(listOf(item(selected, q["id"].orEmpty().startsWith("MSB"))))
            }
            path.startsWith("/setupapp/") && path.endsWith("/favxml.asp") -> {
                val selected = station(q["id"])
                if (selected == null || selected.isLocal) return display("Estação indisponível")
                saveBookmark(selected, q["fav"])
            }
            path == "/ytuner/play" -> station(q["id"])?.let { VtunerResponse("", "302 Found", streamUrl(it)) }
            path.startsWith("/setupapp/") && path.endsWith("/func/dynamod.asp") -> display("Escolhe uma rádio na lista Rádio do Pai")
            else -> null
        }
    }
}
