package pt.radiodopai

import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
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

internal class VtunerCatalog(
    val base: String,
    private val token: String,
    bookmarks: Set<String>,
    private val favoritePaths: () -> List<String> = { defaultFavoritePaths },
    private val saveBookmarks: (Set<String>) -> Unit
) {
    private val radios get() = stations.filterNot { it.isLocal }
    private val byId get() = stations.associateBy(::stationId)
    private var saved = bookmarks.intersect(radios.map { it.path }.toSet())

    private fun stationId(station: Station): String = "MS_" + MessageDigest.getInstance("MD5")
        .digest(station.path.toByteArray(Charsets.UTF_8)).take(6).joinToString("") { "%02X".format(it) }

    private fun station(id: String?) = byId[id?.replaceFirst("MSB", "MS_")]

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
        val url = esc("$base$path?ytuner=true")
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

    fun audio(request: VtunerRequest): Station? = if (request.local) stations.find { audioPath(it) == request.path } else null

    @Synchronized
    fun respond(request: VtunerRequest): VtunerResponse? {
        val path = request.path.lowercase(Locale.ROOT).trimEnd('/')
        val q = request.query
        val favorites = favoriteEntries(favoritePaths()).map { stations[it] }
        val portugal = entries(PT).map { stations[it] }
        val bookmarked = radios.filter { it.path in saved }
        fun list(items: List<Station>, bookmark: Boolean = false) = page(items.map { item(it, bookmark) }, q)
        return when {
            path.startsWith("/setupapp/") && path.endsWith("/loginxml.asp") -> {
                if (q["token"] == "0") {
                    VtunerResponse("<EncryptedToken>${esc(token)}</EncryptedToken>")
                } else {
                    page(listOf(directory("Rádio do Pai", "/ytuner/mystations", 4), directory("Marcadores", "/ytuner/bookmark", bookmarked.size)), q)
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
                val next = when (q["fav"]) {
                    "add" -> saved + selected.path
                    "del" -> saved - selected.path
                    else -> return display("Pedido inválido")
                }
                saveBookmarks(next)
                saved = next
                display(if (q["fav"] == "add") "Marcador guardado" else "Marcador removido")
            }
            path == "/ytuner/play" -> station(q["id"])?.let { VtunerResponse("", "302 Found", streamUrl(it)) }
            path.startsWith("/setupapp/") && path.endsWith("/func/dynamod.asp") -> display("Escolhe uma rádio na lista Rádio do Pai")
            else -> null
        }
    }
}
