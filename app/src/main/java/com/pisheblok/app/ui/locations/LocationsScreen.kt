package com.pisheblok.app.ui.locations

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pisheblok.app.R
import com.pisheblok.app.data.model.Section
import com.pisheblok.app.ui.components.AddTile
import com.pisheblok.app.ui.components.CompactAddButton
import com.pisheblok.app.ui.components.EmptyState
import com.pisheblok.app.ui.components.ItemRow
import com.pisheblok.app.ui.components.LocalAppContainer
import com.pisheblok.app.ui.components.LocationCard
import com.pisheblok.app.ui.components.QtyDialog
import com.pisheblok.app.ui.components.SummaryFilter
import com.pisheblok.app.ui.components.SummaryStrip
import com.pisheblok.app.ui.motion.LocalMotionEnabled
import com.pisheblok.app.ui.motion.staggerIn
import com.pisheblok.app.ui.theme.Blok
import kotlinx.coroutines.launch

/**
 * Generic drill-down browser: used for the Food tab (rooms -> places -> sections)
 * and the Chemicals tab (floors -> rooms -> places -> sections).
 *
 * Поиск живёт в отдельном flow — набор текста не пересобирает список.
 * Уход на уровень глубже — выезд контента снизу (пружина 500/0.80).
 * Колбэки списков стабильные (remember) — элементы LazyColumn не
 * рекомпозируют при каждом символе поиска.
 */
