package com.pisheblok.app.data.repo

import com.pisheblok.app.data.local.CatalogDao
import com.pisheblok.app.data.local.CatalogEntity
import com.pisheblok.app.data.local.ItemDao
import com.pisheblok.app.data.local.ItemEntity
import com.pisheblok.app.data.local.LocationDao
import com.pisheblok.app.data.local.LocationEntity
import com.pisheblok.app.data.local.ShoppingDao
import com.pisheblok.app.data.local.ShoppingEntity
import com.pisheblok.app.data.model.ItemCategory
import com.pisheblok.app.data.model.QuantityUnit
import com.pisheblok.app.data.model.Section
import com.pisheblok.app.data.model.ShoppingPriority
import com.pisheblok.app.data.model.catalogId
import com.pisheblok.app.data.model.catalogNameKey
import com.pisheblok.app.ui.components.FRIDGE_ICON
import com.pisheblok.app.ui.components.OLD_ICON_MAP
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Что нужно, чтобы вернуть покупку на склад: место доспросим у пользователя. */
data class PendingRestock(
    val name: String,
    val qty: Double,
    val unit: String,
    val section: String,
    val catalogId: String?,
)

/** Итог «куплено → на склад». */
sealed interface RestockResult {
    data class Done(val name: String, val qty: Double, val locationPath: String) : RestockResult
    /** Позиция известна, а места нет (удалено или не было) — нужен выбор места. */
    data class NeedsPlace(val pending: PendingRestock) : RestockResult
    data object Skipped : RestockResult
}

/**
 * Room-backed facade. Every mutation stamps `updatedAt` + `dirty` and emits an event,
 * which [com.pisheblok.app.sync.SyncManager] debounces into a Firestore push.
 */
