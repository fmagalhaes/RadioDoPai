package pt.radiodopai

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadioBrowserScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun opensManualFormTestsAndSavesAnEmission() {
        var saved: ManualRadioDraft? = null
        compose.setContent {
            var draft by remember { mutableStateOf<ManualRadioDraft?>(null) }
            RadioTheme {
                RadioScreen(
                    selected = 0,
                    stream = stations.first(),
                    status = "Pronto",
                    detail = "",
                    sharing = false,
                    phoneState = "",
                    onStationSelected = {},
                    onFormatSelected = {},
                    onPlayPioneer = {},
                    onPlayPhone = {},
                    onStopPhone = {},
                    onStopSharing = {},
                    onManual = {},
                    onAddManual = { draft = ManualRadioDraft() }
                )
                draft?.let { current ->
                    ManualRadioDialog(current, { draft = it }, {
                        draft = current.copy(name = "Rádio exemplo", probe = StreamProbe("FLAC", "Rádio exemplo"))
                    }, {
                        saved = current
                        draft = null
                    }, {}, { draft = null })
                }
            }
        }
        compose.onNodeWithText("Rádios").performClick()
        compose.onNodeWithContentDescription("Adicionar rádio").performClick()
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        compose.onNodeWithText("URL da emissão").performTextInput("https://example.com/live")
        compose.onNodeWithText("Testar emissão").performClick()
        compose.onNodeWithText("Emissão confirmada · FLAC").assertIsDisplayed()
        compose.onNodeWithText("Guardar").performClick()
        compose.runOnIdle {
            assertEquals("https://example.com/live", saved?.url)
            assertEquals("Rádio exemplo", saved?.name)
            assertTrue(saved?.favorite == true)
        }
    }

    @Test
    fun opensDiscoveryFiltersAndSelectsRadio() {
        val stream = BrowserStream(
            "12345678-0000-0000-0000-000000000001",
            "Jazz Exemplo",
            "https://example.com/flac",
            "FLAC",
            800,
            "PT",
            "example.com",
            ""
        )
        val radio = browserRadios(listOf(stream)).single()
        var query: BrowserQuery? = null
        var selected: BrowserRadio? = null
        compose.setContent {
            var state by remember { mutableStateOf(BrowserUiState(radios = listOf(radio), searched = true)) }
            RadioTheme {
                RadioScreen(
                    selected = 0,
                    stream = stations.first(),
                    status = "Pronto",
                    detail = "",
                    sharing = false,
                    phoneState = "",
                    onStationSelected = {},
                    onFormatSelected = {},
                    onPlayPioneer = {},
                    onPlayPhone = {},
                    onStopPhone = {},
                    onStopSharing = {},
                    onManual = {},
                    discovery = { dismiss, selectedRadio ->
                        BrowserSheet(state, { value, _ -> query = value }, { value ->
                            selected = value
                            state = state.copy(added = true)
                        }, dismiss, selectedRadio)
                    }
                )
            }
        }
        compose.onNodeWithText("Rádios").performClick()
        compose.onNodeWithText("Descobrir rádios").performClick()
        compose.onNode(hasTestTag("screen-top-app-bar") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNode(hasText("FLAC") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Pesquisar").performClick()
        compose.runOnIdle { assertTrue(query?.flacOnly == true) }
        compose.onNodeWithText("Jazz Exemplo").assertIsDisplayed()
        compose.onNodeWithText("Guardar").performClick()
        compose.runOnIdle { assertEquals(radio, selected) }
        compose.onNodeWithText("Fechar").assertDoesNotExist()
    }
}
