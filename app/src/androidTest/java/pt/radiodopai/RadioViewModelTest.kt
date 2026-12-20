package pt.radiodopai

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
