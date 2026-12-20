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
        }finally{fake.stop(0)}
    }
    println("OK · FLAC, HTTP, ContentDirectory, AVTransport")
}
