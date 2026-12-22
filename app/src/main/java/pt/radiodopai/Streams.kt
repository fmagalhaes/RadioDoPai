package pt.radiodopai

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.zip.GZIPInputStream

// HLS is only used for the fixed, public RTP and BBC playlists. Accept relative
// segments from the same origin. Keep the AAC frames unchanged.
data class Part(val id: Long, val url: URL)

fun parseList(base: URL, text: String): List<Part> {
    require(text.startsWith("#EXTM3U") && !text.contains("#EXT-X-KEY:"))
    val lines = text.lines().map { it.trim() }
    val first = lines.first { it.startsWith("#EXT-X-MEDIA-SEQUENCE:") }.substringAfter(':').toLong()
    return lines.filter { it.isNotBlank() && !it.startsWith('#') }.mapIndexed { i, line ->
        val link = URL(base, line)
        require(link.protocol == "https" && link.host == base.host && link.port == base.port && link.userInfo == null)
        require(link.path.endsWith(".ts") || link.path.endsWith(".aac"))
        Part(first + i, link)
    }.also { require(it.isNotEmpty()) }
}

private fun ByteArray.u(i: Int) = this[i].toInt() and 255
private fun fromTransport(bytes: ByteArray): ByteArray {
    val result = ByteArrayOutputStream()
    var pid = -1
    var remaining = 0
    require(bytes.size % 188 == 0)
    for (off in bytes.indices step 188) {
        require(bytes.u(off) == 0x47 && bytes.u(off + 1) and 128 == 0)
        val current = ((bytes.u(off + 1) and 31) shl 8) or bytes.u(off + 2)
        val flags = bytes.u(off + 3)
        if (flags and 16 == 0) continue
        val end = off + 188
        var start = off + 4
        if (flags and 32 != 0) start += 1 + bytes.u(start)
        if (start >= end) continue
        if (bytes.u(off + 1) and 64 != 0) {
            if (start + 9 > end || bytes.u(start) != 0 || bytes.u(start + 1) != 0 || bytes.u(start + 2) != 1 ||
                bytes.u(start + 3) !in 0xc0..0xdf
            ) {
                continue
            }
            if (pid != -1 && current != pid) continue
            pid = current
            val size = bytes.u(start + 4) * 256 + bytes.u(start + 5)
            val h = bytes.u(start + 8)
            remaining = if (size == 0) Int.MAX_VALUE else size - 3 - h
            start += 9 + h
        }
        if (pid != current || remaining <= 0) continue
        val n = minOf(end - start, remaining)
        require(n >= 0)
        result.write(bytes, start, n)
        remaining -= n
    }
    return result.toByteArray()
}

fun extractAac(segment: ByteArray): ByteArray {
    val aac = if (segment.u(0) == 0x47) fromTransport(segment) else segment
    var offset = 0
    while (offset + 10 <= aac.size && String(aac, offset, 3, Charsets.US_ASCII) == "ID3") {
        var length = 0
        for (i in 6..9) length = length * 128 + (aac.u(offset + i) and 127)
        offset += length + 10
    }
    require(offset + 7 <= aac.size && aac.u(offset) == 255 && aac.u(offset + 1) and 246 == 240)
    return aac.copyOfRange(offset, aac.size)
}

private fun InputStream.limited(max: Int): ByteArray {
    val result = ByteArrayOutputStream()
    val b = ByteArray(8192)
    while (true) {
        val n = read(b)
        if (n < 0) break
        require(result.size() + n <= max)
        result.write(b, 0, n)
    }
    return result.toByteArray()
}

fun classicalHttpSource(source: String): String? = when (source) {
    "https://mscp3.live-streams.nl:8252/class-flac.flac",
    "https://mscp3.live-streams.nl:8252/class-high.aac",
    "https://mscp3.live-streams.nl:8252/class-low.mp3" -> source.replace("https://mscp3.live-streams.nl:8252/", "http://mscp3.live-streams.nl:8250/")
    else -> null
}

// ICY inserts a length byte and a padded metadata block between audio intervals.
// Consume those bytes before the codec alignment/unwrapping routines see the input.
class IcyAudioStream(input: InputStream, private val interval: Int, private val onTitle: (String) -> Unit) : InputStream() {
    private val source = DataInputStream(input)
    private var remaining = interval

    init {
        require(interval > 0)
    }

    private fun nextBlock(): Boolean {
        if (remaining > 0) return true
        val length = source.read()
        if (length < 0) return false
        if (length > 0) {
            val metadata = ByteArray(length * 16).also(source::readFully)
            val utf8 = String(metadata, Charsets.UTF_8).trimEnd('\u0000')
            val text = if ('\uFFFD' in utf8) String(metadata, Charsets.ISO_8859_1).trimEnd('\u0000') else utf8
            Regex("StreamTitle='(.*?)';", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)?.let(onTitle)
        }
        remaining = interval
        return true
    }

