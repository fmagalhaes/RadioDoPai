package pt.radiodopai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal fun paradiseChannel(station: Station): Int? = when (station.canonicalPath()) {
    "principal.flac" -> 0
    "mellow.flac" -> 1
    "rock.flac" -> 2
    "global.flac" -> 3
    else -> null
}

internal fun parseParadiseTrack(json: JSONObject): TrackInfo? {
    val title = json.optString("title").trim()
    if (title.isEmpty()) return null
    return TrackInfo(title, json.optString("artist"), json.optString("album"), json.optString("cover_med").takeIf { it.isNotBlank() })
}

internal fun parseBbcTrack(json: JSONObject): TrackInfo? {
    val data = json.optJSONArray("data") ?: return null
    for (i in 0 until data.length()) {
        val item = data.getJSONObject(i)
        if (item.optString("segment_type") != "music" || item.optJSONObject("offset")?.optBoolean("now_playing") != true) continue
        val titles = item.optJSONObject("titles") ?: continue
        val title = titles.optString("secondary").trim()
        if (title.isNotEmpty()) return TrackInfo(title, titles.optString("primary"))
    }
    return null
}

internal fun parseBauerTrack(bytes: ByteArray): TrackInfo? {
    val document = xml(bytes)
    if (document.value("DB_IS_MUSIC") != "1") return null
    val title = document.value("DB_DALET_TITLE_NAME").ifBlank { document.value("DB_SONG_NAME") }
    val artist = document.value("DB_DALET_ARTIST_NAME")
    if (title.isBlank() || artist.isBlank()) return null
    val image = document.value("DB_ALBUM_IMAGE").trimStart('/')
    val cover = image.takeIf { it.matches(Regex("[A-Za-z0-9_/-]+\\.(jpg|jpeg|png)", RegexOption.IGNORE_CASE)) && ".." !in it }
        ?.let { "https://bauermedia.pt/upload/album/$it" }
    return TrackInfo(title, artist, document.value("DB_ALBUM_NAME"), cover)
}

private fun bauerEndpoint(station: Station) = when (station.canonicalPath()) {
    "m80.aac" -> "https://m80.pt/nowplaying.xml"
    "smooth.aac" -> "https://smoothfm.pt/nowplaying.xml"
    "cidade.aac" -> "https://cidade.fm/nowplaying.xml"
    "comercial.aac" -> "https://radiocomercial.pt/nowplaying.xml"
    else -> null
}

internal fun hasStationMetadata(station: Station) = paradiseChannel(station) != null || station.canonicalPath() == "bbc6.aac" || bauerEndpoint(station) != null

private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
private fun matching(value: String) = value.trim().lowercase(Locale.ROOT)

internal data class AlbumArtwork(val bitmap: Bitmap, val album: String = "")

internal fun matchingDeezerAlbum(json: JSONObject, track: TrackInfo): Pair<String, String>? {
    val data = json.optJSONArray("data") ?: return null
    for (i in 0 until data.length()) {
        val result = data.getJSONObject(i)
        if (matching(result.optString("title")) != matching(track.title)) continue
        val artist = result.optJSONObject("artist") ?: continue
        if (matching(artist.optString("name")) != matching(track.artist)) continue
        val album = result.optJSONObject("album") ?: continue
        val title = album.optString("title")
        if (track.album.isNotBlank() && matching(title) != matching(track.album)) continue
        val cover = album.optString("cover_medium")
        if (cover.isNotBlank()) return title to cover
    }
    return null
}

internal object NowPlaying {
    private val covers = LruCache<TrackInfo, AlbumArtwork>(12)
    private val radioLogos = LruCache<String, Bitmap>(40)
    private val misses = LruCache<TrackInfo, Long>(64)
    private val lookup = Mutex()

    suspend fun stationTrack(station: Station): TrackInfo? = withContext(Dispatchers.IO) {
        safely {
            val channel = paradiseChannel(station)
            val bauer = bauerEndpoint(station)
            when {
                channel != null -> parseParadiseTrack(json("https://api.radioparadise.com/api/now_playing?chan=$channel"))
                station.canonicalPath() == "bbc6.aac" -> parseBbcTrack(json("https://rms.api.bbc.co.uk/v2/services/bbc_6music/segments/latest?experience=domestic"))
                bauer != null -> parseBauerTrack(download(bauer, 512 * 1024) { it.host in setOf("m80.pt", "smoothfm.pt", "cidade.fm", "radiocomercial.pt") })
                else -> null
            }
        }
    }

    suspend fun cover(track: TrackInfo, allowLookup: Boolean = true): AlbumArtwork? = withContext(Dispatchers.IO) {
        track.coverData?.let(::decodeImage)?.let { return@withContext AlbumArtwork(it, track.album) }
        if (!allowLookup && track.coverUrl == null) return@withContext null
        lookup.withLock {
            covers.get(track)?.let { return@withLock it }
            if ((misses.get(track) ?: 0L) > System.currentTimeMillis()) return@withLock null
            val artwork = safely {
                track.coverUrl?.takeIf { allowedImage(URL(it)) }?.let { downloadImage(it) }?.let { AlbumArtwork(it, track.album) }
            } ?: if (allowLookup) safely { findAlbumCover(track) } else null
            if (artwork == null) {
                misses.put(track, System.currentTimeMillis() + 5 * 60_000L)
            } else {
                covers.put(track, artwork)
            }
            artwork
        }
    }

    suspend fun radioLogo(address: String): Bitmap? = withContext(Dispatchers.IO) {
        radioLogos.get(address) ?: safely {
            decodeImage(download(address, 512 * 1024, ::publicStreamUrl))?.also { radioLogos.put(address, it) }
        }
    }

    private fun findAlbumCover(track: TrackInfo): AlbumArtwork? {
        if (track.artist.isBlank() || track.title.isBlank()) return null
        val query = "artist:\"${track.artist.replace("\"", "")}\" track:\"${track.title.replace("\"", "")}\""
        val (album, url) = matchingDeezerAlbum(json("https://api.deezer.com/search?q=${encode(query)}&limit=10"), track) ?: return null
        return downloadImage(url)?.let { AlbumArtwork(it, album) }
    }

    private fun json(url: String): JSONObject = JSONObject(
        String(download(url, 512 * 1024) { it.host in setOf("api.radioparadise.com", "api.deezer.com", "rms.api.bbc.co.uk") }, Charsets.UTF_8)
    )

    private fun allowedImage(url: URL): Boolean = url.host in setOf("img.radioparadise.com", "cdn-images.dzcdn.net", "bauermedia.pt", "cmfs.bauermedia.pt", "i.scdn.co")

    private fun downloadImage(url: String): Bitmap? = decodeImage(download(url, 2 * 1024 * 1024, ::allowedImage))

    private fun decodeImage(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 600) options.inSampleSize *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun download(address: String, limit: Int, allowed: (URL) -> Boolean): ByteArray {
        var url = URL(address)
        repeat(5) {
            require(url.protocol == "https" && url.userInfo == null && (url.port == -1 || url.port == 443) && allowed(url))
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", "RadioDoPai/0.3 (Android personal radio player)")
                if (connection.responseCode in listOf(301, 302, 303, 307, 308)) {
                    url = URL(url, requireNotNull(connection.getHeaderField("Location")))
                } else {
                    require(connection.responseCode == 200)
                    return connection.inputStream.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= limit)
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Demasiados redirecionamentos")
    }

    private inline fun <T> safely(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
