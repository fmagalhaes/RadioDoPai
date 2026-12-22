package pt.radiodopai

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

data class Station(
    val name: String,
    val path: String,
    val source: String,
    val group: String,
    val description: String = "",
    val logoUrl: String = ""
) {
    val format get() = path.substringAfterLast('.').uppercase()
    val isLocal get() = source.isEmpty()
    val isManual get() = path.startsWith("manual-")
    val isImported get() = isManual || path.startsWith("rb-")
    val isHls get() = source.endsWith(".m3u8")
    val mime
        get() = when (format) {
            "FLAC" -> "audio/flac"
            "AAC" -> "audio/aac"
            else -> "audio/mpeg"
        }
    val label get() = if (isLocal) name else "$name $format"
}

// One preferred stream per station. Alternatives require an explicit choice.
const val FAV = "Favoritas"
const val PT = "Portugal"
const val ALL = "Todas as rádios"
private val builtInStations = listOf(
    Station("Mellow Mix", "mellow.flac", "https://stream.radioparadise.com/mellow-flac", FAV, "Radio Paradise"),
    Station("Main Mix", "principal.flac", "https://stream.radioparadise.com/flac", FAV, "Radio Paradise"),
    Station("Global Mix", "global.flac", "https://stream.radioparadise.com/eclectic-flac", FAV, "Radio Paradise · antiga Eclectic Mix"),
    Station("JB Radio 2", "jb.flac", "https://mediacp.jb-radio.net:8001/flac", FAV),
    Station("Rock Mix", "rock.flac", "https://stream.radioparadise.com/rock-flac", FAV, "Radio Paradise"),
    Station("The Cheese 88.4 FM", "cheese.flac", "https://station.thecheese.co.nz/listen/the_cheese/flac", FAV),
    Station("BBC Radio 6 Music", "bbc6.aac", "https://as-hls-ww-live.akamaized.net/pool_81827798/live/ww/bbc_6music/bbc_6music.isml/bbc_6music-audio%3d96000.norewind.m3u8", FAV),
    Station("Smooth FM 103.0", "smooth.aac", "https://stream-icy.bauermedia.pt/smooth.aac", FAV, "Portugal"),
    Station("Naim Jazz", "jazz.flac", "https://mscp3.live-streams.nl:8342/jazz-flac.flac", FAV),
    Station("Naim Radio", "naim.flac", "https://mscp3.live-streams.nl:8362/flac.flac", FAV),
    Station("Naim Classical", "classical.flac", "https://mscp3.live-streams.nl:8252/class-flac.flac", FAV),
    Station("Rádio Bossa Nova Hits", "bossa.mp3", "https://radio2.vip-radios.fm:18009/stream-128kmp3-BossaNovaBrazil", FAV, "Bossa Nova Brazil · a confirmar"),
    Station("Antena 1", "antena1.aac", "https://streaming-live.rtp.pt/liveradio/antena180a/chunklist.m3u8", PT, "RTP"),
    Station("Antena 2", "antena2.aac", "https://streaming-live.rtp.pt/liveradio/antena280a/chunklist.m3u8", PT, "RTP"),
    Station("Antena 3", "antena3.aac", "https://streaming-live.rtp.pt/liveradio/antena380a/chunklist.m3u8", PT, "RTP"),
    Station("RTP Fado", "fado.aac", "https://streaming-live.rtp.pt/liveradio/antena1fado80a/chunklist.m3u8", PT, "RTP"),
    Station("RTP África", "africa.aac", "https://streaming-live.rtp.pt/liveradio/rdpafrica80a/chunklist.m3u8", PT, "RTP"),
    Station("Rádio Comercial", "comercial.aac", "https://stream-icy.bauermedia.pt/comercial.aac", PT),
    Station("RFM", "rfm.aac", "https://playerservices.streamtheworld.com/api/livestream-redirect/RFMAAC.aac", PT),
    Station("M80", "m80.aac", "https://stream-icy.bauermedia.pt/m80.aac", PT),
    Station("M80 Nacional", "m80pt.aac", "https://stream-icy.bauermedia.pt/m80nacional.aac", PT),
    Station("Rádio Renascença", "rr.aac", "https://playerservices.streamtheworld.com/api/livestream-redirect/RADIO_RENASCENCAAAC.aac", PT),
    Station("TSF", "tsf.mp3", "https://tsfdirecto.tsf.pt/tsfdirecto.mp3", PT),
    Station("Rádio Observador", "observador.mp3", "https://playerservices.streamtheworld.com/api/livestream-redirect/OBSERVADOR.mp3", PT),
    Station("Smooth Jazz", "smoothj.aac", "https://stream-icy.bauermedia.pt/smojazz.aac", PT),
    Station("Rádio RIO Odemira", "odemira.aac", "https://hts02.brascast.com:10476/stream", PT),
    Station("Cidade FM", "cidade.aac", "https://stream-icy.bauermedia.pt/cidade.aac", PT),
    Station("Mega Hits", "mega.aac", "https://playerservices.streamtheworld.com/api/livestream-redirect/MEGA_HITSAAC.aac", PT),
    Station("Sesimbra FM", "sesimbra.mp3", "http://centova.radios.pt:9444/stream/1/", PT, "103,9 MHz"),
    Station("Teste local 9 s", "teste.flac", "", "Diagnóstico")
)

