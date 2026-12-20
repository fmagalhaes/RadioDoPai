package pt.radiodopai

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as MediaPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : ComponentActivity() {
    private val phoneMode = "phone"
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var phoneRequest = 0
    private var phoneState by mutableStateOf("Telemóvel · sem reprodução")
    private val phoneListener = object : MediaPlayer.Listener {
        override fun onPlayerError(error: PlaybackException) {
            phoneState = "Não foi possível reproduzir esta emissão no telemóvel."
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) phoneState = "A ouvir no telemóvel · ${controller?.mediaMetadata?.title ?: "Rádio"}"
        }
    }
    private val prefs by lazy { getSharedPreferences(PREFS, 0) }
    private var selected by mutableIntStateOf(0)
    private var selectedFormatPath by mutableStateOf<String?>(null)
    private var pending: String? = null
    private var status by mutableStateOf(State.status)
    private var detail by mutableStateOf(State.detail)
    private var sharing by mutableStateOf(State.active)
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending?.let { launch(it) }
        pending = null
    }
    private val h = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            status = State.status
            detail = State.detail
            sharing = State.active
            controller?.let { player ->
                val title = player.mediaMetadata.title
                if (title != null && player.playerError == null) {
                    phoneState = when {
                        player.isPlaying -> "A tocar no telemóvel · $title"
                        player.playbackState == MediaPlayer.STATE_BUFFERING -> "A preparar no telemóvel · $title"
                        player.playbackState == MediaPlayer.STATE_READY -> "Em pausa no telemóvel · $title"
                        player.playbackState == MediaPlayer.STATE_ENDED -> "Terminado no telemóvel · $title"
                        else -> "Reprodução no telemóvel parada."
                    }
                }
            }
            h.postDelayed(this, 450)
        }
    }

    private fun selectedStream(): Station = stationFormats(stations[selected]).find { it.path == selectedFormatPath } ?: stations[selected]

    private fun choose(index: Int) {
        selected = index
        selectedFormatPath = null
        if (!stations[index].isLocal) prefs.edit().putString("lastPath", stations[index].path).apply()
    }

    private fun request(mode: String) {
        if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked", false) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            prefs.edit().putBoolean("asked", true).apply()
            pending = mode
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            launch(mode)
        }
    }

    private fun launch(mode: String) {
        if (mode == phoneMode) {
            playOnPhone(selectedStream())
            return
        }
        val cmd = Intent(this, RadioService::class.java).setAction(mode).putExtra("index", selected)
            .putExtra("formatPath", selectedStream().path)
        try {
            if (mode == END) startService(cmd) else startForegroundService(cmd)
        } catch (_: Exception) {
            State.status = "Abre a aplicação e volta a tentar."
        }
    }

    private fun playOnPhone(station: Station) {
        val ticket = ++phoneRequest
        phoneState = "A preparar a emissão no telemóvel…"
        val future = controllerFuture ?: MediaController.Builder(
            this,
            SessionToken(this, ComponentName(this, PhonePlaybackService::class.java))
        ).buildAsync().also { controllerFuture = it }
        future.addListener({
            if (ticket != phoneRequest || isDestroyed) return@addListener
            try {
                val player = future.get()
                if (controller !== player) {
                    controller = player
                    player.addListener(phoneListener)
                }
                val uri = if (station.isLocal) {
                    "android.resource://$packageName/${R.raw.teste}"
                } else {
                    classicalHttpSource(station.source) ?: station.source
                }
                val item = MediaItem.Builder().setUri(uri).setMediaMetadata(
                    MediaMetadata.Builder().setTitle(station.label).build()
                )
                if (station.isHls) item.setMimeType(MimeTypes.APPLICATION_M3U8)
                player.setMediaItem(item.build())
                player.prepare()
                player.play()
            } catch (_: Exception) {
                phoneState = "Não foi possível iniciar a reprodução no telemóvel."
            }
        }, { task -> h.post(task) })
    }

    private fun stopPhone() {
        val ticket = ++phoneRequest
        val future = controllerFuture ?: MediaController.Builder(
            this,
            SessionToken(this, ComponentName(this, PhonePlaybackService::class.java))
        ).buildAsync().also { controllerFuture = it }
        future.addListener({
            if (ticket != phoneRequest || isDestroyed) return@addListener
            try {
                val player = future.get()
                if (controller !== player) {
                    controller = player
                    player.addListener(phoneListener)
                }
                player.stop()
                phoneState = "Reprodução no telemóvel parada."
            } catch (_: Exception) {
                phoneState = "Não foi possível parar a reprodução no telemóvel."
            }
        }, { task -> h.post(task) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val remembered = savedInstanceState?.getString("selectedPath")
            ?: prefs.getString("lastPath", null)
            ?: previousStation(prefs.getInt("station", 0))
        selected = stations.indexOfFirst { it.path == remembered }.coerceAtLeast(0)
        selectedFormatPath = savedInstanceState?.getString("selectedFormatPath")
        pending = savedInstanceState?.getString("pending")
        enableEdgeToEdge()
        setContent {
            RadioTheme {
                RadioScreen(
                    selected = selected,
                    stream = selectedStream(),
                    status = status,
                    detail = detail,
                    sharing = sharing,
                    phoneState = phoneState,
                    onStationSelected = ::choose,
                    onFormatSelected = { selectedFormatPath = it.path },
                    onPlayPioneer = { request(PLAY) },
                    onPlayPhone = { request(phoneMode) },
                    onStopPhone = ::stopPhone,
                    onStopSharing = { launch(END) },
                    onManual = { request(MANUAL) }
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pending", pending)
        outState.putString("selectedPath", stations[selected].path)
        outState.putString("selectedFormatPath", selectedFormatPath)
    }

    override fun onResume() {
        super.onResume()
        val future = controllerFuture ?: MediaController.Builder(
            this,
            SessionToken(this, ComponentName(this, PhonePlaybackService::class.java))
        ).buildAsync().also { controllerFuture = it }
        future.addListener({
            if (!isDestroyed) {
                runCatching {
                    val player = future.get()
                    if (controller !== player) {
                        controller = player
                        player.addListener(phoneListener)
                    }
                }
            }
        }, { task -> h.post(task) })
        refresh.run()
    }

    override fun onPause() {
        h.removeCallbacks(refresh)
        super.onPause()
    }

    override fun onDestroy() {
        phoneRequest++
        controller?.removeListener(phoneListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
        super.onDestroy()
    }
}
