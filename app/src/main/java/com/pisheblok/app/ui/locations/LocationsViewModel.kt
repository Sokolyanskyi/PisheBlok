package com.pisheblok.app.ui.locations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pisheblok.app.R
import com.pisheblok.app.data.local.ItemEntity
import com.pisheblok.app.data.local.LocationEntity
import com.pisheblok.app.data.local.ShoppingEntity
import com.pisheblok.app.data.model.ExpiryState
import com.pisheblok.app.data.model.ItemCategory
import com.pisheblok.app.data.model.LocationType
import com.pisheblok.app.data.model.QuantityUnit
import com.pisheblok.app.data.model.Section
import com.pisheblok.app.data.model.ShoppingPriority
import com.pisheblok.app.data.repo.Repository
import com.pisheblok.app.ui.components.ExpiryTicker
import com.pisheblok.app.ui.components.SummaryFilter
import com.pisheblok.app.ui.components.expiryStateOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class LocationUi(
    val id: String,
    val name: String,
    val icon: String,
    val iconStyle: Int = 0,
    val type: LocationType,
    val itemCount: Int,
    val lowCount: Int,
)

data class ItemUi(
    val id: String,
    val locationId: String,
    val locationPath: String,
    val name: String,
    val qty: Double,
    val unit: QuantityUnit,
    val category: ItemCategory,
    val expiry: Long?,
    val minQty: Double,
    val barcode: String? = null,
    val deleted: Boolean = false,
    val section: Section? = null,
) {
    val isLow: Boolean get() = qty <= minQty && !deleted
}

/** Quick-add hint derived from the catalog («база»), not only from live stock. */
data class ItemSuggestion(
    val id: String,
    val name: String,
    val unit: QuantityUnit,
    val category: ItemCategory,
    val minQty: Double,
    val lastQty: Double = 1.0,
    val shelfLifeDays: Int? = null,
    val barcode: String? = null,
)

data class BrowserState(
    val pathNames: List<String> = emptyList(),
    val currentId: String? = null,
    val currentIcon: String? = null,
    val currentName: String? = null,
    val depth: Int = 0,
    val children: List<LocationUi> = emptyList(),
    val itemsHere: List<ItemUi> = emptyList(),
)

/**
 * Поиск живёт ОТДЕЛЬНО от основного состояния: набор текста пересобирает
 * только результаты поиска, список локаций/айтемов не рекомпозирует.
 */
data class SearchState(
    val active: Boolean = false,
    val query: String = "",
    val results: List<ItemUi> = emptyList(),
)

/** Сводка по всей секции: что истекает, что заканчивается, сколько в списке покупок. */
data class SummaryState(
    val expired: List<ItemUi> = emptyList(),
    val low: List<ItemUi> = emptyList(),
    val toBuy: Int = 0,
)

