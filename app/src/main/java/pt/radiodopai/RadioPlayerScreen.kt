package pt.radiodopai

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.Wallpapers
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun RadioPlayerScreen(
    station: Station,
    stream: Station,
    favorites: List<String>,
    status: String,
    sharing: Boolean,
    directPlayback: Boolean,
    phoneState: String,
    pioneerPlayback: PlaybackInfo?,
    phonePlayback: PlaybackInfo?,
    onFavoriteChanged: (Boolean) -> Unit,
    onFormat: () -> Unit,
    onPlayPioneer: () -> Unit,
    onPlayPhone: () -> Unit,
    onStopSharing: () -> Unit,
    onStopPhone: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val current = pioneerPlayback?.takeIf { it.streamPath == stream.path }
        ?: phonePlayback?.takeIf { it.streamPath == stream.path }
    val currentDetails = nowPlayingDetails(stream, current, pollStation = current === pioneerPlayback)
    val phoneActive = phonePlayback != null || phoneState.startsWith("Em pausa no telemóvel")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val availableWidth = this.maxWidth
        val availableHeight = this.maxHeight
        val wide = availableWidth >= 680.dp || (availableHeight < 480.dp && availableWidth >= 520.dp)
        val compactHeight = availableHeight < 560.dp
        val artworkSize = when {
            wide -> 260.dp
            compactHeight -> 120.dp
            else -> 180.dp
        }
        val artwork: @Composable () -> Unit = {
            PlayerArtworkHeader(station, currentDetails, artworkSize)
        }
        val controls: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(if (station.isLocal) "Teste local" else station.name, style = typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                        val subtitle = if (station.isLocal) "9 segundos" else station.description
                        if (subtitle.isNotBlank()) Text(subtitle, style = typography.bodyLarge, color = colors.onSurfaceVariant)
                    }
                    if (!station.isLocal) FavoriteButton(station, station.path in favorites, onFavoriteChanged)
                }
                if (stationFormats(station).size > 1) {
                    OutlinedButton(
                        onClick = onFormat,
                        modifier = Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text("Formato: ${stream.format} · alterar")
                    }
                } else {
                    Text("Formato: ${stream.format}", style = typography.titleMedium)
                }
                if (sharing && directPlayback) {
                    Button(
                        onClick = onStopSharing,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer)
                    ) { Text("Parar e desligar a partilha", style = typography.titleMedium) }
                } else {
                    Button(onClick = onPlayPioneer, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                        Icon(Icons.Filled.PlayArrow, null)
                        Text("Ouvir no Pioneer", Modifier.padding(start = 8.dp), style = typography.titleLarge)
                    }
                    if (sharing) {
                        OutlinedButton(onClick = onStopSharing, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Parar e desligar a partilha")
                        }
                    }
                }
                Text(status, style = typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (pioneerPlayback != null && pioneerPlayback.streamPath != stream.path) {
                    Text("No Pioneer", style = typography.titleSmall)
                    NowPlayingPanel(pioneerPlayback, showStation = true)
                }
                HorizontalDivider(color = colors.outlineVariant)
                if (phoneActive) {
                    FilledTonalButton(onClick = onStopPhone, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Parar no telemóvel", style = typography.titleMedium)
                    }
                    if (phonePlayback == null) {
                        TextButton(onClick = onPlayPhone, modifier = Modifier.fillMaxWidth()) { Text("Ouvir no telemóvel") }
                    }
                } else {
                    FilledTonalButton(onClick = onPlayPhone, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Ouvir no telemóvel", style = typography.titleMedium)
                    }
                }
                if (phoneState.isNotBlank() && phoneState != "Telemóvel · sem reprodução") {
                    Text(phoneState, style = typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (phonePlayback != null && phonePlayback.streamPath != stream.path) {
                    NowPlayingPanel(phonePlayback, showStation = true, pollStation = false)
                }
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = if (wide) 1060.dp else 560.dp).fillMaxSize()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.Top) {
                        Box(Modifier.weight(1f)) { artwork() }
                        Box(Modifier.weight(1.25f)) { controls() }
                    }
                } else {
                    artwork()
                    controls()
                }
            }
        }
    }
}

