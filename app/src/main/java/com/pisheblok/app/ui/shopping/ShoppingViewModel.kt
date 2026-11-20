package com.pisheblok.app.ui.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pisheblok.app.data.local.CatalogEntity
import com.pisheblok.app.data.local.ItemEntity
import com.pisheblok.app.data.local.LocationEntity
import com.pisheblok.app.data.local.ShoppingEntity
import com.pisheblok.app.data.model.ItemCategory
import com.pisheblok.app.data.model.QuantityUnit
import com.pisheblok.app.data.model.Section
import com.pisheblok.app.data.model.ShoppingPriority
import com.pisheblok.app.data.model.catalogNameKey
import com.pisheblok.app.data.repo.PendingRestock
import com.pisheblok.app.data.repo.Repository
import com.pisheblok.app.data.repo.RestockResult
import com.pisheblok.app.ui.components.PlaceOption
import com.pisheblok.app.ui.locations.ItemUi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BuyUi(
    val id: String,
    val name: String,
    val qty: Double,
    val qtyNote: String?,  // количество текстом («пару пачек»), null = число
    val unit: QuantityUnit,
    val done: Boolean,
    val urgent: Boolean,
    val sourceItemId: String?,
    val linkedLocationPath: String?,
)

/** Продукт, который по привычке пора бы докупить, даже если он ещё не кончился. */
data class DueUi(
    val id: String,
    val name: String,
    val unit: QuantityUnit,
    val qty: Double,
    val section: Section,
    val intervalDays: Int,
    val overdueRatio: Double,
    val lastPrice: Double?,
    val lastStore: String?,
)

data class ShoppingState(
    val low: List<ItemUi> = emptyList(),
    val due: List<DueUi> = emptyList(),
    val urgent: List<BuyUi> = emptyList(),
    val later: List<BuyUi> = emptyList(),
    val hasDone: Boolean = false,
    val places: List<PlaceOption> = emptyList(),
)

/** Покупка известна, а места для неё нет — показываем выбор места. */
data class RestockPrompt(val entryId: String, val pending: PendingRestock)

