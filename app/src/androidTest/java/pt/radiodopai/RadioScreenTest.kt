package pt.radiodopai

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun usesSystemDynamicColors() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            assumeTrue("Dynamic color requires Android 12", false)
            return
        }
        compose.setContent {
            val context = LocalContext.current
            val expected = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            RadioTheme {
                val actual = MaterialTheme.colorScheme
                SideEffect {
                    assertEquals(expected.primary, actual.primary)
                    assertEquals(expected.primaryContainer, actual.primaryContainer)
                    assertEquals(expected.surface, actual.surface)
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun fallbackSupportsLightAndDarkTheme() {
        var dark by mutableStateOf(false)
        var surfaceLuminance = 0f
        var textLuminance = 0f
        compose.setContent {
            RadioTheme(darkTheme = dark, dynamicColor = false) {
                val colors = MaterialTheme.colorScheme
                SideEffect {
                    surfaceLuminance = colors.surface.luminance()
                    textLuminance = colors.onSurface.luminance()
                }
            }
        }
        compose.runOnIdle {
            assertTrue(surfaceLuminance > textLuminance)
            dark = true
        }
        compose.runOnIdle { assertTrue(surfaceLuminance < textLuminance) }
    }

    @Test
    fun stationAndFormatSelectionRequiresExplicitPlayback() {
        val commands = mutableListOf<String>()
        compose.setContent {
            var selected by remember { mutableIntStateOf(0) }
            var stream by remember { mutableStateOf(stations.first()) }
            RadioTheme {
                RadioScreen(
                    selected = selected,
                    stream = stream,
                    status = "Partilha ativa",
                    detail = "Pioneer N-30",
                    sharing = true,
                    phoneState = "Telemóvel · sem reprodução",
                    onStationSelected = {
                        selected = it
                        stream = stations[it]
                    },
                    onFormatSelected = { stream = it },
                    onPlayPioneer = { commands.add("Pioneer ${stream.path}") },
                    onPlayPhone = { commands.add("Telemóvel ${stream.path}") },
                    onStopPhone = { commands.add("Parar telemóvel") },
                    onStopSharing = { commands.add("Parar partilha") },
                    onManual = { commands.add("Music Server") }
                )
            }
        }
        compose.onNodeWithText("Mellow Mix").assertIsDisplayed()
        compose.onNodeWithText("Formato: FLAC · alterar").performClick()
        compose.onNodeWithText("AAC").performClick()
        compose.onNodeWithText("Formato: AAC · alterar").assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<String>(), commands) }
        compose.onNodeWithText("Ouvir no Pioneer").performClick()
        compose.onNodeWithText("Portugal").performClick()
        compose.onNodeWithText("Sesimbra FM").performScrollTo().performClick()
        compose.onNodeWithText("Formato: MP3").assertIsDisplayed()
        compose.onNodeWithText("Ouvir no telemóvel").performScrollTo().performClick()
        compose.onNodeWithText("Parar no telemóvel").performScrollTo().performClick()
        compose.onNodeWithText("Parar e desligar a partilha").performScrollTo().performClick()
        compose.onNodeWithText("Ativar lista no Music Server").performScrollTo().performClick()
        compose.onNodeWithText("Teste local de 9 segundos").performScrollTo().performClick()
        compose.onNodeWithText("Teste local").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(
                listOf("Pioneer mellow-alternative.aac", "Telemóvel sesimbra.mp3", "Parar telemóvel", "Parar partilha", "Music Server"),
                commands
            )
        }
    }
}
