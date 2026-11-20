package com.pisheblok.app.ui.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pisheblok.app.data.local.CatalogEntity
import com.pisheblok.app.data.local.ItemEntity
import com.pisheblok.app.data.local.LocationEntity
import com.pisheblok.app.data.model.ItemCategory
import com.pisheblok.app.data.model.QuantityUnit
import com.pisheblok.app.data.model.Section
import com.pisheblok.app.data.model.ShoppingPriority
import com.pisheblok.app.data.model.catalogNameKey
import com.pisheblok.app.data.repo.Repository
import com.pisheblok.app.ui.components.PlaceOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Запись «базы» в том виде, в каком её видно на экране. */
data class CatalogUi(
    val id: String,
    val name: String,
    val section: Section,
    val unit: QuantityUnit,
    val category: ItemCategory,
    val minQty: Double,
    val barcode: String?,
    val lastLocationId: String?,
    val lastLocationPath: String,
    val lastQty: Double,
    val useCount: Int,
    val lastUsedAt: Long,
    val stockQty: Double,
    val stockPlaces: Int,
    val stockPath: String,
    val stockItemId: String? = null,
    val lastBoughtAt: Long? = null,
    val buyIntervalDays: Double = 0.0,
    val shelfLifeDays: Int? = null,
    val lastPrice: Double? = null,
    val lastStore: String? = null,
) {
    val inStock: Boolean get() = stockQty > 0.0

    /** Через сколько дней по привычке снова пора докупить. */
    val dueDays: Int? get() = lastBoughtAt?.let { bought ->
        val days = (System.currentTimeMillis() - bought) / 86_400_000.0
        if (buyIntervalDays >= 1.0 && days >= buyIntervalDays * 0.8) {
            buyIntervalDays.toInt().coerceAtLeast(1)
        } else null
    }

    /** Брали часто, но давно — продукт выпал из внимания. */
    val forgotten: Boolean get() = useCount >= 3 &&
        System.currentTimeMillis() - lastUsedAt > 60L * 24 * 60 * 60 * 1000
}

enum class CatalogFilter { ALL, FOOD, CHEM, OUT, FORGOTTEN }

data class CatalogState(
    val items: List<CatalogUi> = emptyList(),
    val places: List<PlaceOption> = emptyList(),
    val query: String = "",
    val filter: CatalogFilter = CatalogFilter.ALL,
    val total: Int = 0,
    val inStock: Int = 0,
)

/**
 * «База» — каталог всего, что когда-либо было в доме.
 *
 * Показывает не остатки, а память: сколько сейчас есть на самом деле
 * (по живым позициям), где лежало в последний раз и сколько раз брали.
 * Отсюда продукт кладут обратно на место или отправляют в список покупок.
 */
