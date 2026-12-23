@file:Suppress("ktlint:standard:property-naming")

package pt.radiodopai

import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.Semaphore
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

const val deviceType = "urn:schemas-upnp-org:device:MediaServer:1"
const val rendererType = "urn:schemas-upnp-org:device:MediaRenderer:1"
const val servicePrefix = "urn:schemas-upnp-org:service:"
const val env = "http://schemas.xmlsoap.org/soap/envelope/"
const val group = "239.255.255.250"
const val server = "Android/1.0 UPnP/1.0 RadioN30/1.0"
const val cd = "ContentDirectory"
const val cm = "ConnectionManager"
private const val decl = """<?xml version="1.0" encoding="utf-8"?>"""
private const val didlStart = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">"""
fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
fun service(k: String) = "$servicePrefix$k:1"
fun envelope(type: String, action: String, args: String) =
    """$decl<s:Envelope xmlns:s="$env" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:$action xmlns:u="$type">$args</u:$action></s:Body></s:Envelope>"""

fun xml(data: ByteArray): Element {
    val s = String(data, Charsets.UTF_8)
    require("<!" !in s && '\u0000' !in s)
    val db = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
    }
    return db.newDocumentBuilder().parse(org.xml.sax.InputSource(StringReader(s))).documentElement
}

fun Element.value(tag: String) = getElementsByTagNameNS("*", tag).item(0)?.textContent?.trim().orEmpty()

class Catalog(val base: String, val testLength: Int) {
    @Volatile private var spotifyRevision = 0
    val spotifyEnabled: Boolean get() = spotifyRevision % 2 == 1

    @Synchronized
    internal fun enableSpotify(enabled: Boolean) {
        if (spotifyEnabled != enabled) spotifyRevision++
    }

    private fun items(catalogue: List<Station>) = catalogue.mapIndexed { i, st ->
        val number = (i + 1).toString().padStart(2, '0')
        val attr = if (st.source.isEmpty()) " size=\"$testLength\" duration=\"0:00:09.000\"" else ""
        """<item id="${st.path}" parentID="0" restricted="1"><dc:title>$number ${
            esc(
                st.label
            )
        }</dc:title><upnp:class>object.item.audioItem.musicTrack</upnp:class><upnp:artist>Radio do Pai</upnp:artist><res protocolInfo="http-get:*:${st.mime}:*"$attr>$base/${st.path}</res></item>"""
    }

    fun meta(st: Station): String {
        if (st == spotifyStation && spotifyEnabled) return didlStart + spotifyItem(stations.size) + "</DIDL-Lite>"
        val catalogue = stations
        val index = catalogue.indexOf(st)
        if (index >= 0) return didlStart + items(catalogue)[index] + "</DIDL-Lite>"
        require(st in allStreams())
        return didlStart + """<item id="${st.path}" parentID="0" restricted="1"><dc:title>${esc(st.label)}</dc:title>""" +
            """<upnp:class>object.item.audioItem.musicTrack</upnp:class><res protocolInfo="http-get:*:${st.mime}:*">""" +
            "$base/${st.path}</res></item></DIDL-Lite>"
    }

    private fun spotifyItem(radioCount: Int) =
        """<item id="${spotifyStation.path}" parentID="0" restricted="1"><dc:title>${radioCount + 1} Spotify</dc:title><upnp:class>object.item.audioItem.musicTrack</upnp:class><upnp:artist>Spotify Connect</upnp:artist><res protocolInfo="http-get:*:audio/flac:*">$base/${spotifyStation.path}</res></item>"""