// Imported entries are appended after the original catalogue, preserving its indices.
internal data class ImportedRadio(val key: String, val streams: List<Station>) {
    val preferred get() = streams.first()
}

internal data class ImportedCatalogue(val radios: List<ImportedRadio>, val updateId: Int) {
    val stations get() = builtInStations + radios.map { it.preferred }
}

@Volatile
internal var importedCatalogue = ImportedCatalogue(emptyList(), 1)
    private set
internal var importedRadios: List<ImportedRadio>
    get() = importedCatalogue.radios
    set(value) {
        val current = importedCatalogue
        if (current.radios != value) importedCatalogue = ImportedCatalogue(value, current.updateId + 1)
    }
val stations: List<Station> get() = importedCatalogue.stations
val diagnosticIndex = builtInStations.lastIndex

// Format sources supplied in RadioDoPai-streams.json (2026-12-20).
// JB Radio 2 publishes its AAC stream, but both formats returned HTTP 503 in the latest check.
val alternativeStreams = mapOf(
    "mellow.flac" to listOf(
        "aac" to "https://stream.radioparadise.com/mellow-320",
        "mp3" to "https://stream.radioparadise.com/mellow-192"
    ),
    "principal.flac" to listOf(
        "aac" to "https://stream.radioparadise.com/aac-320",
        "mp3" to "https://stream.radioparadise.com/mp3-192"
    ),
    "global.flac" to listOf(
        "aac" to "https://stream.radioparadise.com/global-320",
        "mp3" to "https://stream.radioparadise.com/global-192"
    ),
    "jb.flac" to listOf(
        "aac" to "https://mediacp.jb-radio.net:8001/aac"
    ),
    "rock.flac" to listOf(
        "aac" to "https://stream.radioparadise.com/rock-320",
        "mp3" to "https://stream.radioparadise.com/rock-192"
    ),
    "cheese.flac" to listOf(
        "aac" to "https://station.thecheese.co.nz/listen/the_cheese/aac",
        "mp3" to "https://station.thecheese.co.nz/listen/the_cheese/128.mp3"
    ),
    "smooth.aac" to listOf(
        "mp3" to "https://stream-icy.bauermedia.pt/smooth.mp3"
    ),
    "jazz.flac" to listOf(
        "aac" to "https://mscp3.live-streams.nl:8342/jazz-high.aac",
        "mp3" to "https://mscp3.live-streams.nl:8342/jazz-low.mp3"
    ),
    "naim.flac" to listOf(
        "aac" to "https://mscp3.live-streams.nl:8362/high.aac",
        "mp3" to "https://mscp3.live-streams.nl:8362/low.mp3"
    ),
    "classical.flac" to listOf(
        "aac" to "https://mscp3.live-streams.nl:8252/class-high.aac",
        "mp3" to "https://mscp3.live-streams.nl:8252/class-low.mp3"
    ),
    "antena1.aac" to listOf(
        "mp3" to "https://radiocast.rtp.pt/antena180a.mp3"
    ),
    "antena2.aac" to listOf(
        "mp3" to "https://radiocast.rtp.pt/antena280a.mp3"
    ),
    "antena3.aac" to listOf(
        "mp3" to "https://radiocast.rtp.pt/antena380a.mp3"
    ),
    "fado.aac" to listOf(
        "mp3" to "https://radiocast.rtp.pt/antena1fado80a.mp3"
    ),
    "africa.aac" to listOf(
        "mp3" to "https://radiocast.rtp.pt/rdpafrica80a.mp3"
    ),
    "comercial.aac" to listOf(
        "mp3" to "https://stream-icy.bauermedia.pt/comercial.mp3"
    ),
    "rfm.aac" to listOf(
        "mp3" to "https://playerservices.streamtheworld.com/api/livestream-redirect/RFM.mp3"
    ),
    "m80.aac" to listOf(
        "mp3" to "https://stream-icy.bauermedia.pt/m80.mp3"
    ),
    "m80pt.aac" to listOf(
        "mp3" to "https://stream-icy.bauermedia.pt/m80nacional.mp3"
    ),
    "rr.aac" to listOf(
        "mp3" to "https://playerservices.streamtheworld.com/api/livestream-redirect/RADIO_RENASCENCA.mp3"
    ),
    "observador.mp3" to listOf(
        "aac" to "https://playerservices.streamtheworld.com/api/livestream-redirect/OBSERVADORAAC.aac"
    ),
    "smoothj.aac" to listOf(
        "mp3" to "https://stream-icy.bauermedia.pt/smojazz.mp3"
    ),
    "cidade.aac" to listOf(
        "mp3" to "https://stream-icy.bauermedia.pt/cidade.mp3"
    ),
    "mega.aac" to listOf(
        "mp3" to "https://playerservices.streamtheworld.com/api/livestream-redirect/MEGA_HITS.mp3"
    )
).mapValues { (path, formats) ->
    val preferred = builtInStations.single { it.path == path }
    formats.map { (format, source) ->
        preferred.copy(path = "${path.substringBeforeLast('.')}-alternative.$format", source = source)
    }
}