class Repository(
    private val locationDao: LocationDao,
    private val itemDao: ItemDao,
    private val shoppingDao: ShoppingDao,
    private val catalogDao: CatalogDao,
) {
    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 64)
    val changes: SharedFlow<Unit> = _changes

    private fun notifyDataChanged() {
        _changes.tryEmit(Unit)
    }

    // ---------- Observers ----------

    fun observeLocations(section: Section): Flow<List<LocationEntity>> =
        locationDao.observeBySection(section.name)

    fun observeAllLocations(): Flow<List<LocationEntity>> = locationDao.observeAll()

    fun observeItems(section: Section): Flow<List<ItemEntity>> =
        itemDao.observeBySection(section.name)

    /** Includes tombstoned (deleted) items — used by search so past items are findable. */
    fun observeItemsIncludingDeleted(section: Section): Flow<List<ItemEntity>> =
        itemDao.observeBySectionIncludingDeleted(section.name)

    fun observeSuggestions(section: Section): Flow<List<CatalogEntity>> =
        catalogDao.observeBySection(section.name)

    /** Вся база: и еда, и химия. */
    fun observeCatalog(): Flow<List<CatalogEntity>> = catalogDao.observeAll()

    fun observeCatalog(section: Section): Flow<List<CatalogEntity>> =
        catalogDao.observeBySection(section.name)

    fun observeAllItems(): Flow<List<ItemEntity>> = itemDao.observeAll()

    fun observeShopping(): Flow<List<ShoppingEntity>> = shoppingDao.observeAll()

    // ---------- Locations ----------

    /**
     * Перенос старых статичных эмодзи на библиотеку и назначение
     * холодильной иконки локациям с «холодильником» в имени.
     * Идемпотентно: уже перенесённые не трогаются.
     */
    suspend fun migrateOldEmojiIcons() {
        val all = allLocationsSnapshot()
        for (loc in all) {
            var newIcon = OLD_ICON_MAP[loc.icon] ?: loc.icon
            val name = loc.name.lowercase()
            val fridgeLike = listOf("холодильник", "холодильная", "холодильн", "холодил", "холод", "refrig", "fridge")
                .any { name.contains(it) }
            if (fridgeLike) newIcon = FRIDGE_ICON
            if (newIcon == loc.icon) continue
            updateLocation(loc, loc.name, newIcon, loc.iconStyle)
        }
    }

    suspend fun addLocation(
        name: String,
        icon: String,
        iconStyle: Int = 0,
        type: com.pisheblok.app.data.model.LocationType,
        parentId: String?,
        section: Section,
    ): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        locationDao.upsert(
            LocationEntity(
                id = id,
                name = name.trim(),
                type = type.name,
                parentId = parentId,
                icon = icon.ifBlank { "📦" },
                iconStyle = iconStyle.coerceIn(0, 3),
                section = section.name,
                sortOrder = (locationDao.maxSortOrder(parentId) ?: 0) + 1,
                updatedAt = now,
                dirty = true,
            )
        )
        notifyDataChanged()
        return id
    }

    suspend fun updateLocation(e: LocationEntity, name: String, icon: String, iconStyle: Int = e.iconStyle) {
        locationDao.upsert(
            e.copy(
                name = name.trim(),
                icon = icon.ifBlank { e.icon },
                iconStyle = iconStyle.coerceIn(0, 3),
                updatedAt = System.currentTimeMillis(),
                dirty = true,
            )
        )
        notifyDataChanged()
    }

    /** Tombstones the location, its whole subtree and items inside it. */
    suspend fun deleteLocationCascade(root: LocationEntity) {
        // Simple, robust approach: scan the whole table once (small data).
        val allLocs = allLocationsSnapshot()
        val doomed = mutableSetOf(root.id)
        var changed = true
        while (changed) {
            changed = false
            for (l in allLocs) {
                if (l.parentId != null && l.id !in doomed && l.parentId in doomed) {
                    doomed.add(l.id)
                    changed = true
                }
            }
        }
        val now = System.currentTimeMillis()
        allLocs.filter { it.id in doomed }.forEach {
            locationDao.upsert(it.copy(isDeleted = true, updatedAt = now, dirty = true))
        }
        allItemsSnapshot().filter { it.locationId in doomed }.forEach {
            itemDao.upsert(it.copy(isDeleted = true, updatedAt = now, dirty = true))
        }
        notifyDataChanged()
    }

    private suspend fun allLocationsSnapshot(): List<LocationEntity> =
        observeAllLocations().first()

    private suspend fun allItemsSnapshot(): List<ItemEntity> =
        observeAllItems().first()

    suspend fun getLocation(id: String): LocationEntity? = locationDao.byId(id)

    // ---------- Items ----------

    suspend fun addItem(
        locationId: String,
        section: Section,
        name: String,
        qty: Double,
        unit: QuantityUnit,
        category: ItemCategory,
        expiryDate: Long?,
        minQty: Double,
        barcode: String? = null,
    ): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val entity = ItemEntity(
            id = id,
            locationId = locationId,
            name = name.trim(),
            qty = qty,
            unit = unit.id,
            category = category.id,
            expiryDate = expiryDate,
            minQty = minQty,
            barcode = barcode,
            section = section.name,
            createdAt = now,
            updatedAt = now,
            dirty = true,
        )
        itemDao.upsert(entity)
        // Любое появление товара на месте — запись в базу (память продукта).
        rememberProduct(entity, incrementUse = true)
        notifyDataChanged()
        return id
    }

    suspend fun updateItem(
        e: ItemEntity,
        name: String,
        qty: Double,
        unit: QuantityUnit,
        category: ItemCategory,
        expiryDate: Long?,
        minQty: Double,
        barcode: String? = e.barcode,
    ) {
        val updated = e.copy(
            name = name.trim(),
            qty = qty,
            unit = unit.id,
            category = category.id,
            expiryDate = expiryDate,
            minQty = minQty,
            barcode = barcode,
            updatedAt = System.currentTimeMillis(),
            dirty = true,
        )
        itemDao.upsert(updated)
        // Правка позиции уточняет и запись в базе (единицы, категория, порог).
        rememberProduct(updated, incrementUse = false)
        notifyDataChanged()
    }

    suspend fun deleteItem(e: ItemEntity) {
        itemDao.upsert(e.copy(isDeleted = true, updatedAt = System.currentTimeMillis(), dirty = true))
        notifyDataChanged()
    }

    suspend fun changeItemQty(id: String, delta: Double) {
        val e = itemDao.byId(id) ?: return
        val newQty = (e.qty + delta).coerceAtLeast(0.0)
        if (newQty == e.qty) return
        itemDao.upsert(e.copy(qty = newQty, updatedAt = System.currentTimeMillis(), dirty = true))
        notifyDataChanged()
    }

    suspend fun getItem(id: String): ItemEntity? = itemDao.byId(id)

    // ---------- Shopping ----------

    suspend fun addShopping(
        name: String,
        qty: Double,
        qtyNote: String?,
        unit: QuantityUnit,
        priority: ShoppingPriority,
        sourceItemId: String?,
        section: Section? = null,
        price: Double? = null,
        store: String? = null,
    ) {
        val now = System.currentTimeMillis()
        val entry = ShoppingEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            qty = qty,
            qtyNote = qtyNote?.trim()?.ifBlank { null },
            unit = unit.id,
            done = false,
            priority = priority.name,
            // Новые записи — в верх списка (меньше = выше).
            sortOrder = (shoppingDao.minSortOrder() ?: 0L) - 1L,
            sourceItemId = sourceItemId,
            section = section?.name,
            price = price,
            store = store?.trim()?.ifBlank { null },
            createdAt = now,
            updatedAt = now,
            dirty = true,
        )
        shoppingDao.upsert(entry)
        // Product in the buy list is part of the base even if it was never
        // in storage — memory of the name, unit and last price.
        rememberShoppingProduct(entry)
        notifyDataChanged()
    }

    suspend fun updateShopping(
        e: ShoppingEntity,
        name: String,
        qty: Double,
        qtyNote: String?,
        unit: QuantityUnit,
        priority: ShoppingPriority,
        price: Double? = e.price,
        store: String? = e.store,
    ) {
        val updated = e.copy(
            name = name.trim(),
            qty = qty,
            qtyNote = qtyNote?.trim()?.ifBlank { null },
            unit = unit.id,
            priority = priority.name,
            price = price,
            store = store?.trim()?.ifBlank { null },
            updatedAt = System.currentTimeMillis(),
            dirty = true,
        )
        shoppingDao.upsert(updated)
        rememberShoppingProduct(updated)
        notifyDataChanged()
    }

    /**
     * Перенос записи drag&drop: в другую секцию и/или на позицию
     * перед [beforeId] (null — в конец секции). Секция-приёмник
     * перенумеровывается сплошными sortOrder в порядке отображения.
     */
    suspend fun moveShopping(id: String, priority: ShoppingPriority, beforeId: String?) {
        val e = shoppingDao.byId(id) ?: return
        val all = shoppingDao.observeAll().first()
        val now = System.currentTimeMillis()

        // Порядок отображения секции-приёмника: купленное тонет в конец,
        // внутри группы — по ручному sortOrder, новые вперёд.
        val section = all
            .filter { it.priority == priority.name }
            .sortedWith(compareBy<ShoppingEntity> { it.done }.thenBy { it.sortOrder }.thenByDescending { it.createdAt })
            .toMutableList()
        section.removeAll { it.id == id }

        val insertAt = beforeId?.let { b -> section.indexOfFirst { it.id == b } }?.takeIf { it >= 0 }
            ?: section.size
        section.add(insertAt, e.copy(priority = priority.name))

        // База ниже всех существующих значений: новые записи (min - 1)
        // остаются сверху после перенумерации.
        val base = (all.minOfOrNull { it.sortOrder } ?: 0L) - section.size - 1L
        section.forEachIndexed { index, row ->
            val moved = row.id == id
            shoppingDao.upsert(
                row.copy(
                    priority = if (moved) priority.name else row.priority,
                    sortOrder = base + index,
                    updatedAt = now,
                    dirty = true,
                )
            )
        }
        notifyDataChanged()
    }

    suspend fun setShoppingDone(e: ShoppingEntity, done: Boolean) {
        shoppingDao.upsert(e.copy(done = done, updatedAt = System.currentTimeMillis(), dirty = true))
        notifyDataChanged()
    }

    suspend fun deleteShopping(e: ShoppingEntity) {
        shoppingDao.upsert(e.copy(isDeleted = true, updatedAt = System.currentTimeMillis(), dirty = true))
        notifyDataChanged()
    }

    suspend fun clearDoneShopping() {
        shoppingDao.clearDone(System.currentTimeMillis())
        notifyDataChanged()
    }

    // ---------- Catalog / «База» ----------

    /**
     * Старые записи могли получить id с '/' из имени продукта — такой ид
     * нельзя использовать как путь документа Firestore. Переименовываем
     * их один раз при запуске, до начала синхронизации.
     */
    private suspend fun repairCatalogIds() {
        val all = catalogDao.allOnce()
        val occupied = all.map { it.id }.toHashSet()
        var changed = false
        for (c in all) {
            val safe = c.id.replace('/', '_')
            if (safe == c.id || safe in occupied) continue
            occupied.remove(c.id)
            occupied.add(safe)
            catalogDao.deleteById(c.id)
            catalogDao.upsert(
                c.copy(id = safe, updatedAt = System.currentTimeMillis(), dirty = true)
            )
            changed = true
        }
        if (changed) notifyDataChanged()
    }

    /**
     * Засев базы из уже существующих товаров — после миграции 5→6 и когда
     * данные приехали с другого устройства. Идемпотентно: уже известные id
     * не трогаются, поэтому ручные правки категорий и порогов не затираются.
     */
    suspend fun backfillCatalog() {
        repairCatalogIds()
        val known = catalogDao.allOnce().associateBy { it.id }.toMutableMap()
        val locs = locationDao.allOnce().associateBy { it.id }
        val now = System.currentTimeMillis()
        val fresh = mutableListOf<CatalogEntity>()
        for (item in itemDao.allOnce()) {
            if (item.isDeleted) continue
            val section = runCatching { Section.valueOf(item.section) }.getOrNull() ?: continue
            // Штрихкод сильнее имени: «Молоко» и переименованное «Молоко 3,2»
            // с одним EAN — один и тот же продукт в базе.
            val byCode = item.barcode?.takeIf { it.isNotBlank() }?.let { catalogDao.byBarcode(it) }
            val id = byCode?.id ?: catalogId(section, item.name)
            if (id in known) continue
            val row = CatalogEntity(
                id = id,
                name = byCode?.name ?: item.name.trim(),
                nameKey = byCode?.nameKey ?: catalogNameKey(item.name),
                section = item.section,
                unit = item.unit,
                category = item.category,
                minQty = item.minQty,
                barcode = item.barcode,
                lastLocationId = item.locationId,
                lastLocationPath = locationPath(locs, item.locationId),
                lastQty = item.qty.takeIf { it > 0.0 } ?: 1.0,
                useCount = 1,
                createdAt = item.createdAt,
                updatedAt = now,
                isDeleted = false,
                dirty = true,
            )
            fresh += row
            known[id] = row
        }
        // Список покупок тоже память: запланированный продукт попадает в базу,
        // даже если его никогда не было на складе.
        for (entry in shoppingDao.allOnce()) {
            val row = shoppingCatalogRow(entry, known) ?: continue
            fresh += row
            known[row.id] = row
        }
        if (fresh.isNotEmpty()) {
            catalogDao.upsertAll(fresh)
            notifyDataChanged()
        }
    }

    /**
     * Строка базы для записи из «Купить». Идемпотентна: если продукт уже
     * известен (в том числе под другим именем с тем же EAN), ничего не меняем —
     * ручные правки категории, порога и срока годности остаются нетронутыми.
     */
    private suspend fun shoppingCatalogRow(
        e: ShoppingEntity,
        known: Map<String, CatalogEntity>,
    ): CatalogEntity? {
        val trimmed = e.name.trim()
        if (trimmed.isBlank()) return null
        val key = catalogNameKey(trimmed)
        if (known.values.any { !it.isDeleted && it.nameKey == key }) return null

        val linked = e.sourceItemId?.let { itemDao.byId(it) }
        val byCode = linked?.barcode?.takeIf { it.isNotBlank() }?.let { catalogDao.byBarcode(it) }
        val section = e.section?.let { runCatching { Section.valueOf(it) }.getOrNull() }
            ?: linked?.section?.let { runCatching { Section.valueOf(it) }.getOrNull() }
            ?: Section.FOOD
        val id = byCode?.id ?: catalogId(section, trimmed)
        if (id in known) return null

        val now = System.currentTimeMillis()
        return CatalogEntity(
            id = id,
            name = byCode?.name ?: trimmed,
            nameKey = byCode?.nameKey ?: key,
            section = section.name,
            unit = e.unit,
            category = linked?.category ?: ItemCategory.OTHER.id,
            minQty = linked?.minQty ?: 0.0,
            barcode = linked?.barcode,
            // Продукт был только в планах — места хранения у него ещё нет.
            lastLocationId = null,
            lastLocationPath = "",
            lastQty = e.qty.takeIf { it > 0.0 } ?: 1.0,
            // Покупка ещё не состоялась: счётчик поднимет notePurchased.
            useCount = 0,
            lastPrice = e.price,
            lastStore = e.store?.trim()?.ifBlank { null },
            createdAt = e.createdAt,
            updatedAt = now,
            isDeleted = false,
            dirty = true,
        )
    }

    /** Регистрирует продукт из списка покупок в базе при добавлении/правке. */
    private suspend fun rememberShoppingProduct(e: ShoppingEntity) {
        val row = shoppingCatalogRow(e, catalogDao.allOnce().associateBy { it.id }) ?: return
        catalogDao.upsert(row)
    }

    /** Запоминает продукт: имя, единицы, категорию, порог и последнее место. */
    private suspend fun rememberProduct(item: ItemEntity, incrementUse: Boolean) {
        val section = runCatching { Section.valueOf(item.section) }.getOrNull() ?: return
        val nameId = catalogId(section, item.name)
        val prev = catalogDao.byId(nameId)
        // EAN склеивает переименованные продукты. Имя и ключ берём от записи
        // со штрихкодом, чтобы не задеть уникальный индекс (section, nameKey).
        val byCode = item.barcode?.takeIf { it.isNotBlank() }?.let { catalogDao.byBarcode(it) }
        val base = byCode ?: prev
        val id = base?.id ?: nameId
        val now = System.currentTimeMillis()
        val path = locationPath(locationDao.allOnce().associateBy { it.id }, item.locationId)
        catalogDao.upsert(
            CatalogEntity(
                id = id,
                name = base?.name ?: item.name.trim(),
                nameKey = base?.nameKey ?: catalogNameKey(item.name),
                section = base?.section ?: item.section,
                unit = item.unit,
                category = item.category,
                minQty = item.minQty,
                barcode = item.barcode ?: base?.barcode,
                lastLocationId = item.locationId,
                lastLocationPath = path.ifBlank { base?.lastLocationPath.orEmpty() },
                lastQty = item.qty.takeIf { it > 0.0 } ?: base?.lastQty ?: 1.0,
                useCount = (base?.useCount ?: 0) + if (incrementUse || base == null) 1 else 0,
                lastBoughtAt = base?.lastBoughtAt,
                buyIntervalDays = base?.buyIntervalDays ?: 0.0,
                shelfLifeDays = base?.shelfLifeDays,
                lastPrice = base?.lastPrice,
                lastStore = base?.lastStore,
                createdAt = base?.createdAt ?: now,
                updatedAt = now,
                isDeleted = false,
                dirty = true,
            )
        )
    }

    private fun locationPath(byId: Map<String, LocationEntity>, locationId: String?): String {
        val parts = mutableListOf<String>()
        var cur = locationId?.let { byId[it] }
        var guard = 0
        while (cur != null && guard++ < 32) {
            parts += cur.name
            cur = cur.parentId?.let { byId[it] }
        }
        return parts.asReversed().joinToString(" › ")
    }

    suspend fun getCatalog(id: String): CatalogEntity? = catalogDao.byId(id)

    /** Кладёт продукт из базы в место. Возвращает id новой позиции. */
    suspend fun addItemFromCatalog(id: String, locationId: String, qty: Double): String? {
        val c = catalogDao.byId(id) ?: return null
        val loc = locationDao.byId(locationId) ?: return null
        val section = runCatching { Section.valueOf(loc.section) }.getOrNull() ?: return null
        // Срок годности из базы: продукт, который кладут обратно, получает
        // тот же срок, что и в прошлый раз, без ручного ввода даты.
        val expiry = c.shelfLifeDays?.let { days ->
            LocalDate.now().plusDays(days.toLong())
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return addItem(
            locationId = locationId,
            section = section,
            name = c.name,
            qty = qty,
            unit = QuantityUnit.fromId(c.unit),
            category = ItemCategory.fromId(c.category),
            expiryDate = expiry,
            minQty = c.minQty,
            barcode = c.barcode,
        )
    }

    /**
     * Кладёт продукт из базы в место. Если там уже лежит тот же продукт —
     * плюсует количество, а не заводит вторую строку.
     */
    suspend fun addOrSumInPlace(catalogId: String, locationId: String, qty: Double): String? {
        val c = catalogDao.byId(catalogId) ?: return null
        val loc = locationDao.byId(locationId) ?: return null
        val key = catalogNameKey(c.name)
        val same = itemDao.allOnce().firstOrNull {
            !it.isDeleted && it.locationId == locationId &&
                it.section == loc.section && catalogNameKey(it.name) == key
        }
        if (same != null) {
            changeItemQty(same.id, qty)
            return same.id
        }
        return addItemFromCatalog(catalogId, locationId, qty)
    }

    /**
     * Правка записи базы. Если поменялось имя — ключ другой: запись
     * переносится на новый id, старая прячется, а живым товарам с прежним
     * именем правится название, чтобы связь с базой не потерялась.
     */
    suspend fun updateCatalog(
        e: CatalogEntity,
        name: String,
        unit: QuantityUnit,
        category: ItemCategory,
        minQty: Double,
        lastQty: Double,
        barcode: String?,
        shelfLifeDays: Int? = null,
    ) {
        val now = System.currentTimeMillis()
        val trimmed = name.trim()
        val key = catalogNameKey(trimmed)
        if (key == e.nameKey) {
            catalogDao.upsert(
                e.copy(
                    name = trimmed,
                    unit = unit.id,
                    category = category.id,
                    minQty = minQty,
                    lastQty = lastQty,
                    barcode = barcode,
                    shelfLifeDays = shelfLifeDays,
                    updatedAt = now,
                    dirty = true,
                )
            )
            notifyDataChanged()
            return
        }
        val section = runCatching { Section.valueOf(e.section) }.getOrNull() ?: Section.FOOD
        val target = catalogDao.byId(catalogId(section, trimmed))
        catalogDao.upsert(e.copy(isDeleted = true, updatedAt = now, dirty = true))
        catalogDao.upsert(
            CatalogEntity(
                id = catalogId(section, trimmed),
                name = trimmed,
                nameKey = key,
                section = e.section,
                unit = unit.id,
                category = category.id,
                minQty = minQty,
                barcode = barcode ?: target?.barcode,
                lastLocationId = e.lastLocationId,
                lastLocationPath = e.lastLocationPath,
                lastQty = lastQty,
                useCount = e.useCount + (target?.useCount ?: 0),
                lastBoughtAt = e.lastBoughtAt ?: target?.lastBoughtAt,
                buyIntervalDays = maxOf(e.buyIntervalDays, target?.buyIntervalDays ?: 0.0),
                shelfLifeDays = shelfLifeDays,
                lastPrice = e.lastPrice ?: target?.lastPrice,
                lastStore = e.lastStore ?: target?.lastStore,
                createdAt = minOf(e.createdAt, target?.createdAt ?: e.createdAt),
                updatedAt = now,
                isDeleted = false,
                dirty = true,
            )
        )
        for (item in itemDao.allOnce()) {
            if (item.isDeleted || item.section != e.section) continue
            if (catalogNameKey(item.name) != e.nameKey) continue
            itemDao.upsert(item.copy(name = trimmed, updatedAt = now, dirty = true))
        }
        notifyDataChanged()
    }

    /** Убирает только память: товар на местах остаётся как есть. */
    suspend fun deleteCatalog(e: CatalogEntity) {
        catalogDao.upsert(e.copy(isDeleted = true, updatedAt = System.currentTimeMillis(), dirty = true))
        notifyDataChanged()
    }

    suspend fun restoreCatalog(e: CatalogEntity) {
        catalogDao.upsert(e.copy(isDeleted = false, updatedAt = System.currentTimeMillis(), dirty = true))
        notifyDataChanged()
    }

    // ---------- «Куплено → на склад» ----------

    /**
     * Возврат покупки в запас:
     * 1. позиция, из которой её добавляли в список, ещё жива — плюсуем к ней;
     * 2. база помнит последнее место — recreate там;
     * 3. база не знает продукт — [RestockResult.NeedsPlace], место выбирает человек.
     */
    suspend fun restockShopping(entryId: String): RestockResult {
        val e = shoppingDao.byId(entryId) ?: return RestockResult.Skipped
        // Текстовое количество («пару пачек») числу не равно — берём 1.
        val addQty = if (e.qty > 0.0) e.qty else 1.0
        val locs = locationDao.allOnce().associateBy { it.id }

        val linked = e.sourceItemId?.let { itemDao.byId(it) }
        if (linked != null && !linked.isDeleted) {
            changeItemQty(linked.id, addQty)
            notePurchased(e, linked.name, linked.section)
            deleteShopping(e)
            return RestockResult.Done(linked.name, addQty, locationPath(locs, linked.locationId))
        }

        val known = findCatalogFor(e.name, e.section)
        if (known != null) {
            val loc = known.lastLocationId?.let { locationDao.byId(it) }
            if (loc != null && !loc.isDeleted && loc.section == known.section) {
                addOrSumInPlace(known.id, loc.id, addQty)
                notePurchased(e, known.name, known.section, known.id)
                deleteShopping(e)
                return RestockResult.Done(known.name, addQty, locationPath(locs, loc.id))
            }
            return RestockResult.NeedsPlace(
                PendingRestock(known.name, addQty, known.unit, known.section, known.id)
            )
        }

        return RestockResult.NeedsPlace(
            PendingRestock(e.name, addQty, e.unit, e.section ?: Section.FOOD.name, null)
        )
    }

    /** Кладёт ожидающую покупку в выбранное место и убирает запись из списка. */
    suspend fun restockInto(entryId: String, pending: PendingRestock, locationId: String): Boolean {
        val loc = locationDao.byId(locationId) ?: return false
        val section = runCatching { Section.valueOf(loc.section) }.getOrNull() ?: return false
        val c = pending.catalogId?.let { catalogDao.byId(it) }
        if (c != null) {
            addOrSumInPlace(c.id, locationId, pending.qty)
        } else {
            addItem(
                locationId = locationId,
                section = section,
                name = pending.name,
                qty = pending.qty,
                unit = QuantityUnit.fromId(pending.unit),
                category = ItemCategory.OTHER,
                expiryDate = null,
                minQty = 0.0,
                barcode = null,
            )
        }
        shoppingDao.byId(entryId)?.let { e ->
            notePurchased(e, pending.name, section.name, c?.id)
            deleteShopping(e)
        }
        return true
    }

    /**
     * Покупка обновляет привычку продукта: время последней покупки, интервал
     * между покупками, цену и магазин. Отсюда же считается «пора докупить» —
     * без отдельной истории покупок.
     */
    private suspend fun notePurchased(
        e: ShoppingEntity,
        name: String,
        section: String?,
        catalogId: String? = null,
    ) {
        val c = catalogId?.let { catalogDao.byId(it) } ?: findCatalogFor(name, section) ?: return
        val now = System.currentTimeMillis()
        val interval = c.lastBoughtAt?.let { last ->
            ((now - last) / 86_400_000.0).coerceIn(1.0, 365.0)
        } ?: c.buyIntervalDays
        catalogDao.upsert(
            c.copy(
                useCount = c.useCount + 1,
                lastBoughtAt = now,
                buyIntervalDays = interval,
                lastPrice = e.price ?: c.lastPrice,
                lastStore = e.store ?: c.lastStore,
                updatedAt = now,
                dirty = true,
            )
        )
    }

    private suspend fun findCatalogFor(name: String, section: String?): CatalogEntity? {
        val own = section?.let { runCatching { Section.valueOf(it) }.getOrNull() }
        if (own != null) {
            val hit = catalogDao.byId(catalogId(own, name))
            if (hit != null && !hit.isDeleted) return hit
        }
        for (s in Section.entries) {
            val row = catalogDao.byId(catalogId(s, name)) ?: continue
            if (!row.isDeleted) return row
        }
        return null
    }

    // ---------- Перемещение и экспорт ----------

    /**
     * Перекладывает количество из одной позиции в другую, не заводя дубль:
     * если в месте-приёмнике тот же продукт уже лежит — плюсуем к нему.
     * Операция не меняет память базы (последнее место обновит обычный
     * вызов [rememberProduct] при правке позиции).
     */
    suspend fun moveStock(fromItemId: String, toLocationId: String, qty: Double): Boolean {
        val from = itemDao.byId(fromItemId) ?: return false
        val toLoc = locationDao.byId(toLocationId) ?: return false
        val amount = qty.coerceAtMost(from.qty)
        if (amount <= 0.0 || from.locationId == toLocationId) return false
        val now = System.currentTimeMillis()

        val left = from.qty - amount
        itemDao.upsert(
            from.copy(
                qty = left,
                isDeleted = left <= 0.0,
                updatedAt = now,
                dirty = true,
            )
        )

        val key = catalogNameKey(from.name)
        val same = itemDao.allOnce().firstOrNull {
            !it.isDeleted && it.id != from.id && it.locationId == toLocationId &&
                it.section == toLoc.section && catalogNameKey(it.name) == key
        }
        if (same != null) {
            itemDao.upsert(same.copy(qty = same.qty + amount, updatedAt = now, dirty = true))
        } else {
            itemDao.upsert(
                from.copy(
                    id = UUID.randomUUID().toString(),
                    locationId = toLocationId,
                    qty = amount,
                    isDeleted = false,
                    createdAt = now,
                    updatedAt = now,
                    dirty = true,
                )
            )
        }
        notifyDataChanged()
        return true
    }

    /** Экспорт базы в CSV (разделитель `;` — открывается в Excel с кириллицей). */
    suspend fun exportCatalogCsv(): String {
        val locs = locationDao.allOnce().associateBy { it.id }
        val live = itemDao.allOnce().filter { !it.isDeleted }
        val rows = catalogDao.allOnce().filter { !it.isDeleted }.sortedBy { it.name.lowercase() }
        fun esc(v: Any?): String = "\"${(v ?: "").toString().replace("\"", "\"\"")}\""
        val head = listOf(
            "name", "section", "unit", "category", "minQty", "lastQty", "barcode",
            "lastPlace", "liveQty", "shelfLifeDays", "useCount", "lastBoughtAt",
            "buyIntervalDays", "lastPrice", "lastStore",
        ).joinToString(";") { esc(it) }
        val body = rows.map { c ->
            val path = c.lastLocationId?.let { locs[it] }?.let { loc ->
                val parts = mutableListOf<String>()
                var cur: LocationEntity? = loc
                var guard = 0
                while (cur != null && guard++ < 32) {
                    parts += cur.name
                    cur = cur.parentId?.let { locs[it] }
                }
                parts.asReversed().joinToString(" › ")
            }?.takeIf { it.isNotBlank() } ?: c.lastLocationPath
            val stock = live.filter {
                !it.isDeleted && it.section == c.section && catalogNameKey(it.name) == c.nameKey
            }.sumOf { it.qty }
            listOf(
                c.name, c.section, c.unit, c.category, c.minQty, c.lastQty, c.barcode,
                path, stock, c.shelfLifeDays, c.useCount, c.lastBoughtAt,
                c.buyIntervalDays, c.lastPrice, c.lastStore,
            ).joinToString(";") { esc(it) }
        }
        return (listOf(head) + body).joinToString("\r\n")
    }

    // ---------- Sync support (used by SyncManager) ----------

    suspend fun dirtyLocations(): List<LocationEntity> = locationDao.dirty()
    suspend fun dirtyItems(): List<ItemEntity> = itemDao.dirty()
    suspend fun dirtyShopping(): List<ShoppingEntity> = shoppingDao.dirty()
    suspend fun dirtyCatalog(): List<CatalogEntity> = catalogDao.dirty()

    suspend fun markLocationSynced(e: LocationEntity) = locationDao.markSyncedIfUnchanged(e.id, e.updatedAt)
    suspend fun markItemSynced(e: ItemEntity) = itemDao.markSyncedIfUnchanged(e.id, e.updatedAt)
    suspend fun markShoppingSynced(e: ShoppingEntity) = shoppingDao.markSyncedIfUnchanged(e.id, e.updatedAt)
    suspend fun markCatalogSynced(e: CatalogEntity) = catalogDao.markSyncedIfUnchanged(e.id, e.updatedAt)

    suspend fun upsertRemoteLocations(list: List<LocationEntity>) = locationDao.upsertAll(list)
    suspend fun upsertRemoteItems(list: List<ItemEntity>) = itemDao.upsertAll(list)
    suspend fun upsertRemoteShopping(list: List<ShoppingEntity>) = shoppingDao.upsertAll(list)
    suspend fun upsertRemoteCatalog(list: List<CatalogEntity>) = catalogDao.upsertAll(list)

    suspend fun localLocationById(id: String): LocationEntity? = locationDao.byId(id)
    suspend fun localItemById(id: String): ItemEntity? = itemDao.byId(id)
    suspend fun localShoppingById(id: String): ShoppingEntity? = shoppingDao.byId(id)
    suspend fun localCatalogById(id: String): CatalogEntity? = catalogDao.byId(id)
}
