package pt.radiodopai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale

internal data class BrowserUiState(
    val query: BrowserQuery = BrowserQuery(),
    val radios: List<BrowserRadio> = emptyList(),
    val nextOffset: Int? = null,
    val searched: Boolean = false,
    val loading: Boolean = false,
    val importing: String? = null,
    val added: Boolean = false,
    val error: String = ""
)

internal fun countryCode(text: String): String? {
    val value = text.trim()
    if (value.isEmpty()) return ""
    return Locale.getISOCountries().firstOrNull { code -> code.equals(value, true) || countryName(code).equals(value, true) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BrowserSheet(
    state: BrowserUiState,
    onSearch: (BrowserQuery, Boolean) -> Unit,
    onAdd: (BrowserRadio) -> Unit,
    onDismiss: () -> Unit,
    onSelected: () -> Unit = onDismiss
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var name by rememberSaveable { mutableStateOf(state.query.name) }
    var country by rememberSaveable { mutableStateOf(countryName(state.query.country)) }
    var tag by rememberSaveable { mutableStateOf(state.query.tag) }
    var flac by rememberSaveable { mutableStateOf(state.query.flacOnly) }
    var popular by rememberSaveable { mutableStateOf(state.query.popular) }
    var invalidCountry by rememberSaveable { mutableStateOf(false) }
    val busy = state.loading || state.importing != null
    fun search() {
        val code = countryCode(country)
        invalidCountry = code == null
        if (code != null) {
            focus.clearFocus()
            onSearch(BrowserQuery(name, code, tag, flac, popular), false)
        }
    }
    LaunchedEffect(state.added) {
        if (state.added) onSelected()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxHeight(),
        sheetState = sheet,
        sheetMaxWidth = Dp.Unspecified,
        shape = RectangleShape,
        containerColor = colors.surfaceContainerHigh,
        dragHandle = {
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
                BottomSheetDefaults.DragHandle()
            }
        },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        SheetSystemBars(colors.surfaceContainerHigh)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).imePadding()) {
            RadioAppBar(
                title = "Descobrir rádios",
                containerColor = colors.surfaceContainerHigh,
                actions = { TextButton(onClick = onDismiss) { Text("Fechar") } }
            )
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val wide = maxWidth >= 700.dp || (maxHeight < 420.dp && maxWidth >= 540.dp)
                val filters: @Composable () -> Unit = {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Nome da rádio") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { if (!busy) search() })
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = country,
                                onValueChange = {
                                    country = it
                                    invalidCountry = false
                                },
                                label = { Text("País") },
                                placeholder = { Text("Portugal") },
                                isError = invalidCountry,
                                supportingText = if (invalidCountry) ({ Text("Nome ou código ISO") }) else null,
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = tag,
                                onValueChange = { tag = it },
                                label = { Text("Género") },
                                placeholder = { Text("Jazz") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = flac, onClick = { flac = !flac }, label = { Text("FLAC") })
                            FilterChip(selected = popular, onClick = { popular = !popular }, label = { Text(if (popular) "Popularidade" else "A–Z") })
                            Button(onClick = ::search, enabled = !busy, modifier = Modifier.align(Alignment.CenterVertically)) { Text("Pesquisar") }
                        }
                        if (state.error.isNotEmpty()) Text(state.error, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                        if (state.importing != null) Text("A confirmar o formato da emissão…", style = MaterialTheme.typography.bodyMedium)
                        if (busy) CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally))
                    }
                }
                val results: @Composable () -> Unit = {
                    LazyColumn(Modifier.fillMaxSize().nestedScroll(StationListScrollConnection)) {
                        if (state.radios.isEmpty() && state.searched && !busy && state.error.isEmpty()) {
                            item { Text("Nenhuma emissão compatível nesta página.", Modifier.padding(20.dp)) }
                        }
                        items(state.radios, key = { it.key }) { radio ->
                            val station = radio.preferred.station()
                            val saved = existingBrowserRadio(radio)
                            val formats = saved?.let { stationFormats(it).map { stream -> stream.format } } ?: radio.streams.map { it.format }
                            val formatLabel = formats.distinct().joinToString(" · ")
                            ListItem(
                                headlineContent = { Text(saved?.name ?: station.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(
                                        listOf(countryName(radio.preferred.country), formatLabel, radio.preferred.bitrate.takeIf { it > 0 && saved == null }?.let { "$it kbps" }.orEmpty())
                                            .filter { it.isNotEmpty() }.joinToString(" · ")
                                    )
                                },
                                leadingContent = { StationLogo(saved ?: station, Modifier.size(44.dp)) },
                                trailingContent = {
                                    TextButton(onClick = {
                                        focus.clearFocus()
                                        onAdd(radio)
                                    }, enabled = !busy) { Text(if (saved == null) "Guardar" else "Escolher") }
                                }
                            )
                        }
                        if (state.nextOffset != null) {
                            item {
                                TextButton(onClick = { onSearch(state.query, true) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text("Mais rádios")
                                }
                            }
                        }
                        item { Text("Catálogo Radio Browser", Modifier.padding(20.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
                    }
                }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1f).fillMaxHeight().nestedScroll(StationListScrollConnection).verticalScroll(rememberScrollState())) { filters() }
                        Box(Modifier.weight(1.3f).fillMaxHeight()) { results() }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        filters()
                        Box(Modifier.weight(1f)) { results() }
                    }
                }
            }
        }
    }
}