@Composable
fun LocationsScreen(section: Section, title: String, onGoShopping: () -> Unit = {}) {
    val container = LocalAppContainer.current
    val vm: LocationsViewModel = viewModel(key = section.name) {
        LocationsViewModel(container.repository, section)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val summaryFilter by vm.activeSummaryFilter.collectAsStateWithLifecycle()
    val motionOn = LocalMotionEnabled.current

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val addedMsg = stringResource(R.string.added_to_list)

    // Состояния-холдеры: лямбды ниже захватывают их объекты и потому
    // стабильны между рекомпозициями.
    var showAddLocation by rememberSaveable { mutableStateOf(false) }
    val editLocation = remember { mutableStateOf<LocationUi?>(null) }
    var showAddItem by rememberSaveable { mutableStateOf(false) }
    val editItem = remember { mutableStateOf<ItemUi?>(null) }
    val buyItem = remember { mutableStateOf<ItemUi?>(null) }
    val buyUrgent = remember { mutableStateOf(true) }

    // ---------- стабильные колбэки для списков ----------
    val onOpen: (String) -> Unit = remember { { vm.open(it) } }
    val onEditLocation: (LocationUi) -> Unit = remember { { editLocation.value = it } }
    val onAddLocation: () -> Unit = remember { { showAddLocation = true } }
    val onAddItem: () -> Unit = remember { { showAddItem = true } }
    val onBuyFromList: (ItemUi) -> Unit = remember { { buyItem.value = it; buyUrgent.value = true } }
    val onBuySearch: (ItemUi) -> Unit = remember { { if (!it.deleted) buyItem.value = it } }
    val onEditFromList: (ItemUi) -> Unit = remember { { editItem.value = it } }
    val onEditSearch: (ItemUi) -> Unit = remember { { if (!it.deleted) editItem.value = it } }
    val onDeleteFromList: (ItemUi) -> Unit = remember { { vm.deleteItem(it.id) } }
    val onDeleteSearch: (ItemUi) -> Unit = remember { { if (!it.deleted) vm.deleteItem(it.id) } }

    BackHandler(enabled = search.active) { vm.setSearch(false) }
    // Фильтр сводки перехватывает «назад» раньше уровня drill-down.
    BackHandler(enabled = !search.active && summaryFilter != null) { vm.clearSummaryFilter() }
    BackHandler(enabled = state.depth > 0 && !search.active) { vm.back() }

    // Выбранный фильтр опустел (товары поправили) — закрываем сами.
    LaunchedEffect(summaryFilter, summary.expired.size, summary.low.size) {
        when (summaryFilter) {
            SummaryFilter.EXPIRED -> if (summary.expired.isEmpty()) vm.clearSummaryFilter()
            SummaryFilter.LOW -> if (summary.low.isEmpty()) vm.clearSummaryFilter()
            null -> {}
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ---------- header: каскадный влёт статичных секций ----------
            Column(Modifier.padding(horizontal = Blok.Space.l)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.staggerIn(0),
                ) {
                    if (!search.active && state.depth > 0) {
                        IconButton(onClick = { vm.back() }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    if (search.active) {
                        val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
                        LaunchedEffect(Unit) {
                            kotlinx.coroutines.delay(150)
                            focusRequester.requestFocus()
                        }
                        OutlinedTextField(
                            value = search.query,
                            onValueChange = { vm.setQuery(it) },
                            placeholder = { Text(stringResource(R.string.search_hint)) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .testTag("search_field"),
                        )
                    } else {
                        Text(
                            text = when {
                                state.depth == 0 -> title
                                else -> state.currentName ?: ""
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Добавление товара — в шапке: FAB накрывал кнопки строк.
                    if (!search.active && state.depth > 0) {
                        IconButton(onClick = onAddItem) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.add_item),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(onClick = {
                        if (search.active) vm.setSearch(false) else vm.setSearch(true)
                    }) {
                        Icon(
                            if (search.active) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.cd_search),
                        )
                    }
                }
                // Крошки — только пройденные уровни: текущий уровень уже в H1.
                if (!search.active && state.pathNames.size > 1) {
                    val crumbs = state.pathNames.dropLast(1)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .staggerIn(1),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        crumbs.forEachIndexed { index, name ->
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(vertical = 6.dp)
                                    .clickable { vm.backTo(index) },
                            )
                            Text(
                                text = "›",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }

            // ---------- body: выезд снизу при уходе вглубь / в поиск ----------
            // Спецификации захватываем до лямбд перехода.
            val fade = if (motionOn) tween<Float>(220) else snap<Float>()
            val rise = if (motionOn)
                androidx.compose.animation.core.spring<IntOffset>(dampingRatio = 0.8f, stiffness = 500f)
            else snap<IntOffset>()

            AnimatedContent(
                targetState = Triple(search.active, state.depth, summaryFilter != null),
                transitionSpec = {
                    val entering = targetState.first || targetState.second > initialState.second
                    if (entering) {
                        slideInVertically(rise) { it / 4 } + fadeIn(fade) togetherWith
                            fadeOut(fade) + slideOutVertically(rise) { -it / 8 }
                    } else {
                        fadeIn(fade) + slideInVertically(rise) { -it / 8 } togetherWith
                            fadeOut(fade) + slideOutVertically(rise) { it / 4 }
                    }
                },
                label = "drilldown",
            ) { (searching, _, filtered) ->
                if (searching) {
                    SearchResults(
                        search = search,
                        onBuy = onBuySearch,
                        onEdit = onEditSearch,
                        onDelete = onDeleteSearch,
                    )
                } else if (filtered) {
                    SummaryResults(
                        items = if (summaryFilter == SummaryFilter.EXPIRED)
                            summary.expired else summary.low,
                        onBuy = onBuySearch,
                        onEdit = onEditSearch,
                        onDelete = onDeleteSearch,
                    )
                } else {
                    LocationsBody(
                        section = section,
                        state = state,
                        summary = summary,
                        summaryFilter = summaryFilter,
                        onExpired = { vm.toggleSummaryFilter(SummaryFilter.EXPIRED) },
                        onLow = { vm.toggleSummaryFilter(SummaryFilter.LOW) },
                        onGoShopping = onGoShopping,
                        onOpen = onOpen,
                        onEditLocation = onEditLocation,
                        onAddLocation = onAddLocation,
                        onAddItem = onAddItem,
                        onBuy = onBuyFromList,
                        onEdit = onEditFromList,
                        onDelete = onDeleteFromList,
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    // ---------- dialogs ----------
    if (showAddLocation) {
        AddLocationDialog(
            titleRes = LocationsViewModel.addLabelRes(section, state.depth),
            iconSet = com.pisheblok.app.ui.components.ICONS_ANIMATED,
            initialName = null,
            initialIcon = null,
            onConfirm = { name, icon ->
                vm.addLocation(name, icon)
                showAddLocation = false
            },
            onDismiss = { showAddLocation = false },
        )
    }
    editLocation.value?.let { loc ->
        AddLocationDialog(
            titleRes = R.string.edit,
            iconSet = com.pisheblok.app.ui.components.ICONS_ANIMATED,
            initialName = loc.name,
            initialIcon = loc.icon,
            onConfirm = { name, icon ->
                vm.updateLocation(loc.id, name, icon)
                editLocation.value = null
            },
            onDismiss = { editLocation.value = null },
            onDelete = {
                // Hold-to-confirm уже отработал внутри диалога — удаляем сразу.
                editLocation.value = null
                vm.deleteLocation(loc.id)
            },
        )
    }
    if (showAddItem) {
        val locationId = state.currentId
        if (locationId != null) {
            EditItemSheet(
                section = section,
                editing = null,
                suggestions = suggestions,
                onDismiss = { showAddItem = false },
                onSave = { name, qty, unit, category, expiry, minQty, barcode ->
                    vm.addItem(locationId, name, qty, unit, category, expiry, minQty, barcode)
                    showAddItem = false
                },
            )
        } else {
            showAddItem = false
        }
    }
    editItem.value?.let { item ->
        EditItemSheet(
            section = section,
            editing = item,
            suggestions = suggestions,
            onDismiss = { editItem.value = null },
            onSave = { name, qty, unit, category, expiry, minQty, barcode ->
                vm.updateItem(item.id, name, qty, unit, category, expiry, minQty, barcode)
                editItem.value = null
            },
        )
    }
    buyItem.value?.let { item ->
        QtyDialog(
            title = stringResource(R.string.buy_qty_question),
            subtitle = item.name,
            unit = item.unit,
            confirmText = stringResource(R.string.add_to_list),
            onConfirm = { input ->
                scope.launch { snackbar.showSnackbar(addedMsg) }
                vm.addBuy(item, input.qty, input.note, buyUrgent.value)
                buyItem.value = null
            },
            onDismiss = { buyItem.value = null },
            urgent = buyUrgent.value,
            onUrgentChange = { buyUrgent.value = it },
        )
    }
}

@Composable
private fun SearchResults(
    search: SearchState,
    onBuy: (ItemUi) -> Unit,
    onEdit: (ItemUi) -> Unit,
    onDelete: (ItemUi) -> Unit,
) {
    if (search.results.isEmpty()) {
        EmptyState(
            emoji = "📖",
            title = stringResource(R.string.search_empty),
            subtitle = "",
        )
    } else {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Blok.Space.l, vertical = Blok.Space.s),
            verticalArrangement = Arrangement.spacedBy(Blok.Space.s),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(search.results, key = { it.id }) { item ->
                ItemRow(
                    name = item.name,
                    qty = item.qty,
                    unit = item.unit,
                    category = item.category,
                    expiry = item.expiry,
                    isLow = item.isLow,
                    locationPath = if (item.locationPath.isBlank())
                        stringResource(R.string.search_place_removed)
                    else item.locationPath,
                    onBuy = { onBuy(item) },
                    onEdit = { onEdit(item) },
                    onDelete = { onDelete(item) },
                    deleted = item.deleted,
                )
            }
        }
    }
}

/** Плоский список товаров выбранного фильтра сводки (по всей секции). */
@Composable
private fun SummaryResults(
    items: List<ItemUi>,
    onBuy: (ItemUi) -> Unit,
    onEdit: (ItemUi) -> Unit,
    onDelete: (ItemUi) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyState(
            emoji = "🌻",
            title = stringResource(R.string.summary_all_clear),
            subtitle = "",
        )
    } else {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Blok.Space.l, vertical = Blok.Space.s),
            verticalArrangement = Arrangement.spacedBy(Blok.Space.s),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(items, key = { it.id }) { item ->
                ItemRow(
                    name = item.name,
                    qty = item.qty,
                    unit = item.unit,
                    category = item.category,
                    expiry = item.expiry,
                    isLow = item.isLow,
                    locationPath = if (item.locationPath.isBlank())
                        stringResource(R.string.search_place_removed)
                    else item.locationPath,
                    onBuy = { onBuy(item) },
                    onEdit = { onEdit(item) },
                    onDelete = { onDelete(item) },
                )
            }
        }
    }
}

@Composable
private fun LocationsBody(
    section: Section,
    state: BrowserState,
    summary: SummaryState,
    summaryFilter: SummaryFilter?,
    onExpired: () -> Unit,
    onLow: () -> Unit,
    onGoShopping: () -> Unit,
    onOpen: (String) -> Unit,
    onEditLocation: (LocationUi) -> Unit,
    onAddLocation: () -> Unit,
    onAddItem: () -> Unit,
    onBuy: (ItemUi) -> Unit,
    onEdit: (ItemUi) -> Unit,
    onDelete: (ItemUi) -> Unit,
) {
    val addLabel = stringResource(LocationsViewModel.addLabelRes(section, state.depth))
    // Плитка добавления — в сетке, пока на уровне нет товаров; иначе
    // компактная кнопка у заголовка «Продукты».
    val addInGrid = !(state.depth >= 2 && state.itemsHere.isNotEmpty())
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale

    LazyColumn(
        contentPadding = PaddingValues(
            start = Blok.Space.l,
            end = Blok.Space.l,
            top = Blok.Space.s,
            bottom = Blok.Space.navClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(Blok.Space.m10),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Сводка «что требует внимания» — только на корне секции.
        if (state.depth == 0 &&
            (summary.expired.isNotEmpty() || summary.low.isNotEmpty() || summary.toBuy > 0)
        ) {
            item(key = "summary") {
                SummaryStrip(
                    expiredCount = summary.expired.size,
                    lowCount = summary.low.size,
                    toBuyCount = summary.toBuy,
                    selected = summaryFilter,
                    onExpired = onExpired,
                    onLow = onLow,
                    onToBuy = onGoShopping,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
        if (state.depth == 0 && state.children.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    emoji = if (section == Section.FOOD) "🍳" else "🏠",
                    title = stringResource(
                        if (section == Section.FOOD) R.string.empty_rooms_title else R.string.empty_floors_title
                    ),
                    subtitle = stringResource(
                        if (section == Section.FOOD) R.string.empty_rooms_subtitle else R.string.empty_floors_subtitle
                    ),
                )
            }
        }

        // Сетка: карточки локаций + плитка добавления последней ячейкой.
        // Когда на уровне уже есть продукты, плитка уступает место
        // компактной кнопке в шапке «Продукты».
        if (state.children.isNotEmpty() || addInGrid) {
            item(key = "grid") {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gap = Blok.Space.s
                    // Высота ячейки — от ширины, но не меньше масштабируемого
                    // минимума: при системном шрифте 1.3× текст не режется.
                    val cellWidth = (maxWidth - gap) / 2
                    val cellHeight = maxOf(cellWidth / 0.92f, 150.dp * fontScale)
                    val total = state.children.size + if (addInGrid) 1 else 0
                    Column(
                        verticalArrangement = Arrangement.spacedBy(gap),
                        modifier = Modifier.animateContentSize(),
                    ) {
                        var rowStart = 0
                        while (rowStart < total) {
                            val rowEnd = minOf(rowStart + 2, total)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(gap),
                            ) {
                                for (cell in rowStart until rowEnd) {
                                    if (cell < state.children.size) {
                                        val loc = state.children[cell]
                                        LocationCard(
                                            icon = loc.icon,
                                            name = loc.name,
                                            itemCount = loc.itemCount,
                                            lowCount = loc.lowCount,
                                            onClick = { onOpen(loc.id) },
                                            onLongClick = { onEditLocation(loc) },
                                            modifier = Modifier.weight(1f),
                                            label = stringResource(
                                                LocationsViewModel.typeLabelRes(section, state.depth)
                                            ),
                                            height = cellHeight,
                                        )
                                    } else {
                                        AddTile(
                                            label = addLabel,
                                            onClick = onAddLocation,
                                            modifier = Modifier.weight(1f),
                                            height = cellHeight,
                                        )
                                    }
                                }
                                if (rowEnd - rowStart == 1) Spacer(Modifier.weight(1f))
                            }
                            rowStart = rowEnd
                        }
                    }
                }
            }
        }

        if (state.depth > 0 && (state.itemsHere.isNotEmpty() || state.children.isEmpty())) {
            item(key = "items_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = Blok.Space.xs),
                ) {
                    Text(
                        stringResource(R.string.items_header),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (!addInGrid) {
                        CompactAddButton(label = addLabel, onClick = onAddLocation)
                    }
                }
            }
        }
        items(state.itemsHere, key = { it.id }) { item ->
            ItemRow(
                name = item.name,
                qty = item.qty,
                unit = item.unit,
                category = item.category,
                expiry = item.expiry,
                isLow = item.isLow,
                locationPath = null,
                onBuy = { onBuy(item) },
                onEdit = { onEdit(item) },
                onDelete = { onDelete(item) },
            )
        }
        if (state.depth > 0 && state.children.isEmpty() && state.itemsHere.isEmpty()) {
            item(key = "empty_items") {
                EmptyState(
                    emoji = "📦",
                    title = stringResource(R.string.empty_items_title),
                    subtitle = stringResource(R.string.empty_items_subtitle),
                )
            }
        }
    }
}