@Composable
private fun PlayerArtworkHeader(station: Station, details: NowPlayingDetails, artworkSize: Dp) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = this.maxWidth
        val hasTrack = details.track?.let { it.title.isNotBlank() || it.artist.isNotBlank() || it.album.isNotBlank() } == true
        val centeredSize = minOf(artworkSize, availableWidth)
        val sideSize = minOf(centeredSize, availableWidth * 0.42f)
        val detailsWidth = (availableWidth - sideSize - 12.dp).coerceAtLeast(0.dp)
        val imageSize by animateDpAsState(if (hasTrack) sideSize else centeredSize, tween(320), label = "Artwork size")
        val imageOffset by animateDpAsState(if (hasTrack) 0.dp else (availableWidth - centeredSize) / 2, tween(320), label = "Artwork position")
        Box(Modifier.fillMaxWidth().heightIn(min = centeredSize)) {
            RadioArtwork(
                station,
                details.artwork,
                Modifier.align(Alignment.CenterStart).offset(x = imageOffset).size(imageSize).testTag("player-artwork")
            )
            AnimatedContent(
                targetState = details.takeIf { hasTrack },
                modifier = Modifier.align(Alignment.CenterEnd).width(detailsWidth),
                transitionSpec = { fadeIn(tween(160, delayMillis = 220)) togetherWith fadeOut(tween(100)) },
                label = "Track details"
            ) { visibleDetails ->
                if (visibleDetails != null) TrackDetails(visibleDetails)
            }
        }
    }
}

@Composable
internal fun PlaybackSummary(
    selected: Station,
    pioneerPlayback: PlaybackInfo?,
    phonePlayback: PlaybackInfo?,
    sharing: Boolean,
    onOpen: () -> Unit
) {
    val playback = pioneerPlayback ?: phonePlayback
    val station = playback?.let { active -> allStreams().find { it.path == active.streamPath } ?: active.station } ?: selected
    val label = when {
        pioneerPlayback != null && phonePlayback != null && pioneerPlayback.streamPath != phonePlayback.streamPath -> "Pioneer · telemóvel também ativo"
        pioneerPlayback != null && phonePlayback != null -> "Pioneer e telemóvel"
        pioneerPlayback != null -> "Pioneer"
        phonePlayback != null && sharing -> "Telemóvel · partilha ativa"
        phonePlayback != null -> "Telemóvel"
        else -> "Partilha Pioneer ativa"
    }
    Surface(
        onClick = onOpen,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag("playback-summary")
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StationLogo(station, Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
                Text(playback?.track?.title ?: if (playback == null) label else station.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (playback != null) Text(label, style = MaterialTheme.typography.bodySmall)
            }
            Text("Ver", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Preview(
    name = "Leitor claro",
    showBackground = true,
    widthDp = 412,
    heightDp = 900,
    locale = "pt-rPT",
    apiLevel = 34,
    wallpaper = Wallpapers.BLUE_DOMINATED_EXAMPLE
)
@Preview(
    name = "Leitor escuro",
    showBackground = true,
    widthDp = 412,
    heightDp = 900,
    locale = "pt-rPT",
    apiLevel = 34,
    wallpaper = Wallpapers.BLUE_DOMINATED_EXAMPLE,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun RadioPlayerScreenPreview() {
    RadioPlayerPreviewContent(playing = false)
}

@Preview(name = "Em reprodução", showBackground = true, widthDp = 412, heightDp = 900, locale = "pt-rPT", apiLevel = 34)
@Preview(name = "Tablet horizontal", showBackground = true, widthDp = 1280, heightDp = 800, locale = "pt-rPT", apiLevel = 34)
@Composable
private fun RadioPlayerScreenPlayingPreview() {
    RadioPlayerPreviewContent(playing = true)
}

@Composable
private fun RadioPlayerPreviewContent(playing: Boolean) {
    val station = stations.first()
    RadioTheme {
        Surface(Modifier.fillMaxSize()) {
            RadioPlayerScreen(
                station = station,
                stream = station,
                favorites = listOf(station.path),
                status = "Liga o N-30 e usa a rede Wi-Fi de casa.",
                sharing = false,
                directPlayback = false,
                phoneState = if (playing) "A ouvir no telemóvel" else "Telemóvel · sem reprodução",
                pioneerPlayback = null,
                phonePlayback = if (playing) PlaybackInfo(station.path, TrackInfo("Título da música", "Artista", "Álbum")) else null,
                onFavoriteChanged = {},
                onFormat = {},
                onPlayPioneer = {},
                onPlayPhone = {},
                onStopSharing = {},
                onStopPhone = {}
            )
        }
    }
}