class LocationsViewModel(
    private val repo: Repository,
    val section: Section,
) : ViewModel() {

    private val pathIds = MutableStateFlow<List<String>>(emptyList())
    private val searching = MutableStateFlow(false)
    private val query = MutableStateFlow("")
    private val summaryFilter = MutableStateFlow<SummaryFilter?>(null)

    /** Общий источник данных: локации + айтемы секции. */
    private data class Source(val locs: List<LocationEntity>, val items: List<ItemEntity>)

    private val source: Flow<Source> = combine(
        repo.observeLocations(section),
        repo.observeItemsIncludingDeleted(section),
    ) { locs, items -> Source(locs, items) }

    val state: StateFlow<BrowserState> = combine(source, pathIds) { src, path ->
        buildState(src.locs, src.items, path)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserState())

    val search: StateFlow<SearchState> = combine(source, searching, query) { src, s, q ->
        buildSearch(src.locs, src.items, s, q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState())

    /** Подсказки при вводе — из «базы»: продукт всплывает, даже если его нет в наличии. */
    val suggestions: StateFlow<List<ItemSuggestion>> = repo.observeSuggestions(section)
        .map { list ->
            list.map {
                ItemSuggestion(
                    id = it.id,
                    name = it.name,
                    unit = QuantityUnit.fromId(it.unit),
                    category = ItemCategory.fromId(it.category),
                    minQty = it.minQty,
                    lastQty = it.lastQty.takeIf { q -> q > 0.0 } ?: 1.0,
                    shelfLifeDays = it.shelfLifeDays,
                    barcode = it.barcode,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Верхняя сводка секции: истекает / мало / купить. Тикающий
     * ExpiryTicker «сегодня» пересобирает её в полночь, а не только при
     * изменениях в базе.
     */
    val summary: StateFlow<SummaryState> = combine(
        source,
        repo.observeShopping(),
        ExpiryTicker.today,
    ) { src, shopping, today ->
        buildSummary(src.locs, src.items, shopping, today)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SummaryState())

    val activeSummaryFilter: StateFlow<SummaryFilter?> = summaryFilter

    fun toggleSummaryFilter(filter: SummaryFilter) {
        summaryFilter.value = if (summaryFilter.value == filter) null else filter
    }

    fun clearSummaryFilter() {
        summaryFilter.value = null
    }

    // ---------- navigation ----------

    fun open(id: String) {
        summaryFilter.value = null
        pathIds.value = pathIds.value + id
    }

    fun back() {
        summaryFilter.value = null
        if (pathIds.value.isNotEmpty()) {
            pathIds.value = pathIds.value.dropLast(1)
        }
    }

    fun backTo(index: Int) {
        summaryFilter.value = null
        // index — индекс крошки в пути: останавливаемся НА этом уровне.
        pathIds.value = pathIds.value.take(index + 1)
    }

    fun setSearch(active: Boolean, q: String = "") {
        if (active) summaryFilter.value = null
        searching.value = active
        if (!active) query.value = "" else query.value = q
    }

    fun setQuery(q: String) {
        query.value = q
    }

    // ---------- locations ----------

    fun addLocation(name: String, icon: String, iconStyle: Int = 0) {
        val depth = pathIds.value.size
        viewModelScope.launch {
            repo.addLocation(name, icon, iconStyle, addType(section, depth), pathIds.value.lastOrNull(), section)
        }
    }

    fun updateLocation(id: String, name: String, icon: String, iconStyle: Int = 0) {
        viewModelScope.launch {
            val e = repo.getLocation(id) ?: return@launch
            repo.updateLocation(e, name, icon, iconStyle)
        }
    }

    fun deleteLocation(id: String) {
        viewModelScope.launch {
            val e = repo.getLocation(id) ?: return@launch
            repo.deleteLocationCascade(e)
            // trim path so we never stay inside a deleted node
            val idx = pathIds.value.indexOf(id)
            if (idx >= 0) pathIds.value = pathIds.value.take(idx)
        }
    }

    // ---------- items ----------

    fun addItem(
        locationId: String,
        name: String,
        qty: Double,
        unit: QuantityUnit,
        category: ItemCategory,
        expiry: Long?,
        minQty: Double,
        barcode: String?,
    ) {
        viewModelScope.launch {
            repo.addItem(locationId, section, name, qty, unit, category, expiry, minQty, barcode)
        }
    }

    fun updateItem(
        id: String,
        name: String,
        qty: Double,
        unit: QuantityUnit,
        category: ItemCategory,
        expiry: Long?,
        minQty: Double,
        barcode: String?,
    ) {
        viewModelScope.launch {
            val e = repo.getItem(id) ?: return@launch
            repo.updateItem(e, name, qty, unit, category, expiry, minQty, barcode)
        }
    }

    fun deleteItem(id: String) {
        viewModelScope.launch {
            val e = repo.getItem(id) ?: return@launch
            repo.deleteItem(e)
        }
    }

    /** Adds the item to the "Buy" list with the chosen quantity and priority. */
    fun addBuy(item: ItemUi, qty: Double, qtyNote: String?, urgent: Boolean) {
        viewModelScope.launch {
            repo.addShopping(
                item.name, qty, qtyNote, item.unit,
                if (urgent) ShoppingPriority.URGENT else ShoppingPriority.LATER,
                item.id,
                item.section ?: section,
            )
        }
    }

    // ---------- building ----------

    private fun buildState(
        locs: List<LocationEntity>,
        items: List<ItemEntity>,
        path: List<String>,
    ): BrowserState {
        val byId = locs.associateBy { it.id }
        val childrenMap = locs.groupBy { it.parentId }
        val itemsByLoc = items.groupBy { it.locationId }

        val validPath = path.filter { byId.containsKey(it) }
        val pathLocs = validPath.mapNotNull { byId[it] }
        val currentId = validPath.lastOrNull()
        val current = currentId?.let { byId[it] }

        fun subtreeIds(rootId: String): Set<String> {
            val acc = mutableSetOf(rootId)
            val stack = ArrayDeque(listOf(rootId))
            while (stack.isNotEmpty()) {
                val cur = stack.removeFirst()
                for (c in childrenMap[cur].orEmpty()) {
                    if (acc.add(c.id)) stack.addLast(c.id)
                }
            }
            return acc
        }

        val children = childrenMap[currentId].orEmpty()
            .sortedWith(compareBy({ it.sortOrder }, { it.name }))
            .map { c ->
                val ids = subtreeIds(c.id)
                val its = items.filter { !it.isDeleted && it.locationId in ids }
                LocationUi(
                    c.id, c.name, c.icon, c.iconStyle,
                    LocationType.valueOf(c.type), its.size, its.count { it.qty <= it.minQty },
                )
            }

        val itemsHere = currentId?.let { itemsByLoc[it].orEmpty() } ?: emptyList()
        val itemsHereUi = itemsHere.filter { !it.isDeleted }
            .map { it.toUi(byId) }
            .sortedWith(
                compareByDescending<ItemUi> { it.isLow }
                    .thenBy { it.expiry ?: Long.MAX_VALUE }
                    .thenBy { it.name }
            )

        return BrowserState(
            pathNames = pathLocs.map { it.name },
            currentId = currentId,
            currentIcon = current?.icon,
            currentName = current?.name,
            depth = validPath.size,
            children = children,
            itemsHere = itemsHereUi,
        )
    }

    private fun buildSearch(
        locs: List<LocationEntity>,
        items: List<ItemEntity>,
        searchingOn: Boolean,
        q: String,
    ): SearchState {
        val results = if (searchingOn && q.isNotBlank()) {
            val byId = locs.associateBy { it.id }
            items.filter { it.name.lowercase().contains(q.trim().lowercase()) }
                .map { it.toUi(byId) }
                .sortedWith(compareByDescending<ItemUi> { !it.deleted }.thenBy { it.name })
        } else emptyList()
        return SearchState(active = searchingOn, query = q, results = results)
    }

    private fun buildSummary(
        locs: List<LocationEntity>,
        items: List<ItemEntity>,
        shopping: List<ShoppingEntity>,
        today: LocalDate,
    ): SummaryState {
        val byId = locs.associateBy { it.id }
        val alive = items.filter { !it.isDeleted }.map { it.toUi(byId) }

        val expired = alive.filter {
            when (expiryStateOf(it.expiry, today)) {
                is ExpiryState.Expired, is ExpiryState.Soon -> true
                else -> false
            }
        }.sortedWith(compareBy<ItemUi> { it.expiry ?: Long.MAX_VALUE }.thenBy { it.name })

        val low = alive.filter { it.isLow }
            .sortedWith(
                compareBy<ItemUi> { it.expiry ?: Long.MAX_VALUE }.thenBy { it.name }
            )

        val toBuy = shopping.count { !it.done && !it.isDeleted }
        return SummaryState(expired = expired, low = low, toBuy = toBuy)
    }

    private fun ItemEntity.toUi(byId: Map<String, LocationEntity>): ItemUi {
        val parts = mutableListOf<String>()
        var cur = byId[locationId]
        while (cur != null) {
            parts.add(cur.name)
            cur = cur.parentId?.let { byId[it] }
        }
        return ItemUi(
            id = id,
            locationId = locationId,
            locationPath = parts.reversed().joinToString(" › "),
            name = name,
            qty = qty,
            unit = QuantityUnit.fromId(unit),
            category = ItemCategory.fromId(category),
            expiry = expiryDate,
            minQty = minQty,
            barcode = barcode,
            deleted = isDeleted,
            section = runCatching { Section.valueOf(this.section) }.getOrNull(),
        )
    }

    companion object {
        fun addLabelRes(section: Section, depth: Int): Int = when (section) {
            Section.FOOD -> when (depth) {
                0 -> R.string.add_room
                1 -> R.string.add_place
                else -> R.string.add_subplace
            }
            Section.CHEM -> when (depth) {
                0 -> R.string.add_floor
                1 -> R.string.add_room
                else -> R.string.add_place
            }
        }

        fun addType(section: Section, depth: Int): LocationType = when (section) {
            Section.FOOD -> if (depth == 0) LocationType.ROOM else LocationType.PLACE
            Section.CHEM -> when (depth) {
                0 -> LocationType.FLOOR
                1 -> LocationType.ROOM
                else -> LocationType.PLACE
            }
        }

        /** Подпись-лейбл на Tutorial-карточке: Комната / Этаж / Место / Секция. */
        fun typeLabelRes(section: Section, depth: Int): Int = when {
            section == Section.CHEM && depth == 0 -> R.string.label_floor
            (section == Section.FOOD && depth == 0) || (section == Section.CHEM && depth == 1) ->
                R.string.label_room
            // Внутри холодильника кнопка говорит «Добавить секцию» — и
            // карточка подписана так же, а не «Место».
            section == Section.FOOD && depth >= 2 -> R.string.label_section
            else -> R.string.label_place
        }
    }
}
