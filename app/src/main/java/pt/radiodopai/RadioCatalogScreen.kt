package pt.radiodopai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RadioCatalogScreen(
    selected: Int,
    favorites: List<String>,
    onFavoriteChanged: (Int, Boolean) -> Unit,
    onFavoriteMoved: (Int, Int) -> Unit,
    catalog: List<Station>,
    onSelect: (Int) -> Unit,
    onEditManual: ((Station) -> Unit)? = null
) {
    var group by rememberSaveable { mutableStateOf(FAV) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val controls: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                label = { Text("Pesquisar rádios guardadas") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = if (query.isNotEmpty()) ({ TextButton(onClick = { query = "" }) { Text("Limpar") } }) else null
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(FAV, PT, ALL).forEach { filter ->
                    FilterChip(
                        selected = group == filter,
                        onClick = { group = filter },
                        label = { Text(if (filter == ALL) "Todas" else filter) }
                    )
                }
            }
        }
    }
    val list: @Composable () -> Unit = {
        key(group, query) {
            CatalogStationList(group, query, selected, favorites, onFavoriteChanged, onFavoriteMoved, catalog, onSelect, onEditManual)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp || (maxHeight < 420.dp && maxWidth >= 540.dp)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (wide) {
                Row(Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 20.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState())) { controls() }
                    Box(Modifier.weight(1.35f).fillMaxHeight()) { list() }
                }
            } else {
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    controls()
                    Box(Modifier.weight(1f).fillMaxWidth()) { list() }
                }
            }
        }
    }
}

@Composable
private fun CatalogStationList(
    group: String,
    query: String,
    selected: Int,
    favorites: List<String>,
    onFavoriteChanged: (Int, Boolean) -> Unit,
    onFavoriteMoved: (Int, Int) -> Unit,
    catalog: List<Station>,
    onSelect: (Int) -> Unit,
    onEditManual: ((Station) -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val listState = rememberLazyListState()
    val drag = remember(listState) { FavoriteDragState(listState) }
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    val maxStep = with(LocalDensity.current) { 12.dp.toPx() }
    val indices = remember(catalog, favorites, group, query) {
        val search = query.trim()
        when (group) {
            FAV -> favoriteEntries(favorites, catalog)
            PT -> entries(PT, catalog)
            else -> catalog.indices.filter { !catalog[it].isLocal }
        }.filter { catalog[it].name.contains(search, ignoreCase = true) || catalog[it].description.contains(search, ignoreCase = true) }
    }
    val favoriteSet = remember(favorites) { favorites.toSet() }
    val reorderable = group == FAV && query.isBlank() && indices.size > 1
    val target = drag.target(indices)
    LaunchedEffect(drag.activeIndex) {
        while (drag.activeIndex != null) {
            delay(16)
            val amount = drag.scrollAmount(edge, maxStep)
            if ((amount > 0f && listState.canScrollForward) || (amount < 0f && listState.canScrollBackward)) {
                listState.dispatchRawDelta(amount)
            }
        }
    }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        LazyColumn(
            Modifier.fillMaxSize().selectableGroup().testTag("catalog-list"),
            state = listState,
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            if (indices.isEmpty()) {
                item {
                    Text(
                        if (group == FAV && favorites.isEmpty()) {
                            "Ainda não tens rádios favoritas. Toca na estrela junto de uma rádio para a guardar."
                        } else {
                            "Nenhuma rádio encontrada."
                        },
                        Modifier.padding(12.dp),
                        style = typography.bodyLarge
                    )
                }
            }
            items(indices, key = { it }) { index ->
                val station = catalog[index]
                CatalogStationRow(
                    station = station,
                    selected = index == selected,
                    favorite = station.path in favoriteSet,
                    dropping = index == target,
                    modifier = Modifier.graphicsLayer { alpha = if (drag.activeIndex == index) 0f else 1f },
                    onFavoriteChanged = { onFavoriteChanged(index, it) },
                    onSelect = { onSelect(index) },
                    onEdit = if (station.isManual && onEditManual != null) ({ onEditManual(station) }) else null,
                    trailing = if (reorderable) {
                        { FavoriteDragHandle(index, station.name, indices, drag, onFavoriteMoved) }
                    } else {
                        null
                    }
                )
            }
            if (group == FAV && query.isBlank()) {
                item {
                    Text("Emissões encerradas", Modifier.padding(top = 16.dp, start = 12.dp), style = typography.titleSmall)
                    Text("Chill Out Zone · 2024\nMcIntosh Music · 2023", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        // Keep the dragged row under the pointer even while its lazy item scrolls out of view.
        drag.activeIndex?.let { index ->
            val station = catalog[index]
            CatalogStationRow(
                station = station,
                selected = index == selected,
                favorite = station.path in favoriteSet,
                floating = true,
                modifier = Modifier.offset { IntOffset(0, drag.top.roundToInt()) }.clearAndSetSemantics {},
                onFavoriteChanged = {},
                onSelect = {},
                onEdit = if (station.isManual && onEditManual != null) ({}) else null,
                trailing = {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_drag_handle), null)
                    }
                }
            )
        }
    }
}

@Composable
private fun CatalogStationRow(
    station: Station,
    selected: Boolean,
    favorite: Boolean,
    modifier: Modifier = Modifier,
    dropping: Boolean = false,
    floating: Boolean = false,
    onFavoriteChanged: (Boolean) -> Unit,
    onSelect: () -> Unit,
    trailing: (@Composable () -> Unit)?,
    onEdit: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shape = MaterialTheme.shapes.medium
    val highlighted = selected || dropping
    val background = when {
        floating -> colors.surfaceContainerHigh
        highlighted -> colors.primary.copy(alpha = 0.08f).compositeOver(colors.surface)
        else -> colors.surface
    }
    Row(
        modifier.fillMaxWidth().background(background, shape)
            .then(if (highlighted) Modifier.border(1.dp, colors.primary.copy(alpha = 0.45f), shape) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ListItem(
            headlineContent = { Text(station.name, style = typography.titleMedium) },
            supportingContent = {
                Text(listOf(station.format, station.description).filter { it.isNotBlank() }.joinToString(" · "), style = typography.bodyMedium)
            },
            leadingContent = { StationLogo(station, Modifier.size(48.dp)) },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = colors.onSurface,
                supportingColor = colors.onSurfaceVariant
            ),
            modifier = Modifier.weight(1f).selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
        )
        if (onEdit != null) IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Editar ${station.name}") }
        FavoriteButton(station, favorite, onFavoriteChanged)
        trailing?.invoke()
    }
}