class CatalogViewModel(
    private val repo: Repository,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(CatalogFilter.ALL)

    private data class Source(
        val catalog: List<CatalogEntity>,
        val items: List<ItemEntity>,
        val locs: List<LocationEntity>,
    )

    private val source = combine(
        repo.observeCatalog(),
        repo.observeAllItems(),
        repo.observeAllLocations(),
    ) { c, i, l -> Source(c, i, l) }

    val state: StateFlow<CatalogState> = combine(source, query, filter) { src, q, f ->
        buildState(src, q, f)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CatalogState())

    fun setQuery(q: String) {
        query.value = q
    }

    fun setFilter(f: CatalogFilter) {
        filter.value = f
    }

    // ---------- actions ----------

    /** Кладёт продукт в место; если там уже лежит тот же продукт — плюсует. */
    fun addToPlace(catalogId: String, locationId: String, qty: Double) {
        viewModelScope.launch {
            repo.addOrSumInPlace(catalogId, locationId, qty)
        }
    }

    fun addToShopping(
        row: CatalogUi,
        qty: Double,
        qtyNote: String?,
        urgent: Boolean,
        price: Double? = null,
        store: String? = null,
    ) {
        viewModelScope.launch {
            repo.addShopping(
                row.name, qty, qtyNote, row.unit,
                if (urgent) ShoppingPriority.URGENT else ShoppingPriority.LATER,
                null, row.section, price, store,
            )
        }
    }

    fun update(
        row: CatalogUi,
        name: String,
        unit: QuantityUnit,
        category: ItemCategory,
        minQty: Double,
        lastQty: Double,
        barcode: String?,
        shelfLifeDays: Int? = null,
    ) {
        viewModelScope.launch {
            val e = repo.getCatalog(row.id) ?: return@launch
            repo.updateCatalog(e, name, unit, category, minQty, lastQty, barcode, shelfLifeDays)
        }
    }

    /** Переложить количество в другое место без дублирования строки. */
    fun moveStock(row: CatalogUi, locationId: String, qty: Double) {
        val from = row.stockItemId ?: return
        viewModelScope.launch {
            repo.moveStock(from, locationId, qty)
        }
    }

    /** CSV для «Экспорт базы» — готовится в фоне, уходит через share-intent. */
    suspend fun exportCsv(): String = repo.exportCatalogCsv()

    fun delete(row: CatalogUi) {
        viewModelScope.launch {
            val e = repo.getCatalog(row.id) ?: return@launch
            repo.deleteCatalog(e)
        }
    }

    fun restore(row: CatalogUi) {
        viewModelScope.launch {
            val e = repo.getCatalog(row.id) ?: return@launch
            repo.restoreCatalog(e)
        }
    }

    // ---------- building ----------

    private fun buildState(src: Source, q: String, f: CatalogFilter): CatalogState {
        val byId = src.locs.associateBy { it.id }
        val needle = q.trim().lowercase()

        val liveByKey = src.items
            .filter { !it.isDeleted }
            .groupBy { it.section to catalogNameKey(it.name) }

        val places = src.locs
            .filter { it.parentId != null }
            .mapNotNull { loc ->
                val section = runCatching { Section.valueOf(loc.section) }.getOrNull() ?: return@mapNotNull null
                PlaceOption(id = loc.id, path = pathOf(byId, loc.id), section = section)
            }
            .sortedBy { it.path }

        val rows = src.catalog.map { c ->
            val section = runCatching { Section.valueOf(c.section) }.getOrNull() ?: Section.FOOD
            val live = liveByKey[c.section to c.nameKey].orEmpty()
            val newest = live.maxByOrNull { it.updatedAt }
            val lastPlace = c.lastLocationId?.let { byId[it] }
                ?.takeIf { !it.isDeleted }
                ?.let { pathOf(byId, it.id) }
            CatalogUi(
                id = c.id,
                name = c.name,
                section = section,
                unit = QuantityUnit.fromId(c.unit),
                category = ItemCategory.fromId(c.category),
                minQty = c.minQty,
                barcode = c.barcode,
                lastLocationId = c.lastLocationId,
                lastLocationPath = lastPlace?.takeIf { it.isNotBlank() } ?: c.lastLocationPath,
                lastQty = c.lastQty,
                useCount = c.useCount,
                lastUsedAt = maxOf(c.updatedAt, c.lastBoughtAt ?: 0L),
                stockQty = live.sumOf { it.qty },
                stockPlaces = live.map { it.locationId }.distinct().size,
                stockPath = newest?.let { pathOf(byId, it.locationId) }.orEmpty(),
                stockItemId = newest?.id,
                lastBoughtAt = c.lastBoughtAt,
                buyIntervalDays = c.buyIntervalDays,
                shelfLifeDays = c.shelfLifeDays,
                lastPrice = c.lastPrice,
                lastStore = c.lastStore,
            )
        }

        val filtered = rows
            .filter { row ->
                val bySection = when (f) {
                    CatalogFilter.ALL -> true
                    CatalogFilter.FOOD -> row.section == Section.FOOD
                    CatalogFilter.CHEM -> row.section == Section.CHEM
                    CatalogFilter.OUT -> !row.inStock
                    CatalogFilter.FORGOTTEN -> row.forgotten
                }
                bySection && (needle.isEmpty() || row.name.lowercase().contains(needle))
            }
            .sortedWith(
                compareByDescending<CatalogUi> { it.inStock }
                    .thenByDescending { it.useCount }
                    .thenBy { it.name.lowercase() }
            )

        return CatalogState(
            items = filtered,
            places = places,
            query = q,
            filter = f,
            total = rows.size,
            inStock = rows.count { it.inStock },
        )
    }

    private fun pathOf(byId: Map<String, LocationEntity>, locationId: String?): String {
        val parts = mutableListOf<String>()
        var cur = locationId?.let { byId[it] }
        var guard = 0
        while (cur != null && guard++ < 32) {
            parts += cur.name
            cur = cur.parentId?.let { byId[it] }
        }
        return parts.asReversed().joinToString(" › ")
    }
}
