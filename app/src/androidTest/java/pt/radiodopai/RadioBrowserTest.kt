package pt.radiodopai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioBrowserTest {
    private fun row(
        id: Int,
        name: String,
        codec: String,
        site: String = "https://example.com/",
        url: String = "https://example.com/live/$id",
        country: String = "PT"
    ) = JSONObject().put("stationuuid", "12345678-0000-0000-0000-${id.toString().padStart(12, '0')}")
        .put("name", name).put("codec", codec).put("homepage", site).put("url_resolved", url)
        .put("countrycode", country).put("lastcheckok", 1).put("hls", 0).put("bitrate", 128)

    @Test
    fun groupsFormatsAndFiltersUnsupportedStreams() {
        val response = JSONArray().put(row(1, "Rádio Exemplo (MP3)", "MP3"))
            .put(row(2, "Rádio Exemplo FLAC", "FLAC"))
            .put(row(3, "Rádio Exemplo AAC", "AAC+"))
            .put(row(4, "Rádio Exemplo", "FLAC", "https://other.example/"))
            .put(row(5, "Rádio Exemplo", "FLAC", country = "BR"))
            .put(row(6, "Sem áudio", "MP3").put("lastcheckok", 0))
            .put(row(7, "HLS", "AAC").put("hls", 1))
            .put(row(8, "Opus", "OPUS"))
            .put(row(9, "Local", "MP3", url = "file:///data/example"))
        val radios = browserRadios(parseBrowserStreams(response))
        assertEquals(3, radios.size)
        assertEquals(listOf("FLAC", "AAC", "MP3"), radios.first().streams.map { it.format })
        assertEquals("https://example.com/live/2", radios.first().preferred.source)
        assertNotEquals(radios[0].key, radios[1].key)
        assertNotEquals(radios[0].key, radios[2].key)
        assertEquals("PT", BrowserQuery(name = "Jazz", country = "PT", tag = "jazz", flacOnly = true).parameters(60)["countrycode"])
        assertEquals("FLAC", BrowserQuery(flacOnly = true).parameters(0)["codec"])
        assertEquals("60", BrowserQuery().parameters(60)["offset"])
        assertFalse(publicStreamUrl(URL("http://127.0.0.1:8080/stream")))
        assertFalse(publicStreamUrl(URL("http://192.168.1.1/stream")))
        assertFalse(publicStreamUrl(URL("http://169.254.169.254/stream")))
        assertFalse(publicStreamUrl(URL("http://[::1]/stream")))
    }

    @Test
    fun pioneerDirectoryCachesPagesResolvesExactFormatsAndSavesOnlyBookmarks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("pioneer-browser-test", 0)
        val original = importedRadios
        try {
            importedRadios = emptyList()
            prefs.edit().clear().commit()
            val response = JSONArray().put(row(1, "Rádio Exemplo MP3", "MP3"))
                .put(row(2, "Rádio Exemplo FLAC", "FLAC"))
                .put(row(3, "Sesimbra FM 103.9", "MP3", url = "https://centova.radio.com.pt/proxy/444?mp=/stream"))
                .put(row(4, "Formato moderno", "OPUS"))
            val requests = mutableListOf<Pair<String, Map<String, String>>>()
            val confirmations = mutableListOf<Station>()
            val fetch: (String, Map<String, String>) -> JSONArray = { endpoint, parameters ->
                requests.add(endpoint to parameters)
                when (endpoint) {
                    "countries" -> JSONArray().put(JSONObject().put("name", "Portugal").put("iso_3166_1", "PT").put("stationcount", 90))
                    "stations/search" -> response
                    "stations/byuuid" -> JSONArray().put(response.getJSONObject(1))
                    else -> JSONArray()
                }
            }
            val directory = PioneerRadioBrowser(prefs, fetch, confirmations::add)
            val country = directory.categories(VtunerCategoryType.COUNTRY).single()
            assertEquals(VtunerCategory("PT", "Portugal", 90), country)
            assertEquals(listOf(country), directory.categories(VtunerCategoryType.COUNTRY))
            val filter = VtunerBrowserFilter(country = "PT")
            val items = directory.radios(filter).stations
            assertEquals(2, items.size)
            val discovered = items.first()
            assertEquals("FLAC", discovered.format)
            assertEquals("sesimbra.mp3", items.last().path)
            assertEquals(items, directory.radios(filter).stations)
            assertEquals(2, requests.size)
            assertEquals("PT", requests.last().second["countrycode"])
            assertEquals(BROWSER_RESULT_LIMIT.toString(), requests.last().second["limit"])
            assertEquals(30, stations.size)
            assertEquals(discovered, directory.resolve(discovered.path))
            val recovered = PioneerRadioBrowser(prefs, fetch, confirmations::add)
            assertEquals(discovered, recovered.resolveId(vtunerStationId(discovered.path)))
            assertEquals(discovered, recovered.resolve(discovered.path))
            assertNull(recovered.resolve(discovered.path.replace(".flac", ".mp3")))
            assertEquals(30, stations.size)
            assertEquals(discovered, directory.save(discovered))
            assertEquals(listOf(discovered), confirmations)
            assertEquals(31, stations.size)
            assertEquals(discovered, readImportedRadios(prefs).single().preferred)
        } finally {
            importedRadios = original
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun savedStationsAppearInExistingCataloguesAndRestoreWithStablePaths() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("browser-test", 0)
        val original = importedRadios
        try {
            importedRadios = emptyList()
            prefs.edit().clear().commit()
            val builtinIds = stations.map { it.path }
            val updateId = importedCatalogue.updateId
            val catalog = Catalog("http://127.0.0.1:1234", 100)
            val base = "http://127.0.0.1:8080"
            var bookmarks = emptySet<String>()
            val vtuner = VtunerCatalog(base, "1234", emptySet(), { prefs.favoritePaths() }) { bookmarks = it }
            fun menu(path: String) = xml(requireNotNull(vtuner.respond(requireNotNull(VtunerRequest.parse(path, "127.0.0.1:8080", base)))).body.toByteArray())
            val originalId = menu("/ytuner/mystations/todas").value("StationId")
            val response = JSONArray().put(row(1, "Rádio Exemplo", "MP3")).put(row(2, "Rádio Exemplo FLAC", "FLAC"))
            val radio = browserRadios(parseBrowserStreams(response)).single()
            val saved = ImportedRadio(radio.key, radio.streams.map { it.station() })
            assertNull(existingBrowserRadio(radio))
            saveImportedRadio(prefs, saved)
            prefs.saveFavoritePaths(listOf(saved.preferred.path))
            assertEquals(31, stations.size)
            assertEquals(builtinIds, stations.take(30).map { it.path })
            assertEquals("teste.flac", stations[diagnosticIndex].path)
            assertEquals(63 + 1, allStreams().size)
            assertEquals(saved.preferred, existingBrowserRadio(radio))
            assertEquals(saved.preferred.path, saved.streams.last().canonicalPath())
            assertEquals(listOf(saved.preferred.path), prefs.favoritePaths())
            assertEquals(19, entries(PT).size)
            val browse = envelope(service(cd), "Browse", "<ObjectID>0</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><StartingIndex>0</StartingIndex><RequestedCount>0</RequestedCount>")
            val reply = xml(catalog.soap(cd, browse.toByteArray()).toByteArray())
            assertEquals("31", reply.value("TotalMatches"))
            assertEquals((updateId + 1).toString(), reply.value("UpdateID"))
            assertTrue(reply.value("Result").contains("id=\"${saved.preferred.path}\""))
            assertFalse(reply.value("Result").contains("id=\"${saved.streams.last().path}\""))
            assertTrue(catalog.meta(saved.streams.last()).contains(saved.streams.last().path))
            assertEquals(originalId, menu("/ytuner/mystations/todas").value("StationId"))
            assertEquals("30", menu("/ytuner/mystations/todas").value("ItemCount"))
            val favorite = menu("/ytuner/mystations/favoritas")
            assertEquals("1", favorite.value("ItemCount"))
            val id = favorite.value("StationId")
            val audioUrl = favorite.value("StationUrl")
            assertEquals(saved.preferred, vtuner.audio(requireNotNull(VtunerRequest.parse(audioUrl, null, base))))
            menu("/setupapp/favxml.asp?id=$id&fav=add")
            assertEquals(setOf(saved.preferred.path), bookmarks)
            importedRadios = readImportedRadios(prefs)
            assertEquals(saved, importedRadios.single())
            assertEquals(id, menu("/ytuner/mystations/favoritas").value("StationId"))
            assertNotNull(existingBrowserRadio(radio))
            val paradise = browserRadios(parseBrowserStreams(JSONArray().put(row(3, "Radio Paradise", "FLAC", url = stations.first().source.replace("https://", "http://"))))).single()
            assertEquals(stations.first(), existingBrowserRadio(paradise))
        } finally {
            importedRadios = original
            prefs.edit().clear().commit()
        }
    }
}
