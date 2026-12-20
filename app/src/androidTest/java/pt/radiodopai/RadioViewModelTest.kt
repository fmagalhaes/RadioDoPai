package pt.radiodopai

import android.app.Application
import android.content.ComponentName
import android.content.Intent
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
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioViewModelTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun sharingStateUpdatesAfterActivityResumes() {
        val original = RadioSharing.state.value
        try {
            compose.runOnIdle {
                RadioSharing.update { SharingState(status = "Partilha de teste", active = true) }
            }
            compose.onNodeWithText("Partilha de teste").performScrollTo().assertIsDisplayed()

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
            compose.waitUntil(5000) { compose.runOnIdle { player.currentMediaItem?.mediaMetadata?.title.toString() == stations.first().label } }

            val alternate = stationFormats(stations.first()).first { it.format == "AAC" }
            compose.runOnIdle {
                // Start preparing again in case the live source failed to connect.
                model.execute(PHONE)
                model.chooseFormat(alternate)
            }
            compose.waitUntil(5000) { compose.runOnIdle { player.currentMediaItem?.mediaMetadata?.title.toString() == alternate.label } }

            compose.runOnIdle {
                model.stopPhone()
                model.chooseStation(stations.lastIndex)
            }
            compose.waitUntil(5000) { compose.runOnIdle { player.playbackState == Player.STATE_IDLE } }
            compose.runOnIdle { assertEquals(alternate.label, player.currentMediaItem?.mediaMetadata?.title.toString()) }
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
                model.chooseStation(1)
                val alternate = stationFormats(stations[1]).first { it.format == "AAC" }
                model.chooseFormat(alternate)
                model.execute(END)
                model.chooseStation(stations.lastIndex)

                assertEquals(listOf(MANUAL, PLAY, SWITCH, SWITCH, END), commands.map { it.action })
                assertEquals(stations[1].path, commands[2].getStringExtra("formatPath"))
                assertEquals(alternate.path, commands[3].getStringExtra("formatPath"))
                assertEquals(1, commands[3].getIntExtra("index", -1))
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
