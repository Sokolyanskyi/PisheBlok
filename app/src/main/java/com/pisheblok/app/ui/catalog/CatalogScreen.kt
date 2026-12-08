package com.pisheblok.app.ui.catalog

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pisheblok.app.R
import com.pisheblok.app.data.model.ItemCategory
import com.pisheblok.app.data.model.QuantityUnit
import com.pisheblok.app.data.model.Section
import com.pisheblok.app.data.model.formatQty
import com.pisheblok.app.ui.components.DropdownField
import com.pisheblok.app.ui.components.EmptyState
import com.pisheblok.app.ui.components.LocalAppContainer
import com.pisheblok.app.ui.components.PlaceOption
import com.pisheblok.app.ui.components.PlacePickerDialog
import com.pisheblok.app.ui.components.QtyDialog
import com.pisheblok.app.ui.components.SmallChip
import com.pisheblok.app.ui.components.label
import com.pisheblok.app.ui.components.parseQty
import com.pisheblok.app.ui.theme.Blok
import com.pisheblok.app.ui.theme.blokCardShadow
import com.pisheblok.app.ui.theme.blokTabular
import kotlinx.coroutines.launch

/**
 * «База» — всё, что когда-либо лежало в доме.
 *
 * Здесь не остатки, а память: продукт закончился, место удалили — запись
 * осталась. Из базы его кладут обратно на место (в то же, где он лежал)
 * или отправляют в список покупок.
 */
@Composable
fun CatalogScreen() {
    val container = LocalAppContainer.current
    val vm: CatalogViewModel = viewModel(key = "catalog") {
        CatalogViewModel(container.repository)
    }
    val state by vm.state.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var searching by remember { mutableStateOf(false) }
    val sheetRow = remember { mutableStateOf<CatalogUi?>(null) }
    val buyRow = remember { mutableStateOf<CatalogUi?>(null) }
    val editRow = remember { mutableStateOf<CatalogUi?>(null) }
    val movingRow = remember { mutableStateOf<CatalogUi?>(null) }
    val buyUrgent = remember { mutableStateOf(true) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val restoreLabel = stringResource(R.string.catalog_restore)

    // После удаления строка уходит из списка, но не из базы: «Вернуть»
    // в снекбаре снимает tombstone — промах не стирает память навсегда.
    val onDelete: (CatalogUi) -> Unit = remember(vm, snackbar, scope, context, restoreLabel) {
        { row: CatalogUi ->
            vm.delete(row)
            scope.launch {
                val result = snackbar.showSnackbar(
                    message = context.getString(R.string.catalog_deleted_snack, row.name),
                    actionLabel = restoreLabel,
                )
                if (result == SnackbarResult.ActionPerformed) vm.restore(row)
            }
        }
    }

    val addedMsg = stringResource(R.string.added_to_list)
    val addToList: (CatalogUi, Double, String?, Boolean, Double?, String?) -> Unit = remember(vm) {
        { row: CatalogUi, qty: Double, note: String?, urgent: Boolean, price: Double?, store: String? ->
            vm.addToShopping(row, qty, note, urgent, price, store)
        }
    }

    // Экспорт уходит текстом через системный «Поделиться» — без файлового
    // провайдера и разрешений на хранилище.
    val onExport: () -> Unit = remember(vm, context, scope, snackbar) {
        {
            scope.launch {
                val csv = vm.exportCsv()
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.catalog_export_subject))
                    putExtra(Intent.EXTRA_TEXT, csv)
                }
                runCatching {
                    context.startActivity(
                        Intent.createChooser(intent, context.getString(R.string.catalog_export))
                    )
                }.onFailure {
                    snackbar.showSnackbar(context.getString(R.string.catalog_export_fail))
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
        // ---------- header ----------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = Blok.Space.l),
        ) {
            if (searching) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = { vm.setQuery(it) },
                    placeholder = { Text(stringResource(R.string.catalog_search_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("catalog_search_field"),
                )
            } else {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.catalog_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        stringResource(R.string.catalog_counter, state.inStock, state.total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = {
                searching = !searching
                if (!searching) vm.setQuery("")
            }) {
                Icon(
                    if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.cd_search),
                )
            }
            IconButton(onClick = onExport) {
                Icon(
                    Icons.Rounded.FileDownload,
                    contentDescription = stringResource(R.string.catalog_export),
                )
            }
        }

        // ---------- фильтры ----------
        Row(
            horizontalArrangement = Arrangement.spacedBy(Blok.Space.s),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Blok.Space.l, vertical = Blok.Space.s),
        ) {
            CatalogFilter.entries.forEach { f ->
                FilterChip(
                    selected = state.filter == f,
                    onClick = { vm.setFilter(f) },
                    label = { Text(stringResource(f.labelRes())) },
                )
            }
        }

        // ---------- список ----------
        if (state.items.isEmpty()) {
            EmptyState(
                emoji = "📚",
                title = stringResource(
                    if (state.total == 0) R.string.catalog_empty_title else R.string.search_empty
                ),
                subtitle = stringResource(
                    if (state.total == 0) R.string.catalog_empty_subtitle else R.string.catalog_search_nothing
                ),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = Blok.Space.l,
                    end = Blok.Space.l,
                    top = Blok.Space.xs,
                    bottom = Blok.Space.navClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(Blok.Space.m10),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.items, key = { it.id }) { row ->
                    CatalogRowCard(row = row, onClick = { sheetRow.value = row })
                }
            }
        }
    }

    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))

    // ---------- карточка продукта ----------
    sheetRow.value?.let { row ->
        CatalogSheet(
            row = row,
            places = state.places,
            onDismiss = { sheetRow.value = null },
            onAddToPlace = { place, qty ->
                vm.addToPlace(row.id, place.id, qty)
                sheetRow.value = null
            },
            onBuy = {
                sheetRow.value = null
                buyUrgent.value = true
                buyRow.value = row
            },
            onMove = {
                sheetRow.value = null
                movingRow.value = row
            },
            onEdit = {
                sheetRow.value = null
                editRow.value = row
            },
            onDelete = {
                sheetRow.value = null
                onDelete(row)
            },
        )
    }

    buyRow.value?.let { row ->
        QtyDialog(
            title = stringResource(R.string.buy_qty_question),
            subtitle = listOfNotNull(
                row.name,
                row.lastPrice?.let { stringResource(R.string.catalog_last_price, formatQty(it)) },
            ).joinToString(" · "),
            unit = row.unit,
            confirmText = stringResource(R.string.add_to_list),
            onConfirm = { input ->
                scope.launch { snackbar.showSnackbar(addedMsg) }
                addToList(row, input.qty, input.note, buyUrgent.value, input.price, input.store)
                buyRow.value = null
            },
            onDismiss = { buyRow.value = null },
            urgent = buyUrgent.value,
            onUrgentChange = { buyUrgent.value = it },
            showPrice = true,
            initialPrice = row.lastPrice,
            initialStore = row.lastStore,
            priceHint = row.lastStore?.let { stringResource(R.string.catalog_last_store, it) },
        )
    }

    editRow.value?.let { row ->
        CatalogEditDialog(
            row = row,
            onDismiss = { editRow.value = null },
            onSave = { name, unit, category, minQty, lastQty, barcode, shelfDays ->
                vm.update(row, name, unit, category, minQty, lastQty, barcode, shelfDays)
                editRow.value = null
            },
        )
    }

    movingRow.value?.let { row ->
        PlacePickerDialog(
            title = stringResource(R.string.catalog_move_title, row.name),
            subtitle = stringResource(R.string.catalog_move_hint),
            places = state.places,
            initialSection = row.section,
            onDismiss = { movingRow.value = null },
            onPick = { place ->
                // Обычное количество продукта; репозиторий ограничи его
                // фактически оставшимся на исходном месте.
                vm.moveStock(row, place.id, row.lastQty)
                movingRow.value = null
            },
        )
    }
    }
}

