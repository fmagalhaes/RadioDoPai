package pt.radiodopai

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioViewModelTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun manualRadiosUpdateTheVisibleCatalogAndKeepSelectionAfterDeletion() {
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[RadioViewModel::class.java] }
        val prefs = compose.activity.getSharedPreferences(PREFS, 0)
        val remembered = prefs.getString("lastPath", null)
        val previousFavorites = prefs.favoritePaths()
        val original = importedRadios
        val originalPaths = stations.map { it.path }
        try {
            compose.runOnIdle {
                model.openManualRadio()
                model.changeManualRadio(ManualRadioDraft(url = "https://example.com/manual-test-1", name = "Rádio manual teste 1", favorite = false, probe = StreamProbe("FLAC", "")))
                model.saveManualRadio()
                model.openManualRadio()
                model.changeManualRadio(ManualRadioDraft(url = "https://example.com/manual-test-2", name = "Rádio manual teste 2", probe = StreamProbe("MP3", "")))
                model.saveManualRadio()
            }
            compose.waitUntil(5000) { model.uiState.value.catalog.size == originalPaths.size + 2 }
            val first = stations[originalPaths.size]
            val second = stations.last()
            assertFalse(first.path in model.uiState.value.favorites)
            assertTrue(second.path in model.uiState.value.favorites)
            compose.runOnIdle {
                model.chooseStation(stations.lastIndex)
                model.openManualRadio(first)
                model.deleteManualRadio()
            }
            compose.waitUntil(5000) { model.uiState.value.catalog.size == originalPaths.size + 1 }
            assertEquals(second, model.uiState.value.catalog[model.uiState.value.selected])
            assertEquals(second, model.uiState.value.stream)
            compose.runOnIdle {
                model.openManualRadio(second)
                model.changeManualRadio(requireNotNull(model.manualState.value).copy(name = "Rádio editada"))
                model.saveManualRadio()
            }
            compose.waitUntil(5000) { model.uiState.value.stream.name == "Rádio editada" }
            assertEquals(second.path, model.uiState.value.stream.path)
            compose.runOnIdle {
                model.openManualRadio(stations.last())
                model.deleteManualRadio()
            }
            compose.waitUntil(5000) { model.uiState.value.catalog.size == originalPaths.size }
            assertEquals(stations.first(), model.uiState.value.stream)
            assertEquals(originalPaths, model.uiState.value.catalog.map { it.path })
        } finally {
            compose.runOnIdle {
                importedRadios.filter { it !in original && it.preferred.isManual }.forEach { deleteManualRadio(prefs, it.preferred.path) }
                prefs.saveFavoritePaths(previousFavorites)
                prefs.edit().putString("lastPath", remembered).apply()
            }
        }
    }

    @Test
    fun allStationsAndFormatsHaveLogosAndProviderMetadataIsParsed() {
        for (station in stations.filterNot { it.isLocal || it.isImported }) {
            val logo = stationLogoResource(station)
            assertNotEquals(R.drawable.ondas, logo)
            for (stream in stationFormats(station)) assertEquals(logo, stationLogoResource(stream))
        }
        assertEquals(1, paradiseChannel(stations.first()))
        assertEquals(2, paradiseChannel(stations.single { it.path == "rock.flac" }))
        assertEquals(3, paradiseChannel(stations.single { it.path == "global.flac" }))
        val track = parseParadiseTrack(JSONObject("""{"title":"Faixa","artist":"Artista","album":"Álbum","cover_med":"https://img.radioparadise.com/covers/m/123.jpg"}"""))
        assertEquals(TrackInfo("Faixa", "Artista", "Álbum", "https://img.radioparadise.com/covers/m/123.jpg"), track)
        assertNull(parseParadiseTrack(JSONObject("{}")))
        val bbc = parseBbcTrack(JSONObject("""{"data":[{"segment_type":"music","titles":{"primary":"Artista","secondary":"Faixa"},"offset":{"now_playing":true}}]}"""))
        assertEquals(TrackInfo("Faixa", "Artista"), bbc)
        val bauer = parseBauerTrack(
            """<RadioInfo><Table><DB_IS_MUSIC>1</DB_IS_MUSIC>
                <DB_DALET_ARTIST_NAME>Artista</DB_DALET_ARTIST_NAME>
                <DB_DALET_TITLE_NAME>Faixa</DB_DALET_TITLE_NAME>
                <DB_ALBUM_IMAGE>123.jpg</DB_ALBUM_IMAGE></Table></RadioInfo>""".toByteArray()
        )
        assertEquals(TrackInfo("Faixa", "Artista", coverUrl = "https://bauermedia.pt/upload/album/123.jpg"), bauer)
        val search =
            JSONObject(
                """{"data":[{"title":"Faixa","artist":{"name":"Outro"},"album":{"title":"Outro álbum","cover_medium":"https://invalid.example/a.jpg"}},{"title":"Faixa","artist":{"name":"Artista"},"album":{"title":"Álbum","cover_medium":"https://cdn-images.dzcdn.net/a.jpg"}}]}"""
            )
        assertEquals("Álbum" to "https://cdn-images.dzcdn.net/a.jpg", matchingDeezerAlbum(search, TrackInfo("Faixa", "Artista")))
        assertNull(matchingDeezerAlbum(search, TrackInfo("Faixa", "Artista", "Álbum diferente")))
    }

    @Test
    fun favoritesAreSavedByStationAndCanBeEditedWithoutChangingSelection() {
        val prefs = compose.activity.getSharedPreferences(PREFS, 0)
        val remembered = prefs.getString("lastPath", null)
        val saved = prefs.getStringSet(FAVORITE_PATHS, null)?.toSet()
        val savedOrder = prefs.getString(FAVORITE_ORDER, null)
        try {
            compose.runOnIdle {
                prefs.edit().remove(FAVORITE_PATHS).remove(FAVORITE_ORDER).apply()
                assertEquals(defaultFavoritePaths, prefs.favoritePaths())
                val model = ViewModelProvider(compose.activity)[RadioViewModel::class.java]
                model.chooseStation(0)
                model.chooseFormat(stationFormats(stations.first())[1])
                stations.indices.forEach { model.setFavorite(it, false) }
                model.setFavorite(stations.lastIndex, true)
                assertEquals(emptyList<String>(), prefs.favoritePaths())
            }
            compose.onNodeWithContentDescription("Adicionar Mellow Mix às favoritas").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(listOf("mellow.flac"), prefs.favoritePaths()) }
            compose.onNodeWithText("Formato: AAC · alterar").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("nav-RADIOS").performClick()
            compose.onNodeWithContentDescription("Remover Mellow Mix das favoritas").performClick()
            compose.onNodeWithText("Ainda não tens rádios favoritas.", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Todas").performClick()
            compose.onNodeWithText("Ainda não tens rádios favoritas.", substring = true).assertDoesNotExist()
            compose.onNodeWithTag("catalog-list").performScrollToNode(hasContentDescription("Adicionar Sesimbra FM às favoritas"))
            compose.onNodeWithContentDescription("Adicionar Sesimbra FM às favoritas").performClick()
            compose.onNodeWithContentDescription("Remover Sesimbra FM das favoritas").assertIsDisplayed()
            compose.onNodeWithTag("nav-LISTEN").performClick()
            compose.onNodeWithText("Formato: AAC · alterar").performScrollTo().assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(listOf("sesimbra.mp3"), prefs.favoritePaths())
                val model = ViewModelProvider(compose.activity)[RadioViewModel::class.java]
                assertEquals("mellow-alternative.aac", model.uiState.value.stream.path)
                assertEquals(listOf("sesimbra.mp3"), model.uiState.value.favorites)
            }
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag("nav-RADIOS").performClick()
            compose.onNodeWithText("Favoritas").performClick()
            compose.onNodeWithText("Sesimbra FM").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Sesimbra FM").performClick()
            compose.onNodeWithText("Formato: MP3").performScrollTo().assertIsDisplayed()
        } finally {
            prefs.edit().putString("lastPath", remembered).putStringSet(FAVORITE_PATHS, saved).putString(FAVORITE_ORDER, savedOrder).commit()
        }
    }

    @Test
    fun favoritesCanBeReorderedByDraggingAndRetainTheirOrder() {
        val prefs = compose.activity.getSharedPreferences(PREFS, 0)
        val saved = prefs.getStringSet(FAVORITE_PATHS, null)?.toSet()
        val savedOrder = prefs.getString(FAVORITE_ORDER, null)
        val remembered = prefs.getString("lastPath", null)
        val initial = listOf("mellow.flac", "principal.flac", "global.flac")
        val reordered = listOf("principal.flac", "global.flac", "mellow.flac")
        try {
            compose.runOnIdle {
                prefs.edit().putStringSet(FAVORITE_PATHS, initial.reversed().toSet()).remove(FAVORITE_ORDER).apply()
                assertEquals(initial, prefs.favoritePaths())
                val model = ViewModelProvider(compose.activity)[RadioViewModel::class.java]
                model.chooseStation(0)
                model.setFavorite(0, true)
            }
            compose.onNodeWithTag("nav-RADIOS").performClick()
            val source = compose.onNodeWithContentDescription("Reordenar Mellow Mix")
            val target = compose.onNodeWithContentDescription("Reordenar Global Mix")
            val distance = target.fetchSemanticsNode().boundsInRoot.center.y - source.fetchSemanticsNode().boundsInRoot.center.y
            source.performTouchInput {
                swipe(start = center, end = center + Offset(0f, distance), durationMillis = 600)
            }
            compose.runOnIdle { assertEquals(reordered, prefs.favoritePaths()) }
            assertTrue(
                compose.onNodeWithContentDescription("Reordenar Mellow Mix").fetchSemanticsNode().boundsInRoot.top >
                    compose.onNodeWithContentDescription("Reordenar Global Mix").fetchSemanticsNode().boundsInRoot.top
            )
            compose.activityRule.scenario.recreate()
            compose.onNodeWithText("Favoritas").assertIsDisplayed()
            compose.runOnIdle {
                val model = ViewModelProvider(compose.activity)[RadioViewModel::class.java]
                assertEquals(reordered, model.uiState.value.favorites)
                assertEquals(0, model.uiState.value.selected)
                model.setFavorite(1, false)
                model.setFavorite(1, true)
                assertEquals(listOf("global.flac", "mellow.flac", "principal.flac"), prefs.favoritePaths())
            }
        } finally {
            prefs.edit().putString("lastPath", remembered).putStringSet(FAVORITE_PATHS, saved).putString(FAVORITE_ORDER, savedOrder).commit()
        }
    }

    @Test
    fun sharingStateUpdatesAfterActivityResumes() {
        val original = RadioSharing.state.value
        try {
            compose.runOnIdle {
                RadioSharing.update { SharingState(status = "Partilha de teste", active = true, internetRadioAddress = "192.168.1.42:8080", internetRadioStatus = "Internet Radio ativo") }
            }
            compose.onNodeWithText("Partilha de teste").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("nav-PIONEER").performClick()
            compose.onNodeWithText("Internet Radio").performScrollTo().performClick()
            compose.onNodeWithText("Proxy: 192.168.1.42:8080").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Como configurar o Pioneer").performScrollTo().performClick()
            compose.onNodeWithText("Configurar Internet Radio").assertIsDisplayed()
            compose.onNodeWithText("Fechar").performClick()

            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            RadioSharing.update { SharingState(status = "Partilha de teste terminada") }
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

            compose.onNodeWithText("Partilha de teste terminada").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Parar e desligar a partilha").assertDoesNotExist()
        } finally {
            RadioSharing.update { original }
        }
    }

    @Test
    fun internetRadioServiceOpensAndClosesItsProxyOnWifi() {
        val manager = compose.activity.getSystemService(ConnectivityManager::class.java)!!
        val network = manager.activeNetwork
        val capabilities = manager.getNetworkCapabilities(network)
        val address = manager.getLinkProperties(network)?.linkAddresses?.firstOrNull {
            it.address is Inet4Address && it.address.isSiteLocalAddress
        }?.address
        assumeTrue("É necessária uma rede Wi-Fi IPv4", capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true && address != null)
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[RadioViewModel::class.java] }
        try {
            compose.runOnIdle { model.execute(INTERNET_RADIO) }
            compose.waitUntil(15000) { model.uiState.value.sharing.internetRadioAddress.endsWith(":$INTERNET_RADIO_PORT") }
            val proxy = model.uiState.value.sharing.internetRadioAddress
            val connection = URL("http://$proxy/ytuner/mystations/todas?startitems=1&enditems=10").openConnection().apply {
                connectTimeout = 5000
                readTimeout = 5000
            }
            val reply = connection.getInputStream().use { xml(it.readBytes()) }
            assertEquals("29", reply.value("ItemCount"))
            assertEquals(10, reply.getElementsByTagName("StationId").length)
            compose.onNodeWithTag("nav-PIONEER").performClick()
            compose.onNodeWithText("Internet Radio").performScrollTo().performClick()
            compose.onNodeWithText("Proxy: $proxy").performScrollTo().assertIsDisplayed()
            compose.waitUntil(5000) { model.uiState.value.sharing.internetRadioStatus == "Pedido Internet Radio recebido." }
        } finally {
            compose.runOnIdle { model.execute(END) }
            compose.waitUntil(5000) { !model.uiState.value.sharing.active }
            compose.waitUntil(5000) {
                runCatching { Socket().use { it.connect(InetSocketAddress(address, INTERNET_RADIO_PORT), 250) } }.isFailure
            }
        }
    }

    @Test
    fun phonePlaybackPublishesMedia3Events() {
        val model = compose.runOnIdle {
            ViewModelProvider(compose.activity)[RadioViewModel::class.java].also {
                it.chooseStation(stations.lastIndex)
                it.execute(PHONE)
            }
        }
        try {
            compose.waitUntil(15000) {
                model.uiState.value.phoneStatus == "A tocar no telemóvel · Teste local 9 s"
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError(model.uiState.value.phoneStatus, e)
        } finally {
            compose.runOnIdle { model.stopPhone() }
        }
        compose.waitUntil(5000) {
            model.uiState.value.phoneStatus == "Reprodução no telemóvel parada."
        }
    }

    @Test
    fun phoneMediaSessionShowsStationAndTrackAndOpensPlayer() {
        val future = compose.runOnIdle {
            val context = compose.activity
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PhonePlaybackService::class.java))).buildAsync()
        }
        val player = future.get(5, TimeUnit.SECONDS)
        val station = stations.single { it.path == "cheese.flac" }
        val artwork = ByteArrayOutputStream().also { output ->
            Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.BLUE)
                compress(Bitmap.CompressFormat.PNG, 100, output)
                recycle()
            }
        }.toByteArray()
        val uri = "android.resource://${compose.activity.packageName}/${R.raw.teste}"
        try {
            compose.runOnIdle {
                val metadata = MediaMetadata.Builder().setTitle("Música de teste").setArtist("Artista de teste").setAlbumTitle("Álbum de teste")
                    .setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
                player.setMediaItem(MediaItem.Builder().setMediaId(station.path).setUri(uri).setMediaMetadata(metadata).build())
                player.prepare()
                player.play()
            }
            compose.waitUntil(10000) {
                compose.runOnIdle { player.mediaMetadata.artworkDataType == MediaMetadata.PICTURE_TYPE_FRONT_COVER && player.mediaMetadata.artist == "Artista de teste · ${station.label}" }
            }
            compose.runOnIdle {
                val metadata = player.mediaMetadata
                assertEquals("Música de teste", metadata.title)
                assertEquals(station.name, metadata.station)
                assertEquals("Artista de teste", metadata.streamTrack(station)?.artist)
                assertEquals("Álbum de teste", metadata.albumTitle)
                assertTrue(metadata.artworkData?.isNotEmpty() == true)
            }
            compose.onNodeWithTag("nav-RADIOS").performClick()
            compose.runOnIdle { requireNotNull(player.sessionActivity).send() }
            compose.onNodeWithTag("nav-LISTEN").assertIsSelected()

            val next = stations.last { it.isLocal }
            compose.runOnIdle {
                player.setMediaItem(MediaItem.Builder().setMediaId(next.path).setUri(uri).build())
                player.prepare()
                player.play()
            }
            compose.waitUntil(5000) { compose.runOnIdle { player.mediaMetadata.title == next.label } }
            compose.runOnIdle {
                assertEquals(MediaMetadata.PICTURE_TYPE_PUBLISHER_STUDIO_LOGO, player.mediaMetadata.artworkDataType)
                assertNull(player.mediaMetadata.streamTrack(next))
            }
        } finally {
            compose.runOnIdle {
                player.stop()
                MediaController.releaseFuture(future)
            }
        }
    }

    @Test
    fun phonePlaybackFollowsStationAndFormatUntilStopped() {
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[RadioViewModel::class.java] }
        val prefs = compose.activity.getSharedPreferences(PREFS, 0)
        val remembered = prefs.getString("lastPath", null)
        val future = compose.runOnIdle {
            val context = compose.activity
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PhonePlaybackService::class.java))).buildAsync()
        }
        try {
            val player = future.get(5, TimeUnit.SECONDS)
            compose.runOnIdle {
                model.chooseStation(stations.lastIndex)
                model.execute(PHONE)
            }
            compose.waitUntil(15000) { model.uiState.value.phoneStatus == "A tocar no telemóvel · Teste local 9 s" }

            compose.runOnIdle { model.chooseStation(0) }
            // Verify the selected media item even if the live source is unavailable.
            compose.waitUntil(5000) { compose.runOnIdle { player.currentMediaItem?.mediaId == stations.first().path } }

            val alternate = stationFormats(stations.first()).first { it.format == "AAC" }
            compose.runOnIdle {
                // Start preparing again in case the live source failed to connect.
                model.execute(PHONE)
                model.chooseFormat(alternate)
            }
            compose.waitUntil(5000) { compose.runOnIdle { player.currentMediaItem?.mediaId == alternate.path } }

            compose.runOnIdle {
                model.stopPhone()
                model.chooseStation(stations.lastIndex)
            }
            compose.waitUntil(5000) { compose.runOnIdle { player.playbackState == Player.STATE_IDLE } }
            compose.runOnIdle { assertEquals(alternate.path, player.currentMediaItem?.mediaId) }
        } finally {
            compose.runOnIdle {
                model.stopPhone()
                MediaController.releaseFuture(future)
            }
            prefs.edit().putString("lastPath", remembered).commit()
        }
    }

    @Test
    fun pioneerSelectionFollowsDirectPlaybackOnly() {
        val original = RadioSharing.state.value
        val prefs = compose.activity.getSharedPreferences(PREFS, 0)
        val remembered = prefs.getString("lastPath", null)
        val store = ViewModelStore()
        val commands = mutableListOf<Intent>()
        try {
            compose.runOnIdle {
                val application = object : Application() {
                    init {
                        attachBaseContext(compose.activity.applicationContext)
                    }

                    override fun startService(service: Intent): ComponentName? {
                        commands.add(service)
                        return service.component
                    }

                    override fun startForegroundService(service: Intent) = startService(service)
                }
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = RadioViewModel(application, SavedStateHandle()) as T
                }
                val model = ViewModelProvider(store, factory)[RadioViewModel::class.java]

                model.execute(MANUAL)
                model.chooseStation(2)
                model.chooseStation(0)
                model.execute(PLAY)
                model.execute(INTERNET_RADIO)
                model.chooseStation(1)
                val alternate = stationFormats(stations[1]).first { it.format == "AAC" }
                model.chooseFormat(alternate)
                model.execute(END)
                model.chooseStation(stations.lastIndex)

                assertEquals(listOf(MANUAL, PLAY, INTERNET_RADIO, SWITCH, SWITCH, END), commands.map { it.action })
                assertEquals(stations[1].path, commands[3].getStringExtra("formatPath"))
                assertEquals(alternate.path, commands[4].getStringExtra("formatPath"))
                assertEquals(1, commands[4].getIntExtra("index", -1))
            }
        } finally {
            compose.runOnIdle {
                store.clear()
                RadioSharing.update { original }
            }
            prefs.edit().putString("lastPath", remembered).commit()
        }
    }

    @Test
    fun selectionSurvivesRecreationAndResetsFormatWhenChoosingAnotherStation() {
        val prefs = compose.activity.getSharedPreferences(PREFS, 0)
        val remembered = prefs.getString("lastPath", null)
        try {
            compose.runOnIdle {
                ViewModelProvider(compose.activity)[RadioViewModel::class.java].chooseStation(0)
            }
            compose.onNodeWithText("Formato: FLAC · alterar").performScrollTo().performClick()
            compose.onNodeWithText("AAC").performClick()
            compose.onNodeWithText("Formato: AAC · alterar").performScrollTo().assertIsDisplayed()

            compose.activityRule.scenario.recreate()

            compose.onNodeWithText("Mellow Mix").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Formato: AAC · alterar").performScrollTo().assertIsDisplayed()
            compose.runOnIdle {
                val model = ViewModelProvider(compose.activity)[RadioViewModel::class.java]
                assertEquals("mellow-alternative.aac", model.uiState.value.stream.path)
                assertFalse(model.uiState.value.sharing.active)
                model.chooseStation(1)
            }
            compose.onNodeWithText("Main Mix").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Formato: FLAC · alterar").performScrollTo().assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(stations[1].path, prefs.getString("lastPath", null))
                ViewModelProvider(compose.activity)[RadioViewModel::class.java].chooseStation(stations.lastIndex)
                assertEquals(stations[1].path, prefs.getString("lastPath", null))
            }
        } finally {
            prefs.edit().putString("lastPath", remembered).commit()
        }
    }
}