    override fun read(): Int {
        if (!nextBlock()) return -1
        val byte = source.read()
        if (byte >= 0) remaining--
        return byte
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!nextBlock()) return -1
        val read = source.read(buffer, offset, minOf(length, remaining))
        if (read > 0) remaining -= read
        return read
    }

    override fun close() = source.close()
}

// Only public HTTP(S) sources may be added from an external directory.
internal fun publicStreamUrl(url: URL): Boolean = url.protocol in listOf("http", "https") &&
    url.userInfo == null && url.ref == null && url.host.isNotBlank() &&
    runCatching {
        InetAddress.getAllByName(url.host).all { address ->
            val bytes = address.address
            val first = bytes[0].toInt() and 255
            val second = bytes[1].toInt() and 255
            !address.isAnyLocalAddress && !address.isLoopbackAddress && !address.isLinkLocalAddress &&
                !address.isSiteLocalAddress && !address.isMulticastAddress &&
                (
                    if (bytes.size == 4) {
                        first in 1..223 && !(first == 100 && second in 64..127) && !(first == 169 && second == 254)
                    } else {
                        first and 0xe0 == 0x20
                    }
                    )
        }
    }.getOrDefault(false)

internal data class StreamProbe(val format: String, val name: String)

internal fun detectStreamFormat(sample: ByteArray): String {
    val magic = String(sample, 0, minOf(4, sample.size), Charsets.US_ASCII)
    if (magic == "fLaC" || magic == "OggS") return "FLAC"
    return listOf("AAC" to "audio/aac", "MP3" to "audio/mpeg").single { (_, mime) ->
        runCatching { frameStart(sample, mime) }.isSuccess
    }.first
}

class Feed(private val connections: MutableSet<HttpURLConnection>, private val active: () -> Boolean) {
    private fun <T> read(
        url: URL,
        hls: Boolean = false,
        metadata: ((String) -> Unit)? = null,
        publicSource: Boolean = false,
        onHeaders: (HttpURLConnection) -> Unit = {},
        task: (InputStream) -> T
    ): T {
        var current = url
        repeat(5) {
            if (!active()) throw InterruptedIOException()
            if (publicSource) require(publicStreamUrl(current))
            val c = current.openConnection() as HttpURLConnection
            connections.add(c)
            try {
                c.connectTimeout = 8500
                c.readTimeout = 13000
                c.instanceFollowRedirects = false
                c.useCaches = false
                c.setRequestProperty("Icy-MetaData", if (metadata != null) "1" else "0")
                c.setRequestProperty("Accept-Encoding", "identity")
                c.setRequestProperty("User-Agent", "RadioDoPai-Android/0.3")
                if (c.responseCode in listOf(301, 302, 303, 307, 308)) {
                    val next = URL(current, requireNotNull(c.getHeaderField("Location")))
                    val classical = next.toExternalForm() == classicalHttpSource(url.toExternalForm())
                    val stw = url.host == "playerservices.streamtheworld.com" && next.host.endsWith(".live.streamtheworld.com")
                    require(
                        next.userInfo == null && (
                            if (publicSource) {
                                next.protocol == "https" || (current.protocol == "http" && next.protocol == "http")
                            } else {
                                classical || (next.protocol == "https" && (next.host == url.host || stw))
                            }
                            )
                    )
                    current = next
                } else {
                    require(c.responseCode == 200)
                    onHeaders(c)
                    val interval = c.getHeaderFieldInt("icy-metaint", 0)
                    require(interval >= 0 && (interval == 0 || !hls))
                    require(!c.contentType.orEmpty().startsWith("text/html", true))
                    val raw = c.inputStream.buffered()
                    val data = if (hls) {
                        raw.mark(3)
                        val gzip = raw.read() == 31 && raw.read() == 139
                        raw.reset()
                        if (gzip) GZIPInputStream(raw) else raw
                    } else if (interval > 0) {
                        IcyAudioStream(raw, interval, metadata ?: {})
                    } else {
                        raw
                    }
                    return data.use(task)
                }
            } finally {
                connections.remove(c)
                c.disconnect()
            }
        }
        throw IOException("Demasiados redirecionamentos")
    }

    // Examine the incoming audio with the same framing code used by the Pioneer.
    internal fun probe(station: Station) {
        require(station.isImported && !station.isHls)
        probe(station.source, station.format)
    }