@Composable
private fun CatalogFilter.labelRes(): Int = when (this) {
    CatalogFilter.ALL -> R.string.catalog_filter_all
    CatalogFilter.FOOD -> R.string.tab_food
    CatalogFilter.CHEM -> R.string.tab_chem
    CatalogFilter.OUT -> R.string.catalog_filter_out
    CatalogFilter.FORGOTTEN -> R.string.catalog_filter_forgotten
}

@Composable
private fun CatalogRowCard(row: CatalogUi, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .blokCardShadow(Blok.cardSmall)
            .clickable(onClick = onClick),
        shape = Blok.cardSmall,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    row.category.label(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val badge = row.dueDays?.let { stringResource(R.string.catalog_due_badge, it) }
                    ?: if (row.forgotten) stringResource(R.string.catalog_forgotten_badge) else null
                if (badge != null) {
                    Spacer(Modifier.height(2.dp))
                    SmallChip(
                        text = badge,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                val place = when {
                    row.stockPath.isNotBlank() -> row.stockPath
                    row.lastLocationPath.isNotBlank() -> row.lastLocationPath
                    else -> stringResource(R.string.catalog_place_unknown)
                }
                Text(
                    place,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            if (row.inStock) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${formatQty(row.stockQty)} ${row.unit.label()}",
                        style = blokTabular(MaterialTheme.typography.titleMedium),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (row.stockPlaces > 1) {
                        Text(
                            stringResource(R.string.catalog_places_more, row.stockPlaces - 1),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                SmallChip(
                    text = stringResource(R.string.catalog_out_badge),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogSheet(
    row: CatalogUi,
    places: List<PlaceOption>,
    onDismiss: () -> Unit,
    onAddToPlace: (PlaceOption, Double) -> Unit,
    onMove: () -> Unit,
    onBuy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val defaultPlace = remember(row.id, places) {
        places.firstOrNull { it.id == row.lastLocationId }
            ?: places.firstOrNull { it.section == row.section }
    }
    var place by remember(row.id, places) { mutableStateOf(defaultPlace) }
    var qtyText by remember(row.id) { mutableStateOf(formatQty(row.lastQty)) }
    val qty = parseQty(qtyText)
    var placeMenu by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Blok.Space.xl),
            verticalArrangement = Arrangement.spacedBy(Blok.Space.m),
        ) {
            Text(row.name, style = MaterialTheme.typography.headlineSmall)
            Text(
                listOf(
                    row.category.label(),
                    stringResource(if (row.section == Section.FOOD) R.string.tab_food else R.string.tab_chem),
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Состояние: сколько реально есть и где.
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val stock = if (row.inStock) {
                    stringResource(
                        R.string.catalog_stock_fmt,
                        "${formatQty(row.stockQty)} ${row.unit.label()}",
                        row.stockPath,
                    )
                } else {
                    stringResource(R.string.catalog_out_hint)
                }
                Text(stock, style = MaterialTheme.typography.bodyLarge)
                Text(
                    row.lastLocationPath.takeIf { it.isNotBlank() }?.let {
                        stringResource(R.string.catalog_last_place, it)
                    } ?: stringResource(R.string.catalog_place_unknown),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.catalog_used_count, row.useCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                row.dueDays?.let { days ->
                    Text(
                        stringResource(R.string.catalog_due_hint, days),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                row.lastPrice?.let { price ->
                    Text(
                        listOfNotNull(
                            stringResource(R.string.catalog_last_price, formatQty(price)),
                            row.lastStore,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Куда кладём и сколько.
            Row(
                horizontalArrangement = Arrangement.spacedBy(Blok.Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = { placeMenu = true },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            place?.path ?: stringResource(R.string.catalog_pick_place),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    DropdownMenu(expanded = placeMenu, onDismissRequest = { placeMenu = false }) {
                        places.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.path) },
                                onClick = {
                                    place = p
                                    placeMenu = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text(stringResource(R.string.quantity)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    ),
                    modifier = Modifier
                        .width(120.dp)
                        .testTag("catalog_qty_field"),
                    shape = MaterialTheme.shapes.small,
                )
            }

            Button(
                enabled = place != null && qty != null && qty > 0.0,
                onClick = { place?.let { onAddToPlace(it, qty!!) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(stringResource(R.string.catalog_add_here))
            }

            // Действия не сжимаются на узких экранах и при крупном шрифте:
            // ряд скроллится по горизонтали.
            Row(
                horizontalArrangement = Arrangement.spacedBy(Blok.Space.s),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                if (row.inStock) {
                    TextButton(onClick = onMove) {
                        Text(stringResource(R.string.catalog_move))
                    }
                }
                TextButton(onClick = onBuy) {
                    Text(stringResource(R.string.catalog_buy))
                }
                TextButton(onClick = onEdit) {
                    Text(stringResource(R.string.edit))
                }
                TextButton(onClick = onDelete) {
                    Text(
                        stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Text(
                stringResource(R.string.catalog_delete_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Blok.Space.l))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogEditDialog(
    row: CatalogUi,
    onDismiss: () -> Unit,
    onSave: (String, QuantityUnit, ItemCategory, Double, Double, String?, Int?) -> Unit,
) {
    var name by remember(row.id) { mutableStateOf(row.name) }
    var unit by remember(row.id) { mutableStateOf(row.unit) }
    var category by remember(row.id) { mutableStateOf(row.category) }
    var minQtyText by remember(row.id) { mutableStateOf(formatQty(row.minQty)) }
    var lastQtyText by remember(row.id) { mutableStateOf(formatQty(row.lastQty)) }
    var barcode by remember(row.id) { mutableStateOf(row.barcode ?: "") }
    var shelfText by remember(row.id) {
        mutableStateOf(row.shelfLifeDays?.toString().orEmpty())
    }

    val valid = name.isNotBlank() && parseQty(lastQtyText) != null

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.catalog_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Blok.Space.m)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.item_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                )
                DropdownField(
                    label = stringResource(R.string.unit_label),
                    options = QuantityUnit.entries.toList(),
                    selected = unit,
                    optionLabel = { it.label() },
                    onSelect = { unit = it },
                )
                DropdownField(
                    label = stringResource(R.string.category_label),
                    options = ItemCategory.forSection(row.section),
                    selected = category,
                    optionLabel = { it.label() },
                    onSelect = { category = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Blok.Space.s)) {
                    OutlinedTextField(
                        value = lastQtyText,
                        onValueChange = { lastQtyText = it },
                        label = { Text(stringResource(R.string.catalog_default_qty)) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        ),
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.small,
                    )
                    OutlinedTextField(
                        value = minQtyText,
                        onValueChange = { minQtyText = it },
                        label = { Text(stringResource(R.string.item_min_qty)) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        ),
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.small,
                    )
                }
                OutlinedTextField(
                    value = barcode,
                    onValueChange = { barcode = it },
                    label = { Text(stringResource(R.string.catalog_barcode)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                )
                OutlinedTextField(
                    value = shelfText,
                    onValueChange = { shelfText = it },
                    label = { Text(stringResource(R.string.catalog_shelf_life)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Number
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onSave(
                        name,
                        unit,
                        category,
                        parseQty(minQtyText) ?: 0.0,
                        parseQty(lastQtyText) ?: 1.0,
                        barcode.trim().ifBlank { null },
                        shelfText.trim().toIntOrNull()?.takeIf { it > 0 },
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