    fun soap(kind: String, data: ByteArray): String {
        val root = xml(data)
        val body = root.getElementsByTagNameNS(env, "Body").item(0).childNodes
        val op = (0 until body.length).map { body.item(it) }.filterIsInstance<Element>().first()
        val name = op.localName
        require(kind == cd || kind == cm)
        val snapshot = importedCatalogue
        val catalogue = snapshot.stations
        val revision = spotifyRevision
        val updateId = snapshot.updateId + revision
        val includeSpotify = revision % 2 == 1
        val args = when (name) {
            "Browse" -> {
                require(kind == cd)
                val itemList = items(catalogue) + if (includeSpotify) listOf(spotifyItem(catalogue.size)) else emptyList()
                val oid = op.value("ObjectID")
                val meta = op.value("BrowseFlag") == "BrowseMetadata"
                val items = when {
                    meta && oid == "0" -> listOf(
                        """<container id="0" parentID="-1" restricted="1" childCount="${itemList.size}"><dc:title>Radio do Pai Android</dc:title><upnp:class>object.container.storageFolder</upnp:class></container>"""
                    )

                    meta -> listOfNotNull(itemList.getOrNull(if (includeSpotify && oid == spotifyStation.path) catalogue.size else catalogue.indexOfFirst { it.path == oid }))
                    oid == "0" -> itemList
                    else -> emptyList()
                }
                val start = (op.value("StartingIndex").toIntOrNull() ?: 0).coerceIn(0, items.size)
                val count = op.value("RequestedCount").toIntOrNull()?.takeIf { it > 0 } ?: items.size
                val page = items.drop(start).take(count)
                val result = didlStart + page.joinToString("") + "</DIDL-Lite>"
                "<Result>${esc(result)}</Result><NumberReturned>${page.size}</NumberReturned><TotalMatches>${items.size}</TotalMatches><UpdateID>$updateId</UpdateID>"
            }

            "GetSearchCapabilities" -> "<SearchCaps/>"
            "GetSortCapabilities" -> "<SortCaps>dc:title</SortCaps>"
            "GetSystemUpdateID" -> "<Id>$updateId</Id>"
            "GetProtocolInfo" -> "<Source>http-get:*:audio/mpeg:*,http-get:*:audio/flac:*,http-get:*:audio/aac:*</Source><Sink/>"
            "GetCurrentConnectionIDs" -> "<ConnectionIDs>0</ConnectionIDs>"
            "GetCurrentConnectionInfo" ->
                "<RcsID>-1</RcsID><AVTransportID>-1</AVTransportID><ProtocolInfo/><PeerConnectionManager/>" +
                    "<PeerConnectionID>-1</PeerConnectionID><Direction>Output</Direction><Status>OK</Status>"

            else -> throw IOException()
        }
        return envelope(service(kind), name + "Response", args)
    }
}

fun sameLan(a: InetAddress, b: InetAddress, bits: Int): Boolean {
    if (a !is Inet4Address || b !is Inet4Address || bits !in 1..32) return false
    val mask = -1 shl (32 - bits)
    return (java.nio.ByteBuffer.wrap(a.address).int and mask) == (java.nio.ByteBuffer.wrap(b.address).int and mask)
}

private fun InputStream.line(limit: Int): String {
    val s = StringBuilder()
    while (s.length < limit) {
        val n = read()
        if (n < 0) throw EOFException()
        if (n == 10) return s.toString().trimEnd('\r')
        s.append(n.toChar())
    }
    throw IOException()
}

