package pt.radiodopai
import java.net.*
import java.io.*
import com.sun.net.httpserver.HttpServer

fun main(args:Array<String>){
    val test=File(args[0]).readBytes()
    val pages=mapOf("/device.xml" to File(File(args[0]).parent,"device.txt").readText())
    val ip=InetAddress.getByName("127.0.0.1")
    check(sameLan(ip,InetAddress.getByName("127.0.0.2"),24))
    check(!sameLan(ip,InetAddress.getByName("127.0.1.1"),24))
    check(entries(FAV).size==12 && entries(PT).size==18)
    check(stations.size==30 && stations.last().isLocal)
    check(entries(PT).single { stations[it].name=="Sesimbra FM" }==28)
    check(stations[28].mime=="audio/mpeg" && stations[28].path=="sesimbra.mp3")
    check(stations.count{it.format=="FLAC" && !it.isLocal}==9)
    val jb = stations.single { it.path == "jb.flac" }
    val jbFormats = stationFormats(jb)
    check(jbFormats.map { it.format } == listOf("FLAC", "AAC"))
    check(jbFormats[1].source == "https://mediacp.jb-radio.net:8001/aac")
    check(allStreams().map { it.path }.distinct().size == allStreams().size)
    check(alternativeStreams.size == 24 && allStreams().size == 62)
    check(stations.all { st -> stationFormats(st).first() == st && stationFormats(st).map { it.format }.distinct().size == stationFormats(st).size })
    check(stationFormats(stations.first()).map { it.format } == listOf("FLAC", "AAC", "MP3"))
    check(stationFormats(stations.first()).map { it.source } == listOf(
        "https://stream.radioparadise.com/mellow-flac",
        "https://stream.radioparadise.com/mellow-320",
        "https://stream.radioparadise.com/mellow-192"
    ))
    check(stations.single { it.path == "observador.mp3" }.source == "https://playerservices.streamtheworld.com/api/livestream-redirect/OBSERVADOR.mp3")
    val classical = stationFormats(stations.single { it.path == "classical.flac" })
    check(classical.map { classicalHttpSource(it.source) } == listOf(
        "http://mscp3.live-streams.nl:8250/class-flac.flac", "http://mscp3.live-streams.nl:8250/class-high.aac", "http://mscp3.live-streams.nl:8250/class-low.mp3"
    ))
    check(classicalHttpSource("https://mscp3.live-streams.nl:8252/other.mp3") == null)
    // MPEG-2 Layer III, 22.05 kHz, 64 kbps: a frame is 208 bytes without padding.
    val mp3Frame = ByteArray(208).apply { byteArrayOf(0xff.toByte(), 0xf3.toByte(), 0x80.toByte(), 0).copyInto(this) }
    val mp3Frames = ByteArray(mp3Frame.size * 42).apply { repeat(42) { mp3Frame.copyInto(this, it * mp3Frame.size) } }
    val aligned = ByteArrayOutputStream()
    relay((ByteArray(11) + mp3Frames).inputStream(), "audio/mpeg") { bytes, size -> aligned.write(bytes, 0, size) }
    check(aligned.toByteArray().contentEquals(mp3Frames))
    val interval = 257
    val icy = ByteArrayOutputStream()
    val icyTitle = "StreamTitle='João - L'été';".toByteArray(Charsets.UTF_8)
    val padded = ((icyTitle.size + 15) / 16) * 16
    for (offset in mp3Frames.indices step interval) {
        val size = minOf(interval, mp3Frames.size - offset)
        icy.write(mp3Frames, offset, size)
        if (size == interval) {
            if (offset == 0) {
                icy.write(padded / 16)
                icy.write(icyTitle.copyOf(padded))
            } else icy.write(0)
        }
    }
    val titles = mutableListOf<String>()
    val icyAudio = IcyAudioStream(icy.toByteArray().inputStream(), interval, titles::add)
    val stripped = ByteArrayOutputStream()
    relay(icyAudio, "audio/mpeg") { bytes, size -> stripped.write(bytes, 0, size) }
    check(stripped.toByteArray().contentEquals(mp3Frames))
    check(titles == listOf("João - L'été"))
    check(streamTrack(stations.first(), titles.single()) == TrackInfo("L'été", "João"))
    check(streamTrack(stations.first(), stations.first().label) == null)
    check(stationFormats(stations.first()).all { it.canonicalPath() == stations.first().path })
    val catalog = Catalog("http://127.0.0.1:1234", test.size)
    val browse = envelope(service(cd), "Browse", "<ObjectID>0</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><StartingIndex>0</StartingIndex><RequestedCount>0</RequestedCount>")
    val catalogReply = xml(catalog.soap(cd, browse.toByteArray()).toByteArray())
    check(catalogReply.value("TotalMatches") == "30")
    val catalogItems = xml(catalogReply.value("Result").toByteArray()).getElementsByTagNameNS("*", "item")
    check((0 until catalogItems.length).map { (catalogItems.item(it) as org.w3c.dom.Element).getAttribute("id") } == stations.map { it.path })
    for (stream in alternativeStreams.values.flatten()) {
        val meta = xml(catalog.meta(stream).toByteArray())
        val resource = meta.getElementsByTagNameNS("*", "res").item(0) as org.w3c.dom.Element
        check(resource.textContent == "${catalog.base}/${stream.path}")
        check(resource.getAttribute("protocolInfo") == "http-get:*:${stream.mime}:*")
    }
    val alternative = xml(Catalog("http://127.0.0.1:1234", test.size).meta(jbFormats[1]).toByteArray())
    check(alternative.value("res") == "http://127.0.0.1:1234/jb-alternative.aac")
    check(stations.map{it.path}.distinct().size==stations.size)
    check(previousStation(7)=="rock.flac" && previousStation(9)=="global.flac")
    val playlist="#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:111\n#EXTINF:4,\none.aac\n#EXTINF:4,\ntwo.aac"
    val baseUrl=URL("https://example.org/live/chunklist.m3u8")
    check(parseList(baseUrl,playlist).last().id==112L)
    check(runCatching{parseList(baseUrl,playlist.replace("one.aac","https://invalid.example/one.aac"))}.isFailure)
    check(stations.first().source.endsWith("mellow-flac"))
    for ((src,dst) in listOf(args[1] to args[2],args[0] to args[3])){
        File(src).inputStream().use{inp -> File(dst).outputStream().use{out ->
            relay(inp,"audio/flac"){b,n -> out.write(b,0,n)}
        }}
    }
    check(test.contentEquals(File(args[3]).readBytes()))
    MediaServer(ip,24,"uuid:1234",pages,test,::println).use{srv->
        srv.start()
        val base=srv.catalog.base
        check(xml(URL("$base/device.xml").readBytes()).value("friendlyName")=="Radio do Pai Android")
        check(URL("$base/teste.flac").readBytes().contentEquals(test))
        val post=URL("$base/ContentDirectory/control").openConnection() as HttpURLConnection
        post.doOutput=true
        val req=envelope(service(cd),"Browse","<ObjectID>0</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><StartingIndex>0</StartingIndex><RequestedCount>2</RequestedCount>")
        post.outputStream.use{it.write(req.toByteArray())}
        val reply=xml(post.inputStream.readBytes())
        check(reply.value("TotalMatches")==stations.size.toString() && reply.value("NumberReturned")=="2")
        val item=xml(reply.value("Result").toByteArray())
        check(item.value("title")=="01 Mellow Mix FLAC" && item.value("res")=="$base/mellow.flac")
        val fake=HttpServer.create(InetSocketAddress(ip,0),0)
        val requests=java.util.concurrent.CopyOnWriteArrayList<String>()
        val desc="""<root xmlns="urn:schemas-upnp-org:device-1-0"><device><manufacturer>PIONEER</manufacturer><modelName>N-30</modelName><serviceList><service><serviceType>${service("AVTransport")}</serviceType><controlURL>/av</controlURL></service></serviceList></device></root>"""
        fake.createContext("/"){e->
            if(e.requestMethod=="POST")requests.add(e.requestBody.reader().readText())
            val b=desc.toByteArray()
            e.sendResponseHeaders(200,b.size.toLong())
            e.responseBody.use{it.write(b)}
        }
        fake.start()
        try {
            val p=Player.read(ip,URL("http://127.0.0.1:${fake.address.port}/device.xml"))!!
            p.play(stations[0],srv.catalog)
            check(requests.size==2 && xml(requests[0].toByteArray()).value("CurrentURI")=="$base/mellow.flac")
            check(xml(requests[1].toByteArray()).value("Speed")=="1")
            requests.clear()
            var checks = 0
            val cancelled = runCatching {
                p.play(stations[0], srv.catalog) {
                    if (++checks == 2) throw java.util.concurrent.CancellationException()
                }
            }
            check(cancelled.exceptionOrNull() is java.util.concurrent.CancellationException)
            check(requests.size == 1 && xml(requests[0].toByteArray()).value("CurrentURI") == "$base/mellow.flac")
        }finally{fake.stop(0)}
    }
    println("OK · FLAC, HTTP, ContentDirectory, AVTransport")
}
