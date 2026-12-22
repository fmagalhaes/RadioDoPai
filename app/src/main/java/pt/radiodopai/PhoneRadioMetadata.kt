package pt.radiodopai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private const val TRACK_ARTIST = "pt.radiodopai.trackArtist"

internal fun MediaMetadata.streamTrack(station: Station): TrackInfo? = streamTrack(station, title?.toString())?.let {
    val realArtist = extras?.getString(TRACK_ARTIST) ?: artist?.toString()?.takeIf(String::isNotBlank)
    it.copy(
        title = if (realArtist != null) title.toString() else it.title,
        artist = realArtist ?: it.artist,
        album = albumTitle?.toString().orEmpty(),
        coverUrl = artworkUri?.toString(),
        coverData = artworkData?.takeIf { data -> data.size <= 2 * 1024 * 1024 && artworkDataType != MediaMetadata.PICTURE_TYPE_PUBLISHER_STUDIO_LOGO }
    )
}

internal fun radioMediaMetadata(station: Station, track: TrackInfo?, logo: ByteArray?, cover: ByteArray?, album: String): MediaMetadata {
    val title = track?.title ?: station.label
    val artist = if (track == null) {
        station.description.ifBlank { if (station.isLocal) "" else "Rádio em direto" }
    } else {
        listOf(track.artist, station.label).filter(String::isNotBlank).joinToString(" · ")
    }
    return MediaMetadata.Builder()
        .setTitle(title)
        .setDisplayTitle(title)
        .setArtist(artist)
        .setSubtitle(artist)
        .setStation(station.name)
        .setAlbumTitle(album.takeIf(String::isNotBlank))
        .setArtworkData(cover ?: logo, if (cover != null) MediaMetadata.PICTURE_TYPE_FRONT_COVER else MediaMetadata.PICTURE_TYPE_PUBLISHER_STUDIO_LOGO)
        .setExtras(track?.let { Bundle().apply { putString(TRACK_ARTIST, it.artist) } })
        .build()
}

/** Publishes radio metadata independently of the audio source and the Activity lifecycle. */
@OptIn(UnstableApi::class)
internal class PhoneRadioMetadata(
    private val context: Context,
    private val source: Player,
    private val scope: CoroutineScope
) : ForwardingSimpleBasePlayer(object : ForwardingPlayer(source) {
    // ExoPlayer 1.5.1 can still report loading just after stop(), but SimpleBasePlayer rejects that state.
    override fun isLoading(): Boolean = playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED && super.isLoading()
}) {
    private var station: Station? = null
    private var job: Job? = null
    private val streamTrack = MutableStateFlow<TrackInfo?>(null)
    private var track: TrackInfo? = null
    private var logo: ByteArray? = null
    private var cover: ByteArray? = null
    private var album = ""
    private var publishedMetadata: MediaMetadata? = null

    init {
        source.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                refresh()
            }
        })
    }

    private fun refresh() {
        val current = allStreams().find { it.path == source.currentMediaItem?.mediaId }
        val active = source.playbackState == Player.STATE_BUFFERING || source.playbackState == Player.STATE_READY
        if (station != current || (!active && job != null)) {
            job?.cancel()
            job = null
            station = current
            streamTrack.value = null
            track = null
            cover = null
            album = ""
            logo = current?.let(::stationLogo)
            publish()
        }
        if (current != null && active && !current.isLocal) {
            streamTrack.value = source.mediaMetadata.streamTrack(current)
            if (job == null) startMetadata(current)
        }
    }

    private fun startMetadata(current: Station) {
        job = scope.launch {
            val stationTrack = MutableStateFlow<TrackInfo?>(null)
            if (hasStationMetadata(current)) {
                launch {
                    while (true) {
                        stationTrack.value = NowPlaying.stationTrack(current)
                        delay(15000)
                    }
                }
            }
            if (current.logoUrl.isNotBlank()) {
                launch {
                    NowPlaying.radioLogo(current.logoUrl)?.let {
                        logo = it.imageBytes()
                        publish()
                    }
                }
            }
            var artworkJob: Job? = null
            combine(stationTrack, streamTrack) { radio, stream -> radio ?: stream }.collect { nowPlaying ->
                if (track != nowPlaying) {
                    artworkJob?.cancel()
                    track = nowPlaying
                    cover = null
                    album = nowPlaying?.album.orEmpty()
                    publish()
                    artworkJob = launch {
                        val artwork = nowPlaying?.let { NowPlaying.cover(it) }
                        if (artwork != null) {
                            cover = artwork.bitmap.imageBytes()
                            album = artwork.album.ifBlank { album }
                            publish()
                        }
                    }
                }
            }
        }
    }

    private fun publish() {
        publishedMetadata = station?.let { radioMediaMetadata(it, track, logo, cover, album) }
        invalidateState()
    }

    override fun getState(): State {
        val state = super.getState()
        val metadata = publishedMetadata?.takeIf { station?.path == source.currentMediaItem?.mediaId } ?: return state
        return state.buildUpon().setPlaylist(source.currentTimeline, source.currentTracks, metadata).build()
    }

    private fun stationLogo(station: Station): ByteArray? {
        val drawable = ContextCompat.getDrawable(context, stationLogoResource(station)) ?: return null
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val scale = 224f / maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight, 1)
        val width = (drawable.intrinsicWidth * scale).toInt().coerceAtLeast(1)
        val height = (drawable.intrinsicHeight * scale).toInt().coerceAtLeast(1)
        drawable.setBounds((256 - width) / 2, (256 - height) / 2, (256 + width) / 2, (256 + height) / 2)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFFF1F1F1.toInt())
        drawable.draw(canvas)
        return bitmap.imageBytes().also { bitmap.recycle() }
    }

    private fun Bitmap.imageBytes(): ByteArray = ByteArrayOutputStream().use { output ->
        compress(Bitmap.CompressFormat.JPEG, 85, output)
        output.toByteArray()
    }
}
