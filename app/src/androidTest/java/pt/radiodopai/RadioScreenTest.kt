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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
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
    fun spotifySettingsRequireExplicitKeyAndLossySelection() {
        var state by mutableStateOf(SpotifyUiState(supported = true))
        val commands = mutableListOf<Pair<String, Boolean>>()
        var stopped = false
        compose.setContent {
            RadioTheme {
                PioneerScreen(
                    page = PioneerPage.SPOTIFY,
                    onPage = {},
                    status = "Partilha disponível",
                    detail = "",
                    sharing = false,
                    directPlayback = false,
                    internetAddress = "",
                    internetStatus = "",
                    onManual = {},
                    onInternetRadio = {},
                    onStopSharing = {},
                    onDiagnostic = {},
                    onConfigure = {},
                    spotify = state,
                    onStartSpotify = { key, allow ->
                        commands.add(key to allow)
                        state = state.copy(active = true, configured = true, quality = "Sem perdas · 24 bits")
                    },
                    onStopSpotify = { stopped = true }
                )
            }
        }
        compose.onNodeWithText("Ativar Spotify Connect").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Chave pessoal do Spotify Soloist").performScrollTo().performTextInput("chave-teste")
        compose.onNodeWithText("Ativar Spotify Connect").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("chave-teste" to false), commands) }
        compose.onNodeWithText("Sem perdas · 24 bits").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Parar Spotify").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(stopped) }
    }

    @Test
    fun navigationAndContentRespectSystemBars() {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        var phone by mutableStateOf<PlaybackInfo?>(null)
        compose.setContent {
            RadioTheme {
                RadioScreen(
                    selected = 0,
                    stream = stations.first(),
                    status = "Liga o N-30 e usa a rede Wi-Fi de casa.",
                    detail = "",
                    sharing = false,
                    phoneState = "Telemóvel · sem reprodução",
                    phonePlayback = phone,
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

        val (insets, windowHeight, windowWidth) = compose.runOnIdle {
            val decor = compose.activity.window.decorView
            val safeInsets = checkNotNull(ViewCompat.getRootWindowInsets(decor))
                .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            Triple(safeInsets, decor.height, decor.width)
        }
        val heading = compose.onNodeWithText("Rádio do Pai").fetchSemanticsNode().boundsInWindow
        assertTrue(heading.top >= insets.top)
        val appBarBounds = compose.onNodeWithTag("screen-top-app-bar").fetchSemanticsNode().boundsInWindow
        val listen = compose.onNodeWithTag("nav-LISTEN").fetchSemanticsNode().boundsInWindow
        val radios = compose.onNodeWithTag("nav-RADIOS").fetchSemanticsNode().boundsInWindow
        val pioneer = compose.onNodeWithTag("nav-PIONEER").fetchSemanticsNode().boundsInWindow
        listOf(listen, radios, pioneer).forEach {
            assertTrue(it.bottom <= windowHeight - insets.bottom)
            assertTrue(it.left >= insets.left && it.right <= windowWidth - insets.right)
        }
        val density = compose.activity.resources.displayMetrics.density
        if ((windowWidth - insets.left - insets.right) / density >= 600) {
            assertTrue(listen.top < radios.top && radios.top < pioneer.top)
            assertTrue(heading.left >= listen.right)
        } else {
            assertTrue(listen.left < radios.left && radios.left < pioneer.left)
            assertTrue(heading.bottom <= listen.top)
        }
        compose.onNodeWithTag("nav-RADIOS").performClick()
        compose.onNodeWithText("Rádios guardadas").assertIsDisplayed()
        assertEquals(appBarBounds, compose.onNodeWithTag("screen-top-app-bar").fetchSemanticsNode().boundsInWindow)
        if ((windowWidth - insets.left - insets.right) / density < 600) {
            val catalogBottom = compose.onNodeWithTag("catalog-list").fetchSemanticsNode().boundsInWindow.bottom
            val navigationTop = compose.onNodeWithTag("bottom-navigation").fetchSemanticsNode().boundsInWindow.top
            assertEquals(navigationTop, catalogBottom, 1f)
        }
        compose.runOnIdle { phone = PlaybackInfo(stations.first().path) }
        val catalogBottom = compose.onNodeWithTag("catalog-list").fetchSemanticsNode().boundsInWindow.bottom
        val playerBounds = compose.onNodeWithTag("playback-summary").fetchSemanticsNode().boundsInWindow
        assertEquals(playerBounds.top, catalogBottom, 1f)
        if ((windowWidth - insets.left - insets.right) / density < 600) {
            val navigationTop = compose.onNodeWithTag("bottom-navigation").fetchSemanticsNode().boundsInWindow.top
            assertEquals(navigationTop, playerBounds.bottom, 1f)
        }
        compose.runOnIdle { phone = null }
        compose.onNodeWithTag("nav-PIONEER").performClick()
        compose.onNodeWithText("Pioneer N-30").assertIsDisplayed()
        assertEquals(appBarBounds, compose.onNodeWithTag("screen-top-app-bar").fetchSemanticsNode().boundsInWindow)
        compose.onNodeWithText("Diagnóstico").performScrollTo().performClick()
        assertEquals(appBarBounds, compose.onNodeWithTag("screen-top-app-bar").fetchSemanticsNode().boundsInWindow)
        compose.onNodeWithText("Teste local de 9 segundos").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.onNodeWithText("Pioneer N-30").assertIsDisplayed()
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
            var sharing by remember { mutableStateOf(false) }
            var direct by remember { mutableStateOf(false) }
            var phone by remember { mutableStateOf<PlaybackInfo?>(null) }
            RadioTheme {
                RadioScreen(
                    selected = selected,
                    stream = stream,
                    status = "Partilha pronta",
                    detail = "Pioneer N-30",
                    sharing = sharing,
                    directPlayback = direct,
                    phoneState = "Telemóvel · sem reprodução",
                    phonePlayback = phone,
                    onStationSelected = {
                        selected = it
                        stream = stations[it]
                    },
                    onFormatSelected = { stream = it },
                    onPlayPioneer = {
                        commands.add("Pioneer ${stream.path}")
                        sharing = true
                        direct = true
                    },
                    onPlayPhone = {
                        commands.add("Telemóvel ${stream.path}")
                        phone = PlaybackInfo(stream.path)
                    },
                    onStopPhone = {
                        commands.add("Parar telemóvel")
                        phone = null
                    },
                    onStopSharing = {
                        commands.add("Parar partilha")
                        sharing = false
                        direct = false
                    },
                    onManual = { commands.add("Music Server") },
                    onInternetRadio = { commands.add("Internet Radio") }
                )
            }
        }
        compose.onNodeWithText("Escolher rádio").assertDoesNotExist()
        compose.onNodeWithText("Mellow Mix").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Formato: FLAC · alterar").performScrollTo().performClick()
        compose.onNodeWithText("AAC").performClick()
        compose.onNodeWithText("Formato: AAC · alterar").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<String>(), commands) }
        compose.onNodeWithText("Ouvir no Pioneer").performScrollTo().performClick()
        compose.onNodeWithTag("nav-RADIOS").performClick()
        compose.onNodeWithText("Portugal").performClick()
        compose.onNodeWithText("Pesquisar rádios guardadas").performTextInput("Sesimbra")
        compose.onNodeWithText("Pesquisar rádios guardadas").performImeAction()
        compose.onNodeWithText("Sesimbra FM").performScrollTo().performClick()
        compose.onNodeWithTag("nav-RADIOS").assertIsSelected()
        compose.onNodeWithText("Sesimbra FM").assertIsSelected()
        compose.onNodeWithTag("nav-LISTEN").performClick()
        compose.onNodeWithText("Formato: MP3").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nav-RADIOS").performClick()
        compose.onNodeWithText("Sesimbra").assertIsDisplayed()
        compose.onNodeWithText("Sesimbra FM").assertIsDisplayed()
        compose.onNodeWithTag("nav-LISTEN").performClick()
        compose.onNodeWithText("Ouvir no telemóvel").performScrollTo().performClick()
        compose.onNodeWithText("Parar no telemóvel").performScrollTo().performClick()
        compose.onNodeWithText("Parar e desligar a partilha").performScrollTo().performClick()
        compose.onNodeWithTag("nav-PIONEER").performClick()
        compose.onNodeWithText("Music Server").performScrollTo().performClick()
        compose.onNodeWithText("Ativar lista no Music Server").performScrollTo().performClick()
        pressBack()
        compose.onNodeWithText("Internet Radio").performScrollTo().performClick()
        compose.onNodeWithText("Ativar Internet Radio").performScrollTo().performClick()
        pressBack()
        compose.onNodeWithText("Diagnóstico").performScrollTo().performClick()
        compose.onNodeWithText("Teste local de 9 segundos").performScrollTo().performClick()
        compose.onNodeWithText("Teste local").performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(
                listOf("Pioneer mellow-alternative.aac", "Telemóvel sesimbra.mp3", "Parar telemóvel", "Parar partilha", "Music Server", "Internet Radio"),
                commands
            )
        }
    }

    @Test
    fun catalogSelectionKeepsTheTabDuringPlayback() {
        var selection by mutableIntStateOf(0)
        var phone by mutableStateOf<PlaybackInfo?>(PlaybackInfo(stations.first().path))
        var pioneer by mutableStateOf<PlaybackInfo?>(null)
        var sharing by mutableStateOf(false)
        compose.setContent {
            RadioTheme {
                RadioScreen(
                    selected = selection,
                    stream = stations[selection],
                    status = "Pronto",
                    detail = "",
                    sharing = sharing,
                    phoneState = "",
                    phonePlayback = phone,
                    pioneerPlayback = pioneer,
                    onStationSelected = { selection = it },
                    onFormatSelected = {},
                    onPlayPioneer = {},
                    onPlayPhone = {},
                    onStopPhone = {},
                    onStopSharing = {},
                    onManual = {}
                )
            }
        }
        compose.onNodeWithTag("nav-RADIOS").performClick()
        compose.onNodeWithText("Main Mix").performClick()
        compose.onNodeWithTag("nav-RADIOS").assertIsSelected()
        compose.onNodeWithText("Main Mix").assertIsSelected()
        compose.runOnIdle {
            phone = null
            sharing = true
            pioneer = PlaybackInfo(stations.first().path)
        }
        compose.onNodeWithText("Global Mix").performClick()
        compose.onNodeWithTag("nav-RADIOS").assertIsSelected()
        compose.onNodeWithText("Global Mix").assertIsSelected()
        compose.runOnIdle { pioneer = null }
        // A server shared for the remote control alone is not a playback session.
        compose.onNodeWithText("Main Mix").performClick()
        compose.onNodeWithTag("nav-LISTEN").assertIsSelected()
        compose.onNodeWithText("Main Mix").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun favoriteDragCanReachPastTheVisibleLazyItems() {
        val favorites = stations.filterNot { it.isLocal }.map { it.path }
        var movedTo = -1
        compose.setContent {
            RadioTheme {
                RadioScreen(
                    selected = 0,
                    stream = stations.first(),
                    status = "Pronto",
                    detail = "",
                    sharing = false,
                    phoneState = "",
                    favorites = favorites,
                    onStationSelected = {},
                    onFormatSelected = {},
                    onPlayPioneer = {},
                    onPlayPhone = {},
                    onStopPhone = {},
                    onStopSharing = {},
                    onManual = {},
                    onFavoriteMoved = { _, to -> movedTo = to }
                )
            }
        }
        compose.onNodeWithTag("nav-RADIOS").performClick()
        val source = compose.onNodeWithContentDescription("Reordenar Mellow Mix")
        val listBounds = compose.onNodeWithTag("catalog-list").fetchSemanticsNode().boundsInRoot
        val initialLast = compose.onAllNodes(hasContentDescription("Reordenar", substring = true)).fetchSemanticsNodes()
            .map { it.boundsInRoot.bottom }.count { it <= listBounds.bottom } - 1
        val distance = listBounds.bottom - source.fetchSemanticsNode().boundsInRoot.center.y - 16f
        compose.mainClock.autoAdvance = false
        try {
            source.performTouchInput {
                down(center)
                moveTo(center + Offset(0f, distance))
            }
            compose.mainClock.advanceTimeBy(1400)
            compose.onNodeWithTag("catalog-list").performTouchInput { up() }
            compose.mainClock.advanceTimeByFrame()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle { assertTrue("Destino $movedTo, último visível inicialmente $initialLast", movedTo > initialLast) }
    }

    @Test
    fun artworkSlidesBesideTrackDetailsAndReturnsToCenter() {
        val station = stations.single { it.path == "cheese.flac" }
        val artwork = ByteArrayOutputStream().also { output ->
            Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.BLUE)
                compress(Bitmap.CompressFormat.PNG, 100, output)
                recycle()
            }
        }.toByteArray()
        var playback by mutableStateOf<PlaybackInfo?>(null)
        val track = TrackInfo("Música de teste", "Artista de teste", "Álbum de teste", coverData = artwork)
        compose.setContent {
            RadioTheme {
                RadioScreen(
                    selected = stations.indexOf(station),
                    stream = station,
                    status = "Partilha ativa",
                    detail = "Pioneer N-30",
                    sharing = false,
                    phoneState = "Telemóvel · sem reprodução",
                    onStationSelected = {},
                    onFormatSelected = {},
                    onPlayPioneer = {},
                    onPlayPhone = { playback = PlaybackInfo(station.path, track) },
                    onStopPhone = { playback = null },
                    onStopSharing = {},
                    onManual = {},
                    phonePlayback = playback
                )
            }
        }
        val artworkBounds = compose.onNodeWithTag("player-artwork").fetchSemanticsNode().boundsInWindow
        val stationBounds = compose.onNodeWithText(station.name).fetchSemanticsNode().boundsInWindow
        val controlBounds = compose.onNodeWithText("Ouvir no Pioneer").fetchSemanticsNode().boundsInWindow
        compose.onNodeWithText("Ouvir no telemóvel").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasContentDescription("Capa do álbum")).fetchSemanticsNodes().isNotEmpty() }
        // Scroll to the top again if the smaller viewport needed scrolling to reach the phone button.
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100000f) }
        val playingArtworkBounds = compose.onNodeWithTag("player-artwork").fetchSemanticsNode().boundsInWindow
        val trackBounds = compose.onNodeWithText("Música de teste").fetchSemanticsNode().boundsInWindow
        assertTrue(playingArtworkBounds.left < artworkBounds.left)
        assertTrue(trackBounds.left > playingArtworkBounds.right)
        assertEquals(stationBounds, compose.onNodeWithText(station.name).fetchSemanticsNode().boundsInWindow)
        assertEquals(controlBounds, compose.onNodeWithText("Ouvir no Pioneer").fetchSemanticsNode().boundsInWindow)
        compose.onNodeWithText("Música de teste").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Artista de teste").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Álbum de teste").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { playback = PlaybackInfo(station.path) }
        compose.onNodeWithText("Música de teste").assertDoesNotExist()
        assertEquals(artworkBounds, compose.onNodeWithTag("player-artwork").fetchSemanticsNode().boundsInWindow)
        compose.runOnIdle { playback = PlaybackInfo(station.path, track) }
        compose.onNodeWithText("Música de teste").assertIsDisplayed()
        compose.onNodeWithText("Parar no telemóvel").performScrollTo().performClick()
        compose.onNodeWithText("Música de teste").assertDoesNotExist()
        compose.onNodeWithContentDescription("Capa do álbum").assertDoesNotExist()
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100000f) }
        assertEquals(artworkBounds, compose.onNodeWithTag("player-artwork").fetchSemanticsNode().boundsInWindow)
        assertEquals(stationBounds, compose.onNodeWithText(station.name).fetchSemanticsNode().boundsInWindow)
    }
}