class MediaServer(
    val ip: InetAddress,
    val bits: Int,
    val udn: String,
    val pages: Map<String, String>,
    val test: ByteArray,
    val update: (String) -> Unit,
    private val onPlayback: (PlaybackInfo) -> Unit = {}
) : Closeable {
    private val live = AtomicBoolean(true)
    private val workers = ThreadPoolExecutor(0, 10, 30L, TimeUnit.SECONDS, SynchronousQueue())
    private val slots = Semaphore(4)
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val feeds = ConcurrentHashMap.newKeySet<HttpURLConnection>()
    val nic: NetworkInterface = requireNotNull(NetworkInterface.getByInetAddress(ip))
    private val http = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(ip, 0), 12)
    }
    val catalog = Catalog("http://${ip.hostAddress}:${http.localPort}", test.size)
    @Volatile private var spotifySource: SpotifyLiveSource? = null

    @Synchronized
    internal fun setSpotifySource(source: SpotifyLiveSource?) {
        if (spotifySource !== source) spotifySource?.close()
        spotifySource = source
        catalog.enableSpotify(source != null)
    }
    private var udp: MulticastSocket? = null
    private var internetRadio: ServerSocket? = null
    private val dest = InetSocketAddress(group, 1900)
    private val targets = listOf("upnp:rootdevice", udn, deviceType, service(cd), service(cm))
    private val location = "${catalog.base}/device.xml"
    fun start() {
        accept(http) { handle(it) }
        val m = MulticastSocket(null)
        udp = m
        m.reuseAddress = true
        m.bind(InetSocketAddress(1900))
        m.networkInterface = nic
        m.timeToLive = 2
        m.soTimeout = 1200
        m.joinGroup(dest, nic)
        workers.execute {
            var next = 0L
            var first = true
            while (live.get()) {
                try {
                    val now = System.nanoTime()
                    if (now > next) {
                        announce(m, "alive")
                        next = now + if (first) 2500000000L else 35000000000L
                        first = false
                    }
                    val pkt = DatagramPacket(ByteArray(4096), 4096)
                    m.receive(pkt)
                    if (!sameLan(ip, pkt.address, bits)) continue
                    val text = String(pkt.data, 0, pkt.length, Charsets.US_ASCII)
                    if (!text.startsWith("M-SEARCH ", true) || !text.contains("ssdp:discover", true)) continue
                    val st = text.lineSequence().find { it.startsWith("ST:", true) }?.substringAfter(':')?.trim() ?: continue
                    for (t in targets) {
                        if (st.equals("ssdp:all", true) || st.equals(t, true)) {
                            val msg = "HTTP/1.1 200 OK\r\nEXT:\r\nST: $t\r\n" + common(t)
                            m.sendText(msg, pkt.socketAddress)
                        }
                    }
                } catch (_: SocketTimeoutException) {
                } catch (_: IOException) {
                    if (live.get()) Thread.sleep(800)
                }
            }
        }
    }

    private fun accept(listener: ServerSocket, serve: (Socket) -> Unit) {
        workers.execute {
            while (live.get()) {
                val socket = try {
                    listener.accept()
                } catch (_: IOException) {
                    break
                }
                if (!sameLan(ip, socket.inetAddress, bits)) {
                    socket.close()
                    continue
                }
                clients.add(socket)
                if (!live.get()) {
                    clients.remove(socket)
                    socket.close()
                    break
                }
                try {
                    workers.execute {
                        try {
                            socket.use(serve)
                        } catch (_: Exception) {
                        } finally {
                            clients.remove(socket)
                        }
                    }
                } catch (_: RejectedExecutionException) {
                    clients.remove(socket)
                    socket.close()
                }
            }
        }
    }

    @Synchronized
    internal fun enableInternetRadio(
        port: Int,
        token: String,
        bookmarks: Set<String>,
        saveBookmarks: (Set<String>) -> Unit,
        decoder: FlacPcmDecoder,
        onInternetStream: () -> Unit = {},
        favoritePaths: () -> List<String> = { defaultFavoritePaths },
        browser: VtunerBrowser? = null,
        onBrowse: () -> Unit
    ): Int {
        check(live.get())
        internetRadio?.let { return it.localPort }
        val listener = ServerSocket()
        try {
            listener.reuseAddress = true
            listener.bind(InetSocketAddress(ip, port), 12)
            val vtuner = VtunerCatalog("http://${ip.hostAddress}:${listener.localPort}", token, bookmarks, favoritePaths, browser, saveBookmarks)
            accept(listener) { handle(it, vtuner, decoder, onInternetStream, onBrowse) }
            internetRadio = listener
            return listener.localPort
        } catch (e: Exception) {
            listener.close()
            throw e
        }
    }

    private fun common(t: String): String {
        val usn = if (t == udn) udn else "$udn::$t"
        return "CACHE-CONTROL: max-age=120\r\nLOCATION: $location\r\nSERVER: $server\r\nUSN: $usn\r\n\r\n"
    }

    private fun announce(m: MulticastSocket, state: String) {
        targets.forEach { t -> m.sendText("NOTIFY * HTTP/1.1\r\nHOST: $group:1900\r\nNT: $t\r\nNTS: ssdp:$state\r\n" + common(t), dest) }
    }

    private fun handle(
        socket: Socket,
        vtuner: VtunerCatalog? = null,
        decoder: FlacPcmDecoder? = null,
        onInternetStream: () -> Unit = {},
        onBrowse: () -> Unit = {}
    ) {
        socket.soTimeout = 9000
        val input = DataInputStream(socket.getInputStream().buffered())
        val request = input.line(2048).split(' ')
        val verb = request.first()
        val target = request[1]
        val headers = mutableMapOf<String, String>()
        for (i in 0..60) {
            val h = input.line(2048)
            if (h.isEmpty()) break
            headers[h.substringBefore(':').lowercase()] = h.substringAfter(':').trim()
            require(i < 60)
        }
        // A device using the configured proxy for local UPnP HTTP can still access our own server.
        val upnpTarget = if (vtuner != null) {
            runCatching {
                val uri = URI(target)
                val localAuthority = URI(catalog.base).rawAuthority
                val isOurServer = if (uri.isAbsolute) {
                    uri.scheme == "http" && uri.rawAuthority == localAuthority
                } else {
                    uri.rawAuthority == null && headers["host"] == localAuthority
                }
                uri.path.takeIf { isOurServer && uri.rawFragment == null && it.startsWith('/') }
            }.getOrNull()
        } else {
            null
        }
        val path = upnpTarget ?: target.substringBefore('?')
        val out = socket.getOutputStream()
        var sent = false
        fun head(status: String, type: String, size: Int?, extra: String = "") {
            val len = if (size != null) "Content-Length: $size\r\n" else ""
            sent = true
            out.write(("HTTP/1.1 $status\r\nServer: $server\r\nContent-Type: $type\r\n$len$extra" + "Connection: close\r\nEXT:\r\nCache-Control: no-store\r\n\r\n").toByteArray())
        }

        fun fail(status: String) {
            if (!sent) head(status, "text/plain", 0)
        }

        fun doc(data: String) {
            val bytes = data.toByteArray()
            head("200 OK", "text/xml; charset=utf-8", bytes.size)
            if (verb != "HEAD") out.write(bytes)
        }
        var internetStation: Station? = null
        if (vtuner != null && upnpTarget == null) {
            if (verb != "GET" && verb != "HEAD") return fail("405 Method Not Allowed")
            val parsed = VtunerRequest.parse(target, headers["host"], vtuner.base) ?: return fail("403 Forbidden")
            internetStation = vtuner.audio(parsed)
            if (internetStation == null) {
                if (verb == "HEAD" && parsed.path.endsWith("/favxml.asp", true)) return fail("405 Method Not Allowed")
                val reply = vtuner.respond(parsed) ?: return fail("404 Not Found")
                onBrowse()
                val body = reply.body.toByteArray(Charsets.UTF_8)
                head(reply.status, "text/xml; charset=utf-8", body.size, reply.redirect?.let { "Location: $it\r\n" }.orEmpty())
                if (verb == "GET") out.write(body)
                return
            }
        }
        if (verb == "POST" && path in setOf("/$cd/control", "/$cm/control")) {
            val size = headers["content-length"]?.toIntOrNull() ?: 0
            if (size !in 1..32768) return fail("400 Bad Request")
            val body = ByteArray(size).also { input.readFully(it) }
            try {
                doc(catalog.soap(path.split('/')[1], body))
            } catch (_: Exception) {
                fail("400 Bad Request")
            }
            return
        }
        if (verb == "SUBSCRIBE" || verb == "UNSUBSCRIBE") return fail("412 Precondition Failed")
        if (verb != "GET" && verb != "HEAD") return fail("405 Method Not Allowed")
        pages[path]?.let { return doc(it.replace("@BASE@", catalog.base).replace("@UDN@", udn)) }
        if (path == "/${spotifyStation.path}" && (vtuner == null || upnpTarget != null)) {
            val source = spotifySource ?: return fail("404 Not Found")
            val extra = "transferMode.dlna.org: Streaming\r\nAccept-Ranges: none\r\n"
            if (verb == "HEAD") return head("200 OK", "audio/flac", null, extra)
            if (!slots.tryAcquire()) return fail("503 Busy")
            try {
                var last = 0L
                if (!source.transmit { bytes ->
                        if (!sent) head("200 OK", "audio/flac", null, extra)
                        out.write(bytes)
                        val now = System.nanoTime()
                        if (now - last > 5_000_000_000L) {
                            onPlayback(PlaybackInfo(spotifyStation.path, source.track, spotifyStation))
                            update("A enviar · Spotify FLAC")
                            last = now
                        }
                    }
                ) {
                    fail("503 Busy")
                }
            } catch (_: Exception) {
                fail("502 Bad Gateway")
            } finally {
                slots.release()
            }
            return
        }
        val station = internetStation ?: allStreams().find { "/" + it.path == path } ?: return fail("404 Not Found")
        val dlna = "transferMode.dlna.org: Streaming\r\n"
        val pcm = internetStation != null && station.format == "FLAC"
        if (station.isLocal && !pcm) {
            val range = Regex("bytes=(\\d+)-(\\d*)").matchEntire(headers["range"].orEmpty())
            val start = range?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val end = minOf(test.lastIndex, range?.groupValues?.get(2)?.toIntOrNull() ?: test.lastIndex)
            if (start > end) return fail("416 Range Not Satisfiable")
            val more = if (range == null) "" else "Content-Range: bytes $start-$end/${test.size}\r\n"
            head(if (range == null) "200 OK" else "206 Partial Content", station.mime, end - start + 1, dlna + "Accept-Ranges: bytes\r\n" + more)
            if (verb == "GET") {
                out.write(test, start, end - start + 1)
                onPlayback(PlaybackInfo(station.path))
                update("Teste enviado · 9 segundos")
            }
            return
        }
        val extra = if (internetStation != null) {
            "Accept-Ranges: none\r\n"
        } else {
            dlna + "Accept-Ranges: none\r\ncontentFeatures.dlna.org: DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n"
        }
        if (verb == "HEAD") return head("200 OK", if (pcm) "audio/L16" else station.mime, null, extra)
        if (!slots.tryAcquire()) return fail("503 Busy")
        try {
            check(live.get())
            var count = 0L
            var last = 0L
            var track: TrackInfo? = null
            val feed = Feed(feeds) { live.get() && !socket.isClosed }
            val metadata: (String) -> Unit = { title -> track = streamTrack(station, title) }
            fun send(type: String, bytes: ByteArray, size: Int) {
                if (!sent) head("200 OK", type, null, extra)
                out.write(bytes, 0, size)
                if (count == 0L && size > 0 && internetStation != null) onInternetStream()
                count += size
                val now = System.nanoTime()
                if (count >= 8192 && now - last > 5000000000L) {
                    onPlayback(PlaybackInfo(station.path, track, station.takeIf { internetStation != null && it !in stations }))
                    update("A enviar · " + station.label + if (pcm) " (LPCM)" else "")
                    last = now
                }
            }
            if (pcm) {
                val pcmDecoder = requireNotNull(decoder)
                if (station.isLocal) {
                    test.inputStream().use { pcmDecoder.decode(it, ::send) }
                    if (sent) update("Teste enviado · 9 segundos (LPCM)")
                } else {
                    feed.readFlac(station, metadata, directoryStation = true) { input -> pcmDecoder.decode(input, ::send) }
                }
            } else {
                feed.transmit(station, metadata, directoryStation = internetStation != null) { bytes, size -> send(station.mime, bytes, size) }
            }
            if (!sent) fail("502 Bad Gateway")
        } catch (_: Exception) {
            if (!sent && live.get()) {
                val message = if (pcm) {
                    "Sem áudio LPCM compatível. Experimenta MUSIC SERVER para o FLAC."
                } else {
                    "Sem emissão. Experimenta outra opção ou o teste local."
                }
                update(message)
            }
            fail("502 Bad Gateway")
        } finally {
            slots.release()
        }
    }

    @Synchronized
    override fun close() {
        if (!live.getAndSet(false)) return
        setSpotifySource(null)
        runCatching { internetRadio?.close() }
        runCatching { http.close() }
        udp?.let {
            runCatching { announce(it, "byebye") }
            it.close()
        }
        clients.forEach { runCatching { it.close() } }
        feeds.forEach { runCatching { it.disconnect() } }
        workers.shutdownNow()
    }
}

fun DatagramSocket.sendText(text: String, to: SocketAddress) {
    val body = text.toByteArray(Charsets.US_ASCII)
    send(DatagramPacket(body, body.size, to))
}
