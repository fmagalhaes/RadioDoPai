package pt.radiodopai

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioViewModelTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun allStationsAndFormatsHaveLogosAndProviderMetadataIsParsed() {
        for (station in stations.filterNot { it.isLocal }) {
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
    fun sharingStateUpdatesAfterActivityResumes() {
        val original = RadioSharing.state.value
        try {
            compose.runOnIdle {
                RadioSharing.update { SharingState(status = "Partilha de teste", active = true, internetRadioAddress = "192.168.1.42:8080", internetRadioStatus = "Internet Radio ativo") }
            }
            compose.onNodeWithText("Partilha de teste").performScrollTo().assertIsDisplayed()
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
            compose.onNodeWithText("Formato: FLAC · alterar").performClick()
            compose.onNodeWithText("AAC").performClick()
            compose.onNodeWithText("Formato: AAC · alterar").assertIsDisplayed()

            compose.activityRule.scenario.recreate()

            compose.onNodeWithText("Mellow Mix").assertIsDisplayed()
            compose.onNodeWithText("Formato: AAC · alterar").assertIsDisplayed()
            compose.runOnIdle {
                val model = ViewModelProvider(compose.activity)[RadioViewModel::class.java]
                assertEquals("mellow-alternative.aac", model.uiState.value.stream.path)
                assertFalse(model.uiState.value.sharing.active)
                model.chooseStation(1)
            }
            compose.onNodeWithText("Main Mix").assertIsDisplayed()
            compose.onNodeWithText("Formato: FLAC · alterar").assertIsDisplayed()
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