fun stationFormats(station: Station): List<Station> = importedRadios.firstOrNull { it.preferred.path == station.path }?.streams
    ?: (listOf(station) + alternativeStreams[station.path].orEmpty())

fun allStreams(): List<Station> = builtInStations + alternativeStreams.values.flatten() + importedRadios.flatMap { it.streams }

fun Station.canonicalPath() = stations.firstOrNull { this in stationFormats(it) }?.path ?: path

data class TrackInfo(val title: String, val artist: String = "", val album: String = "", val coverUrl: String? = null, val coverData: ByteArray? = null)

data class PlaybackInfo(val streamPath: String, val track: TrackInfo? = null, val station: Station? = null)

fun streamTrack(station: Station, text: String?): TrackInfo? {
    val title = text?.trim()?.takeIf { it.isNotBlank() && !it.equals(station.label, true) && !it.equals(station.name, true) } ?: return null
    val parts = title.split(Regex("\\s+[-–—]\\s+"), limit = 2)
    return if (parts.size == 2 && parts.all { it.isNotBlank() }) TrackInfo(parts[1], parts[0]) else TrackInfo(title)
}

fun entries(group: String, catalog: List<Station> = stations) = catalog.indices.filter {
    val st = catalog[it]
    st.group == group || (group == PT && st.path == "smooth.aac")
}

val defaultFavoritePaths = builtInStations.filter { it.group == FAV }.map { it.path }

fun favoriteEntries(paths: List<String>, catalog: List<Station> = stations) = paths.distinct().mapNotNull { path ->
    catalog.indexOfFirst { !it.isLocal && it.path == path }.takeIf { it >= 0 }
}

