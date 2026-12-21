package pt.radiodopai

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.Wallpapers
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RadioScreen(
    selected: Int,
    stream: Station,
    status: String,
    detail: String,
    sharing: Boolean,
    phoneState: String,
    onStationSelected: (Int) -> Unit,
    onFormatSelected: (Station) -> Unit,
    onPlayPioneer: () -> Unit,
    onPlayPhone: () -> Unit,
    onStopPhone: () -> Unit,
    onStopSharing: () -> Unit,
    onManual: () -> Unit,
    pioneerPlayback: PlaybackInfo? = null,
    phonePlayback: PlaybackInfo? = null,
    onInternetRadio: () -> Unit = {},
    internetRadioAddress: String = "",
    internetRadioStatus: String = ""
) {
    val station = stations[selected]
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val actionModifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)

    Surface(modifier = Modifier.fillMaxSize(), color = colors.surface) {
        Box(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxSize()
                    .verticalScroll(scroll)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Rádio do Pai", style = typography.headlineLarge, fontWeight = FontWeight.Medium)
                    Text(detail.ifEmpty { "Pioneer N-30" }, style = typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)
                ) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Estação selecionada", style = typography.labelLarge)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            StationLogo(station, Modifier.size(72.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    if (station.isLocal) "Teste local" else station.name,
                                    style = typography.headlineMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (station.isLocal) "9 segundos" else station.description.ifBlank { station.group },
                                    style = typography.bodyLarge
                                )
                            }
                        }
                        if (stationFormats(station).size > 1) {
                            FilledTonalButton(
                                onClick = { dialog = "format" },
                                modifier = actionModifier,
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.surfaceContainerHigh, contentColor = colors.onSurface)
                            ) {
                                Text("Formato: ${stream.format} · alterar", style = typography.titleMedium)
                            }
                        } else {
                            Text("Formato: ${stream.format}", style = typography.titleMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { dialog = FAV },
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onPrimaryContainer)
                            ) {
                                Text("Favoritas", style = typography.titleMedium)
                            }
                            OutlinedButton(
                                onClick = { dialog = PT },
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onPrimaryContainer)
                            ) {
                                Text("Portugal", style = typography.titleMedium)
                            }
                        }
                        Button(
                            onClick = onPlayPioneer,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        ) {
                            Text("Ouvir no Pioneer", style = typography.titleLarge, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                val current = pioneerPlayback?.takeIf { it.streamPath == stream.path } ?: phonePlayback?.takeIf { it.streamPath == stream.path }
                if (!station.isLocal && current != null) {
                    Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("A tocar", style = typography.titleLarge)
                            NowPlayingPanel(current)
                        }
                    }
                }
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pioneer · Estado da partilha", style = typography.titleLarge)
                        Text(status, style = typography.bodyLarge, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        if (pioneerPlayback != null && pioneerPlayback.streamPath != stream.path) {
                            NowPlayingPanel(pioneerPlayback, showStation = true)
                        }
                        if (sharing) {
                            FilledTonalButton(
                                onClick = onStopSharing,
                                modifier = actionModifier,
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer)
                            ) {
                                Text("Parar e desligar a partilha", style = typography.titleMedium)
                            }
                        }
                    }
                }
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Telemóvel", style = typography.titleLarge)
                        Text(phoneState, style = typography.bodyLarge, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        if (phonePlayback != null && phonePlayback.streamPath != stream.path) {
                            NowPlayingPanel(phonePlayback, showStation = true)
                        }
                        FilledTonalButton(onClick = onPlayPhone, modifier = actionModifier) {
                            Text("Ouvir no telemóvel", style = typography.titleMedium)
                        }
                        OutlinedButton(onClick = onStopPhone, modifier = actionModifier) {
                            Text("Parar no telemóvel", style = typography.titleMedium)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Preferes o comando?", style = typography.titleLarge)
                    Text("Ativa a lista e seleciona MUSIC SERVER › Radio do Pai Android no N-30. A Mellow Mix FLAC é a primeira opção.", style = typography.bodyLarge)
                    FilledTonalButton(onClick = onManual, modifier = actionModifier) {
                        Text("Ativar lista no Music Server", style = typography.titleMedium)
                    }
                    Text(
                        "Usa apenas o Wi-Fi de casa. A lista fica acessível aos equipamentos da rede enquanto a partilha estiver ativa. Podes bloquear o ecrã. Toca em Parar quando terminares. A partilha desliga-se após 15 minutos sem utilização.",
                        style = typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                    Text("Internet Radio (experimental)", style = typography.titleMedium)
                    Text("Permite consultar as rádios no menu INTERNET RADIO do Pioneer através de um proxy local.", style = typography.bodyMedium)
                    if (internetRadioStatus.isNotEmpty()) {
                        Text(internetRadioStatus, style = typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    if (internetRadioAddress.isNotEmpty()) {
                        Text("Proxy: $internetRadioAddress", style = typography.titleMedium)
                        TextButton(onClick = { dialog = "internet-radio" }) { Text("Como configurar o Pioneer") }
                    } else {
                        OutlinedButton(onClick = onInternetRadio, modifier = actionModifier) { Text("Ativar Internet Radio", style = typography.titleMedium) }
                    }
                    OutlinedButton(
                        onClick = {
                            onStationSelected(stations.lastIndex)
                            scope.launch { scroll.animateScrollTo(0) }
                        },
                        modifier = actionModifier
                    ) {
                        Text("Teste local de 9 segundos", style = typography.titleMedium)
                    }
                }
            }
            SystemBarProtection()
        }
    }

    when (val currentDialog = dialog) {
        FAV, PT -> StationDialog(
            group = currentDialog,
            selected = selected,
            onSelect = {
                onStationSelected(it)
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        "internet-radio" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Configurar Internet Radio") },
            text = {
                Text(
                    "No N-30, abre SETUP › Network Setting › Network Configuration › Proxy Setup. " +
                        "Escolhe Use Proxy Server e indica o endereço ${internetRadioAddress.substringBefore(':')} e a porta $INTERNET_RADIO_PORT. " +
                        "Depois escolhe INTERNET RADIO › Rádio do Pai › Diagnóstico › Teste local 9 s. Usa o DNS habitual da rede. " +
                        "Quando deixares de usar este modo, escolhe Do Not Use Proxy Server no N-30. " +
                        "As fontes FLAC são enviadas em LPCM de 16 bits se forem compatíveis. Para FLAC de maior resolução, usa MUSIC SERVER."
                )
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Fechar") } }
        )
        "format" -> FormatDialog(
            station = station,
            stream = stream,
            onSelect = {
                onFormatSelected(it)
                dialog = null
            },
            onDismiss = { dialog = null }
        )
    }
}

@Composable
private fun StationLogo(station: Station, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = Color(0xFFF1F1F1)) {
        Image(painterResource(stationLogoResource(station)), contentDescription = null, modifier = Modifier.padding(4.dp), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun NowPlayingPanel(playback: PlaybackInfo, showStation: Boolean = false) {
    val station = allStreams().find { it.path == playback.streamPath } ?: return
    if (station.isLocal) return
    key(station.path) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val radioTrack by produceState<TrackInfo?>(null, station.canonicalPath()) {
            if (hasStationMetadata(station)) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        value = NowPlaying.stationTrack(station)
                        delay(15000)
                    }
                }
            }
        }
        val track = radioTrack ?: playback.track
        val artwork = key(track) {
            val cover by produceState<AlbumArtwork?>(null, track) { value = track?.let { NowPlaying.cover(it) } }
            cover
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (artwork == null) {
                StationLogo(station, Modifier.size(100.dp))
            } else {
                Image(artwork.bitmap.asImageBitmap(), "Capa do álbum", Modifier.size(100.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Fit)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showStation) Text(station.name, style = MaterialTheme.typography.labelLarge)
                if (track == null) {
                    Text("Informação da emissão indisponível", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(track.title, style = MaterialTheme.typography.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    if (track.artist.isNotBlank()) Text(track.artist, style = MaterialTheme.typography.bodyLarge)
                    val album = track.album.ifBlank { artwork?.album.orEmpty() }
                    if (album.isNotBlank()) Text(album, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.SystemBarProtection() {
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val top = with(density) { insets.getTop(this).toDp() }
    val bottom = with(density) { insets.getBottom(this).toDp() }
    val surface = MaterialTheme.colorScheme.surface
    val fade = 16.dp

    if (top > 0.dp) {
        Spacer(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top + fade)
                .background(
                    Brush.verticalGradient(
                        0f to surface,
                        top / (top + fade) to surface.copy(alpha = 0.9f),
                        1f to surface.copy(alpha = 0f)
                    )
                )
        )
    }
    if (bottom > 0.dp) {
        Spacer(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom + fade)
                .background(
                    Brush.verticalGradient(
                        0f to surface.copy(alpha = 0f),
                        fade / (bottom + fade) to surface.copy(alpha = 0.9f),
                        1f to surface
                    )
                )
        )
    }
}

@Composable
private fun StationDialog(group: String, selected: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (group == PT) "Rádios portuguesas" else "Favoritas") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup()) {
                for (index in entries(group)) {
                    val station = stations[index]
                    ListItem(
                        headlineContent = { Text(station.name, style = typography.titleMedium) },
                        supportingContent = if (station.description.isNotBlank()) {
                            { Text(station.description) }
                        } else {
                            null
                        },
                        trailingContent = {
                            Surface(
                                color = if (station.format == "FLAC") colors.primary else colors.secondaryContainer,
                                contentColor = if (station.format == "FLAC") colors.onPrimary else colors.onSecondaryContainer,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(station.format, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = typography.labelMedium)
                            }
                        },
                        leadingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                RadioButton(selected = index == selected, onClick = null)
                                StationLogo(station, Modifier.size(40.dp))
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = colors.surfaceContainerHigh),
                        modifier = Modifier.selectable(selected = index == selected, role = Role.RadioButton, onClick = { onSelect(index) })
                    )
                }
                if (group == FAV) {
                    Text("Emissões encerradas", Modifier.padding(top = 16.dp), style = typography.titleSmall)
                    Text("Chill Out Zone · 2024\nMcIntosh Music · 2023", style = typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}

@Composable
private fun FormatDialog(station: Station, stream: Station, onSelect: (Station) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (station.path == "jb.flac") "Escolher formato · emissão com falhas recentes" else "Escolher formato") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup()) {
                stationFormats(station).forEachIndexed { index, option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(selected = option.path == stream.path, role = Role.RadioButton, onClick = { onSelect(option) }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = option.path == stream.path, onClick = null)
                        Text(option.format + if (index == 0) " · qualidade preferida" else "", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Preview(
    name = "Material You claro",
    showBackground = true,
    widthDp = 412,
    heightDp = 900,
    locale = "pt-rPT",
    apiLevel = 34,
    wallpaper = Wallpapers.BLUE_DOMINATED_EXAMPLE
)
@Preview(
    name = "Material You escuro",
    showBackground = true,
    widthDp = 412,
    heightDp = 900,
    locale = "pt-rPT",
    apiLevel = 34,
    wallpaper = Wallpapers.BLUE_DOMINATED_EXAMPLE,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Preview(name = "Android 11", showBackground = true, widthDp = 412, heightDp = 900, locale = "pt-rPT", apiLevel = 30)
@Composable
private fun RadioScreenPreview() {
    RadioTheme {
        RadioScreen(
            selected = 0,
            stream = stations.first(),
            status = "Liga o N-30 e usa a rede Wi-Fi de casa.",
            detail = "",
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
