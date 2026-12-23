package pt.radiodopai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal const val OPEN_PHONE_PLAYER = "pt.radiodopai.OPEN_PHONE_PLAYER"

class MainActivity : ComponentActivity() {
    private var openPlayerRequest by mutableIntStateOf(0)
    private val model: RadioViewModel by viewModels()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.executePendingAction()
    }

    private fun request(mode: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            model.requestNotificationPermission(mode)
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            model.execute(mode)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent.getBooleanExtra(OPEN_PHONE_PLAYER, false)) openPlayerRequest++
        enableEdgeToEdge()
        setContent {
            val state by model.uiState.collectAsStateWithLifecycle()
            val browser by model.browserState.collectAsStateWithLifecycle()
            val manual by model.manualState.collectAsStateWithLifecycle()
            val spotifyRuntime = remember { SpotifyRuntime(application) }
            RadioTheme {
                RadioScreen(
                    selected = state.selected,
                    stream = state.stream,
                    status = state.sharing.status,
                    detail = state.sharing.detail,
                    sharing = state.sharing.active,
                    phoneState = state.phoneStatus,
                    pioneerPlayback = state.sharing.playback,
                    phonePlayback = state.phonePlayback,
                    favorites = state.favorites,
                    onFavoriteChanged = model::setFavorite,
                    onFavoriteMoved = model::moveFavorite,
                    discovery = { dismiss, selected ->
                        BrowserSheet(browser, model::searchBrowser, model::addBrowserRadio, dismiss, selected)
                    },
                    onOpenBrowser = model::openBrowser,
                    onCloseBrowser = model::closeBrowser,
                    onStationSelected = model::chooseStation,
                    onFormatSelected = model::chooseFormat,
                    onPlayPioneer = { request(PLAY) },
                    onPlayPhone = { request(PHONE) },
                    onStopPhone = model::stopPhone,
                    onStopSharing = { model.execute(END) },
                    onManual = { request(MANUAL) },
                    onInternetRadio = { request(INTERNET_RADIO) },
                    internetRadioAddress = state.sharing.internetRadioAddress,
                    internetRadioStatus = state.sharing.internetRadioStatus,
                    directPlayback = state.sharing.directPlayback,
                    onAddManual = { model.openManualRadio() },
                    onEditManual = model::openManualRadio,
                    catalog = state.catalog,
                    openPlayerRequest = openPlayerRequest,
                    spotify = state.sharing.spotify.copy(
                        supported = spotifyRuntime.supported,
                        configured = spotifyRuntime.configured
                    ),
                    onStartSpotify = model::startSpotify,
                    onStopSpotify = model::stopSpotify
                )
                manual?.let {
                    ManualRadioDialog(it, model::changeManualRadio, model::testManualRadio, model::saveManualRadio, model::deleteManualRadio, model::closeManualRadio)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(OPEN_PHONE_PLAYER, false)) openPlayerRequest++
    }
}
