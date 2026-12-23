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
    check(defaultFavoritePaths.size == 12)
    check(favoriteEntries(emptyList()).isEmpty())
    check(favoriteEntries(listOf("mellow-alternative.aac", "teste.flac", "unknown", "sesimbra.mp3", "mellow.flac", "sesimbra.mp3")) == listOf(28, 0))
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
    catalog.enableSpotify(true)
    val spotifyReply = xml(catalog.soap(cd, browse.toByteArray()).toByteArray())
    val spotifyItems = xml(spotifyReply.value("Result").toByteArray()).getElementsByTagNameNS("*", "item")
    check(spotifyReply.value("TotalMatches") == "31")
    check((0 until spotifyItems.length).map { (spotifyItems.item(it) as org.w3c.dom.Element).getAttribute("id") } == stations.map { it.path } + "spotify.flac")
    check(xml(catalog.meta(spotifyStation).toByteArray()).value("res") == "${catalog.base}/spotify.flac")
    check(spotifyReply.value("UpdateID").toInt() > catalogReply.value("UpdateID").toInt())
    catalog.enableSpotify(false)
    check(xml(catalog.soap(cd, browse.toByteArray()).toByteArray()).value("TotalMatches") == "30")
    if (args.size >= 6) {
        val encoder = LiveFlac24()
        val random = java.util.Random(24)
        File(args[4]).outputStream().use { original ->
            File(args[5]).outputStream().use { flac ->
                flac.write(encoder.header())
                repeat(140) {
                    val samples = IntArray(SPOTIFY_BLOCK * 2) { random.nextInt(16777216) - 8388608 }
                    samples[0] = -8388608
                    samples[1] = 8388607
                    samples.forEach { value ->
                        original.write(value)
                        original.write(value shr 8)
                        original.write(value shr 16)
                    }
                    flac.write(encoder.encode(samples))
                }
            }
        }
    }
    for (stream in alternativeStreams.values.flatten()) {
        val meta = xml(catalog.meta(stream).toByteArray())
        val resource = meta.getElementsByTagNameNS("*", "res").item(0) as org.w3c.dom.Element
        check(resource.textContent == "${catalog.base}/${stream.path}")
        check(resource.getAttribute("protocolInfo") == "http-get:*:${stream.mime}:*")
    }
    val alternative = xml(Catalog("http://127.0.0.1:1234", test.size).meta(jbFormats[1]).toByteArray())
    check(alternative.value("res") == "http://127.0.0.1:1234/jb-alternative.aac")
    val originalPaths = stations.map { it.path }
    val initialUpdateId = xml(catalog.soap(cd, browse.toByteArray()).toByteArray()).value("UpdateID").toInt()
    val discovered = Station("Rádio descoberta", "rb-00000000-0000-0000-0000-000000000001.flac", "https://example.org/flac", PT)
    val discoveredMp3 = discovered.copy(path = "rb-00000000-0000-0000-0000-000000000002.mp3", source = "https://example.org/mp3")
    val dynamicVtuner = VtunerCatalog("http://127.0.0.1:8080", "1234", emptySet(), { listOf(discovered.path) }) {}
    importedRadios = listOf(ImportedRadio("example", listOf(discovered, discoveredMp3)))
    check(stations.map { it.path } == originalPaths + discovered.path)
    check(stations[diagnosticIndex].isLocal)
    check(discoveredMp3.canonicalPath() == discovered.path && discoveredMp3 in allStreams())
    val updated = xml(catalog.soap(cd, browse.toByteArray()).toByteArray())
    check(updated.value("TotalMatches") == "31" && updated.value("UpdateID") == (initialUpdateId + 1).toString())
    check(updated.value("Result").contains("id=\"${discovered.path}\"") && !updated.value("Result").contains("id=\"${discoveredMp3.path}\""))
    val menuRequest = VtunerRequest.parse("/ytuner/mystations/favoritas", "127.0.0.1:8080", dynamicVtuner.base)!!
    val discoveredMenu = xml(dynamicVtuner.respond(menuRequest)!!.body.toByteArray())
    check(discoveredMenu.value("ItemCount") == "1" && discoveredMenu.value("StationName") == discovered.label)
    check(dynamicVtuner.audio(VtunerRequest.parse(discoveredMenu.value("StationUrl"), null, dynamicVtuner.base)!!) == discovered)
    importedRadios = emptyList()
    val remoteRadios = (1..15).map { index ->
        Station("Rádio $index", "rb-00000000-0000-0000-0000-${index.toString().padStart(12, '0')}.flac", "https://example.org/$index", PT)
    }
    var remoteFilter: VtunerBrowserFilter? = null
    var directoryUnavailable = false
    var savedRemote = emptySet<String>()
    val remote = object : VtunerBrowser {
        override fun categories(type: VtunerCategoryType) = listOf(VtunerCategory("PT", "Portugal", 15), VtunerCategory("jazz & blues", "Jazz & Blues", 15))
        override fun radios(filter: VtunerBrowserFilter): VtunerBrowserPage {
            check(!directoryUnavailable)
            remoteFilter = filter
            return VtunerBrowserPage(remoteRadios, if (filter.offset == 0 && filter.flacOnly) 200 else null)
        }
        override fun resolveId(id: String) = remoteRadios.firstOrNull { vtunerStationId(it.path) == id }
        override fun resolve(path: String) = remoteRadios.firstOrNull { it.path == path }
        override fun save(station: Station): Station {
            importedRadios = listOf(ImportedRadio(station.path, listOf(station)))
            return station
        }
    }
    val remoteBase = "http://127.0.0.1:8080"
    val remoteCatalog = VtunerCatalog(remoteBase, "1234", emptySet(), browser = remote) { savedRemote = it }
    fun remoteMenu(path: String): org.w3c.dom.Element = xml(remoteCatalog.respond(VtunerRequest.parse(path, "127.0.0.1:8080", remoteBase)!!)!!.body.toByteArray())
    check(remoteMenu("/setupapp/pioneer/asp/BrowseXML/loginXML.asp").value("ItemCount") == "3")
    check(remoteMenu("/ytuner/radiobrowser").value("ItemCount") == "5")
    val countries = remoteMenu("/ytuner/radiobrowser/country")
    check(countries.value("UrlDir") == "$remoteBase/ytuner/radiobrowser/country/PT?ytuner=true")
    check(countries.getElementsByTagName("UrlDir").item(1).textContent.contains("jazz%20&%20blues"))
    val firstRemote = remoteMenu("/ytuner/radiobrowser/country/PT?startitems=1&enditems=10")
    val nextRemote = remoteMenu("/ytuner/radiobrowser/country/PT?startitems=11&enditems=20")
    check(firstRemote.value("ItemCount") == "15" && firstRemote.getElementsByTagName("StationId").length == 10)
    check(nextRemote.getElementsByTagName("StationId").length == 5 && remoteFilter?.country == "PT")
    val flacPage = remoteMenu("/ytuner/radiobrowser/flac")
    check(flacPage.value("ItemCount") == "16" && remoteFilter?.flacOnly == true)
    check(flacPage.value("UrlDir") == "$remoteBase/ytuner/radiobrowser/flac?offset=200&ytuner=true")
    check(remoteMenu(flacPage.value("UrlDir")).value("ItemCount") == "15" && remoteFilter?.offset == 200)
    remoteMenu("/ytuner/radiobrowser/genre/jazz%20%26%20blues")
    check(remoteFilter?.genre == "jazz & blues")
    remoteMenu("/setupapp/pioneer/asp/BrowseXML/search.asp?sSearchtype=2&search=Jazz")
    check(remoteFilter?.name == "Jazz")
    val remoteId = firstRemote.value("StationId")
    check(remoteMenu("/setupapp/pioneer/asp/BrowseXML/statXML.asp?id=$remoteId").value("StationId") == remoteId)
    val remoteUrl = firstRemote.value("StationUrl")
    check(remoteCatalog.audio(VtunerRequest.parse(remoteUrl, null, remoteBase)!!) == remoteRadios.first())
    check(remoteCatalog.audio(VtunerRequest.parse(remoteUrl.replace(".pcm", ".mp3"), null, remoteBase)!!) == null)
    check(remoteCatalog.audio(VtunerRequest.parse("/ytuner/audio/http://example.org/test.mp3", null, remoteBase)!!) == null)
    check(remoteMenu("/ytuner/mystations/todas").value("ItemCount") == "29")
    remoteMenu(firstRemote.value("Bookmark"))
    check(savedRemote == setOf(remoteRadios.first().path))
    check(remoteMenu("/ytuner/bookmark").value("StationId") == remoteId.replace("MS_", "MSB"))
    check(remoteMenu("/ytuner/mystations/todas").value("ItemCount") == "30")
    directoryUnavailable = true
    check(remoteMenu("/ytuner/radiobrowser/popular").value("Display") == "Radio Browser indisponível")
    check(remoteMenu("/ytuner/mystations/todas").value("ItemCount") == "30")
    val afterRestart = VtunerCatalog(remoteBase, "1234", savedRemote) {}
    check(xml(afterRestart.respond(VtunerRequest("/ytuner/bookmark", emptyMap(), true))!!.body.toByteArray()).value("StationId") == remoteId.replace("MS_", "MSB"))
    importedRadios = emptyList()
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
        // The real proxy listener accepts Pioneer absolute-form and local origin-form HTTP.
        var bookmarks = emptySet<String>()
        val favorites = java.util.concurrent.atomic.AtomicReference(defaultFavoritePaths)
        val busy = ServerSocket(0, 1, ip)
        busy.use {
            check(runCatching { srv.enableInternetRadio(it.localPort, "0123456789ABCDEF", bookmarks, {}, FlacPcmDecoder { _, _ -> error("unexpected decode") }, onBrowse = {}) }.isFailure)
        }
        val proxyPort = srv.enableInternetRadio(0, "0123456789ABCDEF", bookmarks, { bookmarks = it }, FlacPcmDecoder { _, _ -> error("unexpected decode") }, favoritePaths = favorites::get, onBrowse = {})
        val proxyBase = "http://127.0.0.1:$proxyPort"
        fun request(target: String, verb: String = "GET", host: String = "127.0.0.1:$proxyPort"): Pair<String, String> {
            Socket(ip, proxyPort).use { socket ->
                socket.soTimeout = 5000
                socket.getOutputStream().write("$verb $target HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
                val response = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
                return response.substringBefore("\r\n\r\n") to response.substringAfter("\r\n\r\n")
            }
        }
        fun menu(path: String) = request(path).also { check(it.first.startsWith("HTTP/1.1 200")) }.second.toByteArray().let(::xml)
        val login = "http://pioneer.vtuner.com/setupapp/pioneer/asp/BrowseXML/loginXML.asp"
        check(menu("$login?token=0").textContent == "0123456789ABCDEF")
        check(menu("$login?mac=TEST&startitems=1&enditems=10").value("Title") == "Rádio do Pai")
        val root = menu("/ytuner/mystations")
        check(root.value("ItemCount") == "4")
        val diagnostic = menu("/ytuner/mystations/diagnostico")
        check(diagnostic.value("StationUrl") == "$proxyBase/ytuner/audio/teste.pcm" && diagnostic.value("Bookmark").isEmpty())
        check(menu("/ytuner/mystations/favoritas").value("ItemCount") == "12")
        check(menu("/ytuner/mystations/portugal").value("ItemCount") == "18")
        val firstPage = menu("/ytuner/mystations/todas?startitems=1&enditems=10")
        val secondPage = menu("/ytuner/mystations/todas?start=11&howmany=10")
        val thirdPage = menu("/ytuner/mystations/todas?startitems=21&enditems=30")
        fun ids(page: org.w3c.dom.Element): List<String> {
            val nodes = page.getElementsByTagName("StationId")
            return (0 until nodes.length).map { nodes.item(it).textContent }
        }
        check(listOf(firstPage, secondPage, thirdPage).all { it.value("ItemCount") == "29" })
        check(listOf(firstPage, secondPage, thirdPage).map { ids(it).size } == listOf(10, 10, 9))
        val allIds = ids(firstPage) + ids(secondPage) + ids(thirdPage)
        check(allIds.distinct().size == 29 && allIds.all { it.matches(Regex("MS_[0-9A-F]{12}")) })
        favorites.set(listOf("sesimbra.mp3"))
        val customFavorites = menu("/ytuner/mystations/favoritas")
        check(customFavorites.value("ItemCount") == "1")
        check(ids(customFavorites) == listOf(allIds.last()))
        check(customFavorites.value("StationName") == "Sesimbra FM MP3")
        favorites.set(listOf("sesimbra.mp3", "mellow.flac", "principal.flac"))
        check(ids(menu("/ytuner/mystations/favoritas")) == listOf(allIds.last(), allIds.first(), allIds[1]))
        check(ids(menu("/ytuner/mystations/favoritas?start=2&howmany=1")) == listOf(allIds.first()))
        favorites.set(emptyList())
        check(menu("/ytuner/mystations/favoritas").value("ItemCount") == "0")
        check(menu("/ytuner/mystations/portugal").value("ItemCount") == "18")
        check(ids(menu("/ytuner/mystations/todas")) == allIds)
        check(ids(menu("/ytuner/mystations/todas?startitems=999&enditems=1000")).isEmpty())
        check(firstPage.value("StationName") == "Mellow Mix FLAC")
        check(firstPage.value("StationUrl") == "$proxyBase/ytuner/audio/mellow.pcm")
        check(request(firstPage.value("StationUrl"), "HEAD").first.contains("Content-Type: audio/L16"))
        check(request("$proxyBase/ytuner/audio/bossa.mp3", "HEAD").first.contains("Content-Type: audio/mpeg"))
        check(request("$proxyBase/ytuner/audio/bbc6.aac", "HEAD").first.contains("Content-Type: audio/aac"))
        check(request("$proxyBase/ytuner/audio/mellow-alternative.aac", "HEAD").first.startsWith("HTTP/1.1 404"))
        check(request("http://example.org/ytuner/mystations").first.startsWith("HTTP/1.1 403"))
        check(request("http://pioneer.vtuner.com.evil.example/setupapp/pioneer/asp/BrowseXML/loginXML.asp").first.startsWith("HTTP/1.1 403"))
        check(request("example.org:443", "CONNECT").first.startsWith("HTTP/1.1 405"))
        val id = allIds.first()
        val info = "http://pioneer.vtuner.com/setupapp/pioneer/asp/BrowseXML/statXML.asp?id=$id"
        check(menu(info).value("StationId") == id)
        check(request(firstPage.value("Bookmark"), "HEAD").first.startsWith("HTTP/1.1 405"))
        check(bookmarks.isEmpty())
        menu(firstPage.value("Bookmark"))
        check(bookmarks == setOf("mellow.flac"))
        val marked = menu("/ytuner/bookmark")
        check(marked.value("StationId") == id.replace("MS_", "MSB"))
        val restored = VtunerCatalog("http://127.0.0.2:8080", "0123456789ABCDEF", bookmarks) {}
        val restoredReply = restored.respond(VtunerRequest("/ytuner/bookmark", emptyMap(), true))!!
        check(xml(restoredReply.body.toByteArray()).value("StationUrl") == "http://127.0.0.2:8080/ytuner/audio/mellow.pcm")
        menu(marked.value("Bookmark"))
        check(bookmarks.isEmpty() && menu("/ytuner/bookmark").value("ItemCount") == "0")
        check(request("/ytuner/play?id=$id").first.contains("Location: $proxyBase/ytuner/audio/mellow.pcm"))
        check(request("/setupapp/pioneer/asp/func/dynamOD.asp?id=123").second.contains("Escolhe uma rádio"))
        check(xml(request("$base/device.xml").second.toByteArray()).value("friendlyName") == "Radio do Pai Android")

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
        val spotifySource = SpotifyLiveSource {}
        srv.setSpotifySource(spotifySource)
        val spotifyPcm = java.nio.ByteBuffer.allocate(SPOTIFY_BLOCK * 2 * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        repeat(SPOTIFY_BLOCK * 2) { spotifyPcm.putFloat((it - 1024) / 8388608f) }
        spotifySource.push(spotifyPcm.array(), 2)
        val spotifyHttp = URL("$base/spotify.flac").openConnection() as HttpURLConnection
        spotifyHttp.readTimeout = 8000
        val encoded = spotifyHttp.inputStream.use { it.readBytes() }
        check(spotifyHttp.contentType == "audio/flac")
        val expectedEncoder = LiveFlac24()
        check(encoded.contentEquals(expectedEncoder.header() + expectedEncoder.encode(IntArray(SPOTIFY_BLOCK * 2) { it - 1024 })))
        srv.setSpotifySource(null)
        check((URL("$base/spotify.flac").openConnection() as HttpURLConnection).responseCode == 404)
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
            requests.clear()
            srv.setSpotifySource(SpotifyLiveSource {})
            p.play(spotifyStation, srv.catalog)
            check(requests.size == 2 && xml(requests[0].toByteArray()).value("CurrentURI") == "$base/spotify.flac")
            check(xml(xml(requests[0].toByteArray()).value("CurrentURIMetaData").toByteArray()).value("title") == "31 Spotify")
            srv.setSpotifySource(null)
        }finally{fake.stop(0)}
    }
    println("OK · FLAC, HTTP, ContentDirectory, AVTransport, vTuner")
}
