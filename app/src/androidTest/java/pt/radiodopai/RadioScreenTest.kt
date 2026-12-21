package pt.radiodopai

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun contentScrollsBehindSystemBarsWithSafeFirstAndLastItems() {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            RadioTheme {
                RadioScreen(
                    selected = 0,
                    stream = stations.first(),
                    status = "Liga o N-30 e usa a rede Wi-Fi de casa.",
                    detail = "Pioneer N-30",
                    sharing = false,
                    phoneState = "Telemóvel · sem reprodução",
                    onStationSelected = {},
                    onFormatSelected = {},
                    onPlayPioneer = {},
                    onPlayPhone = {},
                    onStopPhone = {},
                    onStopSharing = {},
                    onManual = {}
                )
            }
        }

        val (insets, windowHeight) = compose.runOnIdle {
            val decor = compose.activity.window.decorView
            val safeInsets = checkNotNull(ViewCompat.getRootWindowInsets(decor))
                .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            safeInsets to decor.height
        }

        val scroll = compose.onNode(hasScrollAction())
        val viewport = scroll.fetchSemanticsNode().boundsInWindow
        if (insets.top > 0) {
            assertTrue(viewport.top < insets.top)
        }
        if (insets.bottom > 0) {
            assertTrue(viewport.bottom > windowHeight - insets.bottom)
        }
        val heading = compose.onNodeWithText("Rádio do Pai").fetchSemanticsNode().boundsInWindow
        assertTrue(heading.top >= insets.top)

        scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100000f) }
        val lastButton = compose.onNodeWithText("Teste local de 9 segundos").fetchSemanticsNode().boundsInWindow
        assertTrue(lastButton.bottom <= windowHeight - insets.bottom)
        compose.onNodeWithText("Teste local de 9 segundos").assertIsDisplayed()
    }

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
    fun stationAndFormatSelectionAndPlaybackActions() {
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
                    onManual = { commands.add("Music Server") },
                    onInternetRadio = { commands.add("Internet Radio") }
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
        compose.onNodeWithText("Rádios portuguesas").assertIsDisplayed()
        val sheet = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and hasAnyAncestor(isDialog()))
        val dialogBounds = compose.onNode(isDialog()).fetchSemanticsNode().boundsInWindow
        val sheetBounds = sheet.fetchSemanticsNode().boundsInWindow
        assertEquals(dialogBounds.bottom, sheetBounds.bottom, 2f)
        val stationList = compose.onNode(hasScrollAction() and hasAnyAncestor(isDialog()))
        stationList.performTouchInput { swipeDown() }
        compose.onNodeWithText("Rádios portuguesas").assertIsDisplayed()
        stationList.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 160f) }
        stationList.performTouchInput { swipeDown() }
        compose.onNodeWithText("Rádios portuguesas").assertIsDisplayed()
        compose.onNodeWithText("Smooth FM 103.0").assertIsDisplayed()
        compose.onNodeWithText("Rádios portuguesas").performTouchInput {
            swipe(start = center, end = center + Offset(0f, sheetBounds.height * 0.65f), durationMillis = 400)
        }
        compose.waitUntil(5000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Portugal").performClick()
        pressBack()
        compose.onNodeWithText("Rádios portuguesas").assertDoesNotExist()
        compose.onNodeWithText("Portugal").performClick()
        compose.onNodeWithText("Sesimbra FM").performScrollTo().performClick()
        compose.onNodeWithText("Formato: MP3").assertIsDisplayed()
        compose.onNodeWithText("Ouvir no telemóvel").performScrollTo().performClick()
        compose.onNodeWithText("Parar no telemóvel").performScrollTo().performClick()
        compose.onNodeWithText("Parar e desligar a partilha").performScrollTo().performClick()
        compose.onNodeWithText("Ativar lista no Music Server").performScrollTo().performClick()
        compose.onNodeWithText("Ativar Internet Radio").performScrollTo().performClick()
        compose.onNodeWithText("Teste local de 9 segundos").performScrollTo().performClick()
        compose.onNodeWithText("Teste local").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(
                listOf("Pioneer mellow-alternative.aac", "Telemóvel sesimbra.mp3", "Parar telemóvel", "Parar partilha", "Music Server", "Internet Radio"),
                commands
            )
        }
    }

    @Test
    fun showsTrackArtworkAndClearsItAfterStopping() {
        val station = stations.single { it.path == "cheese.flac" }
        val artwork = ByteArrayOutputStream().also { output ->
            Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.BLUE)
                compress(Bitmap.CompressFormat.PNG, 100, output)
                recycle()
            }
        }.toByteArray()
        var playback by mutableStateOf<PlaybackInfo?>(PlaybackInfo(station.path, TrackInfo("Música de teste", "Artista de teste", "Álbum de teste", coverData = artwork)))
        compose.setContent {
            RadioTheme {
                RadioScreen(
                    selected = stations.indexOf(station),
                    stream = station,
                    status = "Partilha ativa",
                    detail = "Pioneer N-30",
                    sharing = true,
                    phoneState = "Telemóvel · sem reprodução",
                    onStationSelected = {},
                    onFormatSelected = {},
                    onPlayPioneer = {},
                    onPlayPhone = {},
                    onStopPhone = {},
                    onStopSharing = { playback = null },
                    onManual = {},
                    pioneerPlayback = playback
                )
            }
        }
        compose.onNodeWithText("Música de teste").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Artista de teste").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Álbum de teste").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Capa do álbum").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Parar e desligar a partilha").performScrollTo().performClick()
        compose.onNodeWithText("Música de teste").assertDoesNotExist()
        compose.onNodeWithContentDescription("Capa do álbum").assertDoesNotExist()
    }
}
