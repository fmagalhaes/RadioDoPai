package pt.radiodopai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualRadioTest {
    @Test
    fun detectsAudioFromBytesWithoutAnExtension() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val flac = context.resources.openRawResource(R.raw.teste).use { it.readBytes() }
        assertEquals("FLAC", detectStreamFormat(flac.copyOf(8192)))
        val mp3 = ByteArray(8192)
        for (offset in 0..7500 step 417) {
            byteArrayOf(0xff.toByte(), 0xfb.toByte(), 0x90.toByte(), 0x00).copyInto(mp3, offset)
        }
        assertEquals("MP3", detectStreamFormat(mp3))
        val aac = ByteArray(8192)
        for (offset in 0..7600 step 256) {
            byteArrayOf(0xff.toByte(), 0xf1.toByte(), 0x50, 0x80.toByte(), 0x20, 0x1f, 0xfc.toByte()).copyInto(aac, offset)
        }
        assertEquals("AAC", detectStreamFormat(aac))
        assertTrue(runCatching { detectStreamFormat(ByteArray(8192)) }.isFailure)
    }

    @Test
    fun manualRadiosPersistAndUpdateBothPioneerCatalogues() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("manual-test", 0)
        val original = importedRadios
        try {
            importedRadios = emptyList()
            prefs.edit().clear().commit()
            val paths = stations.map { it.path }
            val initialUpdateId = importedCatalogue.updateId
            val manual = Station("Rádio manual", "manual-12345678-0000-0000-0000-000000000001.flac", "https://example.com/live", PT, MANUAL_DESCRIPTION)
            val base = "http://127.0.0.1:8080"
            val upnp = Catalog(base, 100)
            val vtuner = VtunerCatalog(base, "1234", emptySet(), { prefs.favoritePaths() }) {
                prefs.edit().putStringSet("vtunerBookmarks", it).apply()
            }
            val browse = envelope(service(cd), "Browse", "<ObjectID>0</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><StartingIndex>0</StartingIndex><RequestedCount>0</RequestedCount>")
            fun upnpList() = xml(upnp.soap(cd, browse.toByteArray()).toByteArray())
            fun request(path: String) = requireNotNull(VtunerRequest.parse(path, "127.0.0.1:8080", base))
            fun menu(path: String) = xml(requireNotNull(vtuner.respond(request(path))).body.toByteArray())
            saveManualRadio(prefs, manual, false)
            prefs.saveFavoritePaths(listOf(manual.path))
            assertEquals(paths + manual.path, stations.map { it.path })
            assertTrue(manual.isImported)
            assertEquals(31, stations.size)
            assertEquals("31", upnpList().value("TotalMatches"))
            assertEquals((initialUpdateId + 1).toString(), upnpList().value("UpdateID"))
            assertEquals("30", menu("/ytuner/mystations/todas").value("ItemCount"))
            val favorite = menu("/ytuner/mystations/favoritas")
            val id = favorite.value("StationId")
            val audioUrl = favorite.value("StationUrl")
            assertEquals(manual, vtuner.audio(request(audioUrl)))
            menu("/setupapp/favxml.asp?id=$id&fav=add")
            assertEquals(setOf(manual.path), prefs.getStringSet("vtunerBookmarks", emptySet()))
            assertTrue(runCatching { saveManualRadio(prefs, manual.copy(path = "manual-duplicate.flac"), false) }.isFailure)
            val edited = manual.copy(name = "Rádio editada", source = "https://example.com/new")
            saveManualRadio(prefs, edited, true)
            importedRadios = readImportedRadios(prefs)
            assertEquals(edited, stations.last())
            assertEquals((initialUpdateId + 2).toString(), upnpList().value("UpdateID"))
            assertTrue(upnpList().value("Result").contains("Rádio editada FLAC"))
            assertEquals(id, menu("/ytuner/mystations/favoritas").value("StationId"))
            assertEquals(edited, vtuner.audio(request(audioUrl)))
            deleteManualRadio(prefs, manual.path)
            assertEquals(paths, stations.map { it.path })
            assertEquals("30", upnpList().value("TotalMatches"))
            assertEquals((initialUpdateId + 3).toString(), upnpList().value("UpdateID"))
            assertEquals("29", menu("/ytuner/mystations/todas").value("ItemCount"))
            assertEquals("0", menu("/ytuner/mystations/favoritas").value("ItemCount"))
            assertEquals("0", menu("/ytuner/bookmark").value("ItemCount"))
            assertNull(vtuner.audio(request(audioUrl)))
            assertFalse(manual.path in prefs.favoritePaths())
            assertTrue(readImportedRadios(prefs).isEmpty())
        } finally {
            importedRadios = original
            prefs.edit().clear().commit()
        }
    }
}