class ShoppingViewModel(
    private val repo: Repository,
) : ViewModel() {

    private val _pendingPlace = MutableStateFlow<RestockPrompt?>(null)
    val pendingPlace: StateFlow<RestockPrompt?> = _pendingPlace

    /** Куда встала покупка — для сообщения внизу экрана. */
    private val _restocked = MutableSharedFlow<RestockResult.Done>(extraBufferCapacity = 4)
    val restocked: SharedFlow<RestockResult.Done> = _restocked

    val state: StateFlow<ShoppingState> = combine(
        repo.observeAllItems(),
        repo.observeAllLocations(),
        repo.observeShopping(),
        repo.observeCatalog(),
    ) { items, locs, shopping, catalog ->
        buildState(items, locs, shopping, catalog)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShoppingState())

    fun addManual(
        name: String,
        qty: Double,
        qtyNote: String?,
        unit: QuantityUnit,
        urgent: Boolean,
        price: Double? = null,
        store: String? = null,
    ) {
        viewModelScope.launch {
            repo.addShopping(
                name, qty, qtyNote, unit,
                if (urgent) ShoppingPriority.URGENT else ShoppingPriority.LATER,
                null, null, price, store,
            )
        }
    }

    /** Adds an inventory item to the buy list with the chosen quantity. */
    fun addFromItem(
        item: ItemUi,
        qty: Double,
        qtyNote: String?,
        urgent: Boolean,
        price: Double? = null,
        store: String? = null,
    ) {
        viewModelScope.launch {
            repo.addShopping(
                item.name, qty, qtyNote, item.unit,
                if (urgent) ShoppingPriority.URGENT else ShoppingPriority.LATER,
                item.id, item.section, price, store,
            )
        }
    }

    /** Одно касание «пора докупить» — в список покупок с ценой по умолчанию. */
    fun addDue(due: DueUi) {
        viewModelScope.launch {
            repo.addShopping(
                due.name, due.qty, null, due.unit, ShoppingPriority.LATER,
                null, due.section, due.lastPrice, due.lastStore,
            )
        }
    }

    fun setDone(entryId: String, done: Boolean) {
        viewModelScope.launch {
            val e = repo.localShoppingById(entryId) ?: return@launch
            repo.setShoppingDone(e, done)
        }
    }

    /**
     * Куплено → на склад. Отметка и возврат идут одной транзакцией в
     * одном корутин-контексте: иначе отметка и restock гоняются за одну
     * запись и могут воскресить уже удалённую строку списка.
     */
    fun markBought(entryId: String) {
        viewModelScope.launch {
            repo.localShoppingById(entryId)?.let { repo.setShoppingDone(it, true) }
            when (val r = repo.restockShopping(entryId)) {
                is RestockResult.Done -> _restocked.tryEmit(r)
                is RestockResult.NeedsPlace -> _pendingPlace.value = RestockPrompt(entryId, r.pending)
                RestockResult.Skipped -> {}
            }
        }
    }

    fun choosePlace(locationId: String) {
        val prompt = _pendingPlace.value ?: return
        _pendingPlace.value = null
        viewModelScope.launch {
            repo.restockInto(prompt.entryId, prompt.pending, locationId)
        }
    }

    fun dismissPendingPlace() {
        _pendingPlace.value = null
    }

    fun deleteEntry(entryId: String) {
        viewModelScope.launch {
            val e = repo.localShoppingById(entryId) ?: return@launch
            repo.deleteShopping(e)
        }
    }

    fun updateEntry(entryId: String, name: String, qty: Double, qtyNote: String?, unit: QuantityUnit, urgent: Boolean) {
        viewModelScope.launch {
            val e = repo.localShoppingById(entryId) ?: return@launch
            repo.updateShopping(e, name, qty, qtyNote, unit, if (urgent) ShoppingPriority.URGENT else ShoppingPriority.LATER)
        }
    }

    /**
     * Drag-and-drop записи: в другую секцию и/или на позицию перед
     * [beforeId] (null — в конец секции).
     */
    fun moveEntry(entryId: String, urgent: Boolean, beforeId: String?) {
        viewModelScope.launch {
            repo.moveShopping(entryId, if (urgent) ShoppingPriority.URGENT else ShoppingPriority.LATER, beforeId)
        }
    }

    fun clearDone() {
        viewModelScope.launch { repo.clearDoneShopping() }
    }

    private fun buildState(
        items: List<ItemEntity>,
        locs: List<LocationEntity>,
        shopping: List<ShoppingEntity>,
        catalog: List<CatalogEntity>,
    ): ShoppingState {
        val byId = locs.associateBy { it.id }

        fun pathOf(locationId: String): String {
            val parts = mutableListOf<String>()
            var cur = byId[locationId]
            while (cur != null) {
                parts.add(cur.name)
                cur = cur.parentId?.let { byId[it] }
            }
            return parts.reversed().joinToString(" › ")
        }

        val low = items.filter { it.qty <= it.minQty }
            .map {
                ItemUi(
                    id = it.id,
                    locationId = it.locationId,
                    locationPath = pathOf(it.locationId),
                    name = it.name,
                    qty = it.qty,
                    unit = QuantityUnit.fromId(it.unit),
                    category = ItemCategory.fromId(it.category),
                    expiry = it.expiryDate,
                    minQty = it.minQty,
                    section = runCatching { Section.valueOf(it.section) }.getOrNull(),
                )
            }
            .sortedWith(
                compareByDescending<ItemUi> { it.expiry != null && it.expiry < System.currentTimeMillis() }
                    .thenBy { it.expiry ?: Long.MAX_VALUE }
                    .thenBy { it.name }
            )

        // Все места с путём — для выбора «куда положить покупку».
        // Корень секции (комната/этаж) товаров не держит — его в списке нет.
        val places = locs
            .filter { it.parentId != null }
            .mapNotNull { loc ->
                val section = runCatching { Section.valueOf(loc.section) }.getOrNull() ?: return@mapNotNull null
                PlaceOption(id = loc.id, path = pathOf(loc.id), section = section)
            }
            .sortedBy { it.path }

        // Порядок: выполненные тонут в конец, дальше — ручной sortOrder
        // (перетаскивание), новые добавленные — сверху (min sortOrder).
        val all = shopping
            .sortedWith(
                compareBy<ShoppingEntity> { it.done }
                    .thenBy { it.sortOrder }
                    .thenByDescending { it.createdAt }
            )
            .map {
                BuyUi(
                    id = it.id,
                    name = it.name,
                    qty = it.qty,
                    qtyNote = it.qtyNote?.ifBlank { null },
                    unit = QuantityUnit.fromId(it.unit),
                    done = it.done,
                    urgent = it.priority != "LATER",
                    sourceItemId = it.sourceItemId,
                    linkedLocationPath = it.sourceItemId?.let { sid ->
                        items.firstOrNull { item -> item.id == sid }?.let { item -> pathOf(item.locationId) }
                    },
                )
            }

        // «Пора докупить»: интервал выведен из прошлых покупок базы.
        // Показываем, только если продукта нет в наличии и он уже не в списке.
        val now = System.currentTimeMillis()
        val inList = shopping
            .filter { !it.done && !it.isDeleted }
            .map { catalogNameKey(it.name) }
            .toSet()
        val due = catalog.mapNotNull { c ->
            val interval = c.buyIntervalDays
            val bought = c.lastBoughtAt ?: return@mapNotNull null
            if (interval < 1.0) return@mapNotNull null
            val ratio = (now - bought) / 86_400_000.0 / interval
            if (ratio < 0.8) return@mapNotNull null
            if (catalogNameKey(c.name) in inList) return@mapNotNull null
            val stock = items.filter {
                !it.isDeleted && it.section == c.section && catalogNameKey(it.name) == c.nameKey
            }.sumOf { it.qty }
            if (stock > 0.0) return@mapNotNull null
            DueUi(
                id = c.id,
                name = c.name,
                unit = QuantityUnit.fromId(c.unit),
                qty = c.lastQty.takeIf { it > 0.0 } ?: 1.0,
                section = runCatching { Section.valueOf(c.section) }.getOrDefault(Section.FOOD),
                intervalDays = interval.toInt().coerceAtLeast(1),
                overdueRatio = ratio,
                lastPrice = c.lastPrice,
                lastStore = c.lastStore,
            )
        }.sortedByDescending { it.overdueRatio }

        return ShoppingState(
            low = low,
            due = due,
            urgent = all.filter { it.urgent },
            later = all.filter { !it.urgent },
            hasDone = shopping.any { it.done },
            places = places,
        )
    }
}
