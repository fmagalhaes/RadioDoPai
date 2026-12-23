package pt.radiodopai

import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.Wallpapers
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private enum class RadioDestination(val label: String, val icon: ImageVector) {
    LISTEN("Ouvir", Icons.Filled.PlayArrow),
    RADIOS("Rádios", Icons.Filled.Star),
    PIONEER("Pioneer", Icons.Filled.Settings)
}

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
    internetRadioStatus: String = "",
    favorites: List<String> = defaultFavoritePaths,
    onFavoriteChanged: (Int, Boolean) -> Unit = { _, _ -> },
    onFavoriteMoved: (Int, Int) -> Unit = { _, _ -> },
    discovery: @Composable ((() -> Unit, () -> Unit) -> Unit)? = null,
    onOpenBrowser: () -> Unit = {},
    onCloseBrowser: () -> Unit = {},
    directPlayback: Boolean = false,
    catalog: List<Station> = stations,
    onAddManual: (() -> Unit)? = null,
    onEditManual: ((Station) -> Unit)? = null,
    openPlayerRequest: Int = 0,
    spotify: SpotifyUiState = SpotifyUiState(),
    onStartSpotify: ((String, Boolean) -> Unit)? = null,
    onStopSpotify: () -> Unit = {}
) {
    var destination by rememberSaveable { mutableStateOf(RadioDestination.LISTEN) }
    var visited by rememberSaveable { mutableStateOf(arrayListOf(RadioDestination.LISTEN.name)) }
    var pioneerPage by rememberSaveable { mutableStateOf(PioneerPage.OVERVIEW) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val stateHolder = rememberSaveableStateHolder()
    val station = catalog[selected]
    val focus = LocalFocusManager.current
    fun navigate(target: RadioDestination) {
        if (target == RadioDestination.PIONEER && destination == target) pioneerPage = PioneerPage.OVERVIEW
        if (destination != target) focus.clearFocus()
        if (target.name !in visited) visited = ArrayList(visited + target.name)
        destination = target
    }
    LaunchedEffect(openPlayerRequest) {
        if (openPlayerRequest != 0) {
            if (dialog == "discovery") onCloseBrowser()
            dialog = null
            navigate(RadioDestination.LISTEN)
        }
    }
    BackHandler(destination != RadioDestination.LISTEN) {
        if (destination == RadioDestination.PIONEER && pioneerPage != PioneerPage.OVERVIEW) {
            pioneerPage = PioneerPage.OVERVIEW
        } else {
            navigate(RadioDestination.LISTEN)
        }
    }

    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding()) {
            val rail = maxWidth >= 600.dp
            val navigation: @Composable () -> Unit = {
                if (rail) {
                    NavigationRail(Modifier.fillMaxHeight()) {
                        RadioDestination.entries.forEach { item ->
                            NavigationRailItem(modifier = Modifier.testTag("nav-${item.name}"), selected = destination == item, onClick = {
                                navigate(item)
                            }, icon = { Icon(item.icon, null) }, label = { Text(item.label) })
                        }
                    }
                } else {
                    NavigationBar(Modifier.testTag("bottom-navigation")) {
                        RadioDestination.entries.forEach { item ->
                            NavigationBarItem(modifier = Modifier.testTag("nav-${item.name}"), selected = destination == item, onClick = {
                                navigate(item)
                            }, icon = { Icon(item.icon, null) }, label = { Text(item.label) })
                        }
                    }
                }
            }
            Row(Modifier.fillMaxSize()) {
                if (rail) navigation()
                Column(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
                    val activeScreen = destination
                    RadioAppBar(
                        title = when (activeScreen) {
                            RadioDestination.LISTEN -> "Rádio do Pai"
                            RadioDestination.RADIOS -> "Rádios guardadas"
                            RadioDestination.PIONEER -> pioneerPage.title
                        },
                        onBack = if (activeScreen == RadioDestination.PIONEER && pioneerPage != PioneerPage.OVERVIEW) {
                            { pioneerPage = PioneerPage.OVERVIEW }
                        } else {
                            null
                        },
                        actions = {
                            if (activeScreen == RadioDestination.RADIOS && discovery != null) {
                                TextButton(onClick = {
                                    focus.clearFocus()
                                    onOpenBrowser()
                                    dialog = "discovery"
                                }) { Text("Descobrir rádios") }
                            }
                            if (activeScreen == RadioDestination.RADIOS && onAddManual != null) {
                                IconButton(onClick = onAddManual) { Icon(Icons.Filled.Add, "Adicionar rádio") }
                            }
                        }
                    )
                    val screens = RadioDestination.entries.filter { it.name in visited || it == activeScreen }
                    val activeIndex = screens.indexOf(activeScreen)
                    // Retain already visited destinations, measuring and exposing only the active one.
                    Layout(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        content = {
                            screens.forEach { screen ->
                                key(screen) {
                                    val active = screen == activeScreen
                                    Box(Modifier.fillMaxSize().then(if (active) Modifier else Modifier.clearAndSetSemantics {})) {
                                        stateHolder.SaveableStateProvider(screen.name) {
                                            when (screen) {
                                                RadioDestination.LISTEN -> RadioPlayerScreen(
                                                    station = station,
                                                    stream = stream,
                                                    favorites = favorites,
                                                    status = status,
                                                    sharing = sharing,
                                                    directPlayback = directPlayback,
                                                    phoneState = phoneState,
                                                    pioneerPlayback = pioneerPlayback,
                                                    phonePlayback = phonePlayback,
                                                    onFavoriteChanged = { onFavoriteChanged(selected, it) },
                                                    onFormat = { dialog = "format" },
                                                    onPlayPioneer = onPlayPioneer,
                                                    onPlayPhone = onPlayPhone,
                                                    onStopSharing = onStopSharing,
                                                    onStopPhone = onStopPhone
                                                )
                                                RadioDestination.RADIOS -> RadioCatalogScreen(
                                                    selected,
                                                    favorites,
                                                    onFavoriteChanged,
                                                    onFavoriteMoved,
                                                    catalog = catalog,
                                                    onEditManual = onEditManual,
                                                    onSelect = {
                                                        onStationSelected(it)
                                                        if (directPlayback || pioneerPlayback != null || phonePlayback != null) {
                                                            focus.clearFocus()
                                                        } else {
                                                            navigate(RadioDestination.LISTEN)
                                                        }
                                                    }
                                                )
                                                RadioDestination.PIONEER -> PioneerScreen(
                                                    page = pioneerPage,
                                                    onPage = { pioneerPage = it },
                                                    status = status,
                                                    detail = detail,
                                                    sharing = sharing,
                                                    directPlayback = directPlayback,
                                                    internetAddress = internetRadioAddress,
                                                    internetStatus = internetRadioStatus,
                                                    onManual = onManual,
                                                    onInternetRadio = onInternetRadio,
                                                    onStopSharing = onStopSharing,
                                                    onDiagnostic = {
                                                        onStationSelected(diagnosticIndex)
                                                        navigate(RadioDestination.LISTEN)
                                                    },
                                                    onConfigure = { dialog = "internet-radio" },
                                                    spotify = spotify,
                                                    onStartSpotify = onStartSpotify,
                                                    onStopSpotify = onStopSpotify
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    ) { measurables, constraints ->
                        val current = measurables[activeIndex].measure(constraints)
                        layout(current.width, current.height) { current.placeRelative(0, 0) }
                    }
                    if (!keyboardVisible && destination != RadioDestination.LISTEN && (sharing || phonePlayback != null)) {
                        PlaybackSummary(station, pioneerPlayback, phonePlayback, sharing) { navigate(RadioDestination.LISTEN) }
                    }
                    if (!rail && !keyboardVisible) {
                        navigation()
                    } else {
                        Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)))
                    }
                }
            }
        }
    }
    when (dialog) {
        "discovery" -> discovery?.invoke(
            {
                onCloseBrowser()
                dialog = null
            },
            {
                onCloseBrowser()
                dialog = null
                navigate(RadioDestination.LISTEN)
            }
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
                        "As fontes FLAC são enviadas em LPCM de 16 bits se forem compatíveis. Para FLAC de maior resolução, usa MUSIC SERVER.",
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Fechar") } }
        )
        "format" -> FormatDialog(station, stream, onSelect = {
            onFormatSelected(it)
            dialog = null
        }, onDismiss = { dialog = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RadioAppBar(
    title: String,
    onBack: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        modifier = Modifier.testTag("screen-top-app-bar"),
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            }
        },
        actions = actions,
        // The screens and sheet already consume the safe system-bar insets.
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = containerColor)
    )
}

@Composable
internal fun FavoriteButton(station: Station, favorite: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilledIconToggleButton(
        checked = favorite,
        onCheckedChange = onChange,
        colors = IconButtonDefaults.filledIconToggleButtonColors(
            containerColor = Color.Transparent,
            contentColor = colors.onSurfaceVariant,
            checkedContainerColor = colors.primary,
            checkedContentColor = colors.onPrimary
        )
    ) {
        Icon(
            painter = if (favorite) rememberVectorPainter(Icons.Filled.Star) else painterResource(R.drawable.ic_star_outline),
            contentDescription = if (favorite) "Remover ${station.name} das favoritas" else "Adicionar ${station.name} às favoritas",
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
internal fun StationLogo(station: Station, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = Color(0xFFF1F1F1)) {
        val bitmap = if (station.logoUrl.isBlank()) {
            null
        } else {
            val remoteLogo by produceState<android.graphics.Bitmap?>(null, station.logoUrl) {
                value = null
                value = NowPlaying.radioLogo(station.logoUrl)
            }
            remoteLogo
        }
        if (bitmap == null) {
            Image(painterResource(stationLogoResource(station)), contentDescription = null, modifier = Modifier.padding(4.dp), contentScale = ContentScale.Fit)
        } else {
            Image(bitmap.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
        }
    }
}

internal data class NowPlayingDetails(val track: TrackInfo? = null, val artwork: AlbumArtwork? = null)

@Composable
internal fun nowPlayingDetails(station: Station, playback: PlaybackInfo?, pollStation: Boolean = true): NowPlayingDetails {
    if (playback == null || station.isLocal) return NowPlayingDetails()
    return key(station.path) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val radioTrack by produceState<TrackInfo?>(null, station.canonicalPath(), pollStation) {
            value = null
            if (pollStation && hasStationMetadata(station)) {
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
            val cover by produceState<AlbumArtwork?>(null, track) {
                val coverTrack = track?.takeIf { pollStation || it.coverData != null }
                value = coverTrack?.let { NowPlaying.cover(it, allowLookup = station.path != spotifyStation.path) }
            }
            cover
        }
        NowPlayingDetails(track, artwork)
    }
}

@Composable
internal fun RadioArtwork(station: Station, artwork: AlbumArtwork?, modifier: Modifier) {
    if (artwork == null) {
        StationLogo(station, modifier)
    } else {
        Image(artwork.bitmap.asImageBitmap(), "Capa do álbum", modifier.clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Fit)
    }
}

@Composable
internal fun TrackDetails(details: NowPlayingDetails, showStation: String? = null) {
    val typography = MaterialTheme.typography
    val track = details.track
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showStation != null) Text(showStation, style = typography.labelLarge)
        if (track == null) {
            Text("Informação da emissão indisponível", style = typography.bodyMedium)
        } else {
            Text(track.title, style = typography.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (track.artist.isNotBlank()) Text(track.artist, style = typography.bodyLarge)
            val album = track.album.ifBlank { details.artwork?.album.orEmpty() }
            if (album.isNotBlank()) Text(album, style = typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun NowPlayingPanel(playback: PlaybackInfo, showStation: Boolean = false, pollStation: Boolean = true) {
    val station = allStreams().find { it.path == playback.streamPath } ?: playback.station ?: return
    if (station.isLocal) return
    val details = nowPlayingDetails(station, playback, pollStation)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RadioArtwork(station, details.artwork, Modifier.size(64.dp))
        Box(Modifier.weight(1f)) { TrackDetails(details, showStation = station.name.takeIf { showStation }) }
    }
}

// Keep unused list scroll and fling movement from reaching the sheet's dismissal gesture.
internal object StationListScrollConnection : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = Offset(0f, available.y)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = Velocity(0f, available.y)
}

@Composable
@Suppress("DEPRECATION")
internal fun SheetSystemBars(surface: Color) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = surface.luminance() > 0.5f
            isAppearanceLightNavigationBars = surface.luminance() > 0.5f
        }
    }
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
@Preview(name = "Tablet horizontal", showBackground = true, widthDp = 1280, heightDp = 800, locale = "pt-rPT", apiLevel = 34)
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
