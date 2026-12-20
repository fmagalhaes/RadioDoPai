package pt.radiodopai

import android.content.ComponentName
import android.content.Context
import androidx.concurrent.futures.await
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class PhonePlaybackController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val mutableStatus = MutableStateFlow("Telemóvel · sem reprodução")
    val status = mutableStatus.asStateFlow()
    private var future: ListenableFuture<MediaController>? = null
    private var connection: Deferred<MediaController>? = null
    private var controller: MediaController? = null
    private var request: Job? = null
    private var playRequest: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateStatus(player)
        }
    }

    init {
        scope.launch {
            try {
                connect().await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A subsequent playback request can retry the connection.
            }
        }
    }

    private fun connect(): Deferred<MediaController> {
        connection?.let { return it }
        val newFuture = MediaController.Builder(
            context,
            SessionToken(context, ComponentName(context, PhonePlaybackService::class.java))
        ).setListener(object : MediaController.Listener {
            override fun onDisconnected(mediaController: MediaController) {
                if (controller === mediaController) {
                    closeConnection()
                    mutableStatus.value = "Telemóvel · sem reprodução"
                }
            }
        }).buildAsync()
        future = newFuture
        return scope.async(start = CoroutineStart.LAZY) {
            try {
                val player = newFuture.await()
                controller = player
                player.addListener(listener)
                updateStatus(player)
                player
            } catch (e: Exception) {
                if (future === newFuture) closeConnection()
                throw e
            }
        }.also { connection = it }
    }

    private fun updateStatus(player: Player) {
        val title = player.mediaMetadata.title
        mutableStatus.value = when {
            player.playerError != null -> "Não foi possível reproduzir esta emissão no telemóvel."
            title == null -> "Telemóvel · sem reprodução"
            player.isPlaying -> "A tocar no telemóvel · $title"
            player.playbackState == Player.STATE_BUFFERING -> "A preparar no telemóvel · $title"
            player.playbackState == Player.STATE_READY -> "Em pausa no telemóvel · $title"
            player.playbackState == Player.STATE_ENDED -> "Terminado no telemóvel · $title"
            else -> "Reprodução no telemóvel parada."
        }
    }

    fun play(station: Station) {
        mutableStatus.value = "A preparar a emissão no telemóvel…"
        playRequest = submit("Não foi possível iniciar a reprodução no telemóvel.") { player ->
            val uri = if (station.isLocal) {
                "android.resource://${context.packageName}/${R.raw.teste}"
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
            updateStatus(player)
        }
    }

    fun switchIfPlaying(station: Station) {
        val player = controller
        val playing = player != null && player.playWhenReady && player.playerError == null &&
            (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY)
        if (playRequest?.isActive == true || (request?.isActive != true && playing)) {
            play(station)
        }
    }

    fun stop() {
        playRequest = null
        submit("Não foi possível parar a reprodução no telemóvel.") { player ->
            player.stop()
            mutableStatus.value = "Reprodução no telemóvel parada."
        }
    }

    private fun submit(errorMessage: String, action: (MediaController) -> Unit): Job {
        request?.cancel()
        val job = scope.launch {
            try {
                action(connect().await())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableStatus.value = errorMessage
            }
        }
        request = job
        return job
    }

    private fun closeConnection() {
        controller?.removeListener(listener)
        controller = null
        connection = null
        val oldFuture = future
        future = null
        oldFuture?.let { MediaController.releaseFuture(it) }
    }

    fun close() {
        request?.cancel()
        connection?.cancel()
        closeConnection()
    }
}