    internal fun probe(source: String, expectedFormat: String? = null): StreamProbe {
        var format = expectedFormat.orEmpty()
        var name = ""
        val done = IOException("Amostra recebida")
        val sample = ByteArrayOutputStream()
        val limit = 2 * 1024 * 1024
        val deadline = System.nanoTime() + 20_000_000_000L
        fun confirmed(): Boolean {
            if (sample.size() < 8192) return false
            if (format != "FLAC") return true
            val bytes = sample.toByteArray()
            require(bytes[4].toInt() and 127 == 0 && bytes[5].toInt() == 0 && bytes[6].toInt() == 0 && bytes[7].toInt() == 34)
            var offset = 4
            while (offset + 4 <= bytes.size) {
                val last = bytes[offset].toInt() and 128 != 0
                val size = ((bytes[offset + 1].toInt() and 255) shl 16) + ((bytes[offset + 2].toInt() and 255) shl 8) + (bytes[offset + 3].toInt() and 255)
                offset += 4 + size
                if (offset > bytes.size - 8192) return false
                if (last) {
                    require(bytes[offset].toInt() == -1 && bytes[offset + 1].toInt() and 254 == 248)
                    return true
                }
            }
            return false
        }
        try {
            read(URL(source), publicSource = true, onHeaders = { connection ->
                name = connection.getHeaderField("icy-name").orEmpty().filterNot { it.isISOControl() }.trim().take(200)
            }) { input ->
                // Bound reads even for sources that send metadata indefinitely.
                val bounded = object : FilterInputStream(input) {
                    private var received = 0
                    private fun checkRead() {
                        require(active() && System.nanoTime() < deadline && received < limit)
                    }
                    override fun read(): Int {
                        checkRead()
                        return super.read().also { if (it >= 0) received++ }
                    }
                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                        checkRead()
                        return super.read(buffer, offset, minOf(length, limit - received)).also { if (it > 0) received += it }
                    }
                }
                val audio = bounded.buffered(8192)
                if (expectedFormat == null) {
                    audio.mark(8192)
                    val prefix = ByteArray(8192)
                    java.io.DataInputStream(audio).readFully(prefix)
                    audio.reset()
                    format = detectStreamFormat(prefix)
                }
                val mime = when (format) {
                    "FLAC" -> "audio/flac"
                    "AAC" -> "audio/aac"
                    "MP3" -> "audio/mpeg"
                    else -> error("Formato incompatível")
                }
                relay(audio, mime) { bytes, size ->
                    require(sample.size() + size <= limit)
                    sample.write(bytes, 0, size)
                    if (confirmed()) throw done
                }
            }
        } catch (e: IOException) {
            if (e !== done) throw e
        }
        require(confirmed())
        return StreamProbe(format, name)
    }

    internal fun readFlac(station: Station, metadata: (String) -> Unit, directoryStation: Boolean = false, decode: (InputStream) -> Unit) {
        require((station in stations || (directoryStation && station.isImported && !station.isHls)) && station.format == "FLAC" && !station.isLocal)
        val source = URL(station.source)
        var opened = false
        try {
            read(source, metadata = metadata, publicSource = station.isImported) { input ->
                opened = true
                decode(input)
            }
        } catch (e: Exception) {
            if (opened || !active()) throw e
            read(source, publicSource = station.isImported, task = decode)
        }
    }

    fun transmit(st: Station, metadata: ((String) -> Unit)? = null, directoryStation: Boolean = false, send: (ByteArray, Int) -> Unit) {
        require((st in allStreams() || (directoryStation && st.isImported && !st.isHls && st.format in setOf("MP3", "AAC"))) && !st.isLocal)
        val url = URL(st.source)
        if (!st.isHls) {
            var started = false
            try {
                read(url, metadata = metadata, publicSource = st.isImported) { input ->
                    relay(input, st.mime) { bytes, size ->
                        started = true
                        send(bytes, size)
                    }
                }
            } catch (e: Exception) {
                // Some servers reject ICY negotiation. Retry the same audio source
                // without metadata only before any audio has been sent.
                if (metadata == null || started || !active()) throw e
                read(url, publicSource = st.isImported) { relay(it, st.mime, send) }
            }
            return
        }
        var previous = -1L
        var lastOk = System.nanoTime()
        var errors = 0
        while (active() && System.nanoTime() - lastOk < 30000000000L) {
            val parts = try {
                parseList(url, read(url, true) { String(it.limited(131072), Charsets.UTF_8) })
            } catch (ex: IOException) {
                if (++errors > 2) throw ex
                Thread.sleep(800)
                continue
            }
            if (parts.last().id < previous - 10) previous = -1
            val pending = if (previous < 0) parts.takeLast(2) else parts.filter { it.id > previous }.takeLast(4)
            for (part in pending) {
                if (!active()) return
                val chunk = try {
                    extractAac(read(part.url, true) { it.limited(1572864) })
                } catch (ex: IOException) {
                    if (++errors > 2) throw ex
                    break
                }
                send(chunk, chunk.size)
                previous = part.id
                errors = 0
                lastOk = System.nanoTime()
            }
            Thread.sleep(if (pending.isEmpty() || errors > 0) 1350 else 2100)
        }
    }
}
