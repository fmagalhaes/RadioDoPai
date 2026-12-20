package pt.radiodopai

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URL

private fun URL.onDevice(ip: InetAddress): URL {
    require(protocol == "http" && host == ip.hostAddress && userInfo == null && ref == null)
    return this
}

private fun HttpURLConnection.response(limit: Int): ByteArray {
    try {
        if (responseCode !in 200..299) throw IOException("HTTP $responseCode")
        val b = ByteArrayOutputStream()
        inputStream.use {
            val tmp = ByteArray(4096)
            while (true) {
                val n = it.read(tmp)
                if (n < 0) break
                require(b.size() + n <= limit)
                b.write(tmp, 0, n)
            }
        }
        return b.toByteArray()
    } finally {
        disconnect()
    }
}

private fun URL.openLocal() = (openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
    instanceFollowRedirects = false
    connectTimeout = 2300
    readTimeout = 3800
    setRequestProperty("Connection", "close")
}

data class Player(val control: URL, val type: String) {
    private fun send(action: String, params: String = "") {
        val message = envelope(type, action, "<InstanceID>0</InstanceID>" + params).toByteArray()
        val conn = control.openLocal()
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            conn.setRequestProperty("SOAPACTION", "\"$type#$action\"")
            conn.setFixedLengthStreamingMode(message.size)
            conn.outputStream.use { it.write(message) }
            conn.response(65536)
        } finally {
            conn.disconnect()
        }
    }

    fun play(st: Station, c: Catalog, checkActive: () -> Unit = {}) {
        val url = esc(c.base + "/" + st.path)
        fun select(meta: String) = send(
            "SetAVTransportURI",
            "<CurrentURI>$url</CurrentURI><CurrentURIMetaData>${esc(meta)}</CurrentURIMetaData>"
        )
        checkActive()
        try {
            select(c.meta(st))
        } catch (_: IOException) {
            checkActive()
            select("")
        }
        checkActive()
        send("Play", "<Speed>1</Speed>")
    }

    fun stop() = send("Stop")

    companion object {
        fun read(ip: InetAddress, location: URL): Player? {
            val doc = xml(location.onDevice(ip).openLocal().response(196608))
            val brand = doc.value("manufacturer") + " " + doc.value("friendlyName")
            val name = doc.value("modelName") + " " + doc.value("modelNumber") + " " + doc.value("friendlyName")
            if (!brand.contains("Pioneer", true) || !Regex("""(?i)\bN[- _]?30\b""").containsMatchIn(name)) return null
            val list = doc.getElementsByTagNameNS("*", "service")
            for (i in 0 until list.length) {
                val element = list.item(i) as org.w3c.dom.Element
                val type = element.value("serviceType")
                if (type in listOf(service("AVTransport"), "${servicePrefix}AVTransport:2")) {
                    val base = doc.value("URLBase").takeIf { it.isNotBlank() }?.let { URL(it).onDevice(ip) } ?: location
                    return Player(URL(base, element.value("controlURL")).onDevice(ip), type)
                }
            }
            return null
        }

        // Only standard SSDP device advertisements on the current Wi-Fi subnet.
        fun find(srv: MediaServer, checkActive: () -> Unit = {}): Player? {
            val target = InetSocketAddress(group, 1900)
            val found = linkedMapOf<InetAddress, URL>()
            MulticastSocket(null).use { s ->
                s.bind(InetSocketAddress(srv.ip, 0))
                s.networkInterface = srv.nic
                s.timeToLive = 2
                s.soTimeout = 270
                fun ask(type: String) = s.sendText("M-SEARCH * HTTP/1.1\r\nHOST: $group:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: $type\r\n\r\n", target)
                repeat(2) {
                    checkActive()
                    ask(rendererType)
                    ask(service("AVTransport"))
                    val deadline = System.nanoTime() + 1200000000L
                    while (System.nanoTime() < deadline && found.size < 8) {
                        checkActive()
                        val p = DatagramPacket(ByteArray(4096), 4096)
                        try {
                            s.receive(p)
                        } catch (_: SocketTimeoutException) {
                            continue
                        }
                        if (!sameLan(srv.ip, p.address, srv.bits) || p.address == srv.ip) continue
                        val response = String(p.data, 0, p.length, Charsets.US_ASCII)
                        if (!response.startsWith("HTTP/1.1 200", true)) continue
                        val loc = response.lineSequence().firstOrNull { it.startsWith("LOCATION:", true) }
                            ?.substringAfter(':')?.trim() ?: continue
                        runCatching { found[p.address] = URL(loc).onDevice(p.address) }
                    }
                    if (found.isNotEmpty()) {
                        val players = found.mapNotNull { (ip, url) ->
                            checkActive()
                            runCatching { read(ip, url) }.getOrNull()
                        }
                        if (players.isNotEmpty()) return players.singleOrNull()
                        found.clear()
                    }
                }
            }
            return null
        }
    }
}