fun previousStation(index: Int) = when (index) {
    in 3..5 -> "principal.flac"
    in 6..8 -> "rock.flac"
    in 9..11 -> "global.flac"
    else -> "mellow.flac"
}

// Unwrap Ogg-FLAC without decoding the audio. The live stream has no known duration or MD5.
fun relay(input: InputStream, mime: String, emit: (ByteArray, Int) -> Unit) {
    val src = DataInputStream(input.buffered(32768))
    fun read(n: Int) = ByteArray(n).also { src.readFully(it) }
    val start = read(4)
    val magic = String(start, Charsets.ISO_8859_1)
    if (mime == "audio/flac" && magic == "OggS") {
        var started = false
        val packet = ByteArrayOutputStream()
        do {
            val header = read(23)
            require(header[0].toInt() == 0)
            val sizes = read(header[22].toInt() and 255)
            for (b in sizes) {
                val n = b.toInt() and 255
                require(packet.size() + n <= 2097152)
                packet.write(read(n))
                if (n == 255) continue
                val p = packet.toByteArray()
                packet.reset()
                if (p.size >= 51 && p[0].toInt() == 127 && String(p, 1, 4, Charsets.US_ASCII) == "FLAC" &&
                    String(p, 9, 4, Charsets.US_ASCII) == "fLaC"
                ) {
                    if (!started) {
                        val h = p.copyOfRange(9, 51)
                        h[4] = 0x80.toByte()
                        h[21] = (h[21].toInt() and 240).toByte()
                        h.fill(0, 22, 42)
                        emit(h, h.size)
                        started = true
                    }
                } else if (!started) {
                    throw IOException("Ogg sem FLAC")
                } else if (p.size >= 2 && p[0].toInt() == -1 && (p[1].toInt() and 254) == 248) {
                    emit(p, p.size)
                }
            }
            val next = src.read()
            if (next < 0) return
            require(next == 79 && String(read(3), Charsets.US_ASCII) == "ggS")
        } while (true)
    }
    if (mime == "audio/flac") {
        require(magic == "fLaC")
        emit(start, 4)
    } else {
        // Some Icecast servers start sending mid-frame. Align with two consecutive frames.
        val sample = start + read(8188)
        val offset = frameStart(sample, mime)
        val aligned = sample.copyOfRange(offset, sample.size)
        emit(aligned, aligned.size)
    }
    val block = ByteArray(16384)
    while (true) {
        val n = src.read(block)
        if (n < 0) return
        emit(block, n)
    }
}

internal fun frameStart(data: ByteArray, mime: String): Int {
    fun u(i: Int) = data[i].toInt() and 255
    val isAac = mime == "audio/aac"
    val rates = intArrayOf(44100, 48000, 32000)
    val mpeg1Bitrates = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
    val mpeg2Bitrates = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
    fun size(i: Int): Int {
        if (i + 7 > data.size || u(i) != 255) return 0
        if (isAac) {
            if (u(i + 1) and 246 != 240) return 0
            return ((u(i + 3) and 3) shl 11) + (u(i + 4) shl 3) + (u(i + 5) shr 5)
        }
        val header = u(i + 1)
        if (header and 0xe6 != 0xe2) return 0 // MPEG audio, Layer III
        val version = (header shr 3) and 3
        if (version == 1) return 0 // Reserved MPEG version
        val baseRate = rates.getOrNull((u(i + 2) shr 2) and 3) ?: return 0
        val rate = when (version) {
            3 -> baseRate
            2 -> baseRate / 2
            else -> baseRate / 4
        }
        val bitrateIndex = u(i + 2) shr 4
        val bitrate = if (version == 3) mpeg1Bitrates[bitrateIndex] else mpeg2Bitrates[bitrateIndex]
        if (bitrate == 0) return 0
        val coefficient = if (version == 3) 144000 else 72000
        return coefficient * bitrate / rate + ((u(i + 2) shr 1) and 1)
    }
    for (i in 0 until data.size - 7) {
        val n = size(i)
        if (n >= 7 && size(i + n) >= 7) return i
    }
    throw IOException("Não foi possível confirmar o formato.")
}
