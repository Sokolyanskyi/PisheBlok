package com.pisheblok.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "locations",
    indices = [Index("parentId"), Index("section")]
)
data class LocationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,          // LocationType.name
    val parentId: String?,     // null = root
    val icon: String,          // emoji
    val iconStyle: Int = 0,    // стиль подачи эмодзи (0..3, см. EmojiGlyph)
    val section: String,       // Section.name
    val sortOrder: Int,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val dirty: Boolean = false,
)

@Entity(
    tableName = "items",
    indices = [Index("locationId"), Index("section")]
)
data class ItemEntity(
    @PrimaryKey val id: String,
    val locationId: String,
    val name: String,
    val qty: Double,
    val unit: String,          // Unit.id
    val category: String,      // ItemCategory.id
    val expiryDate: Long?,     // epoch millis at local midnight, null = none
    val minQty: Double,        // low-stock threshold
    val barcode: String? = null,
    val section: String,       // Section.name
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val dirty: Boolean = false,
)

@Entity(tableName = "shopping")
data class ShoppingEntity(
    @PrimaryKey val id: String,
    val name: String,
    val qty: Double,           // числовое количество (0, если вписан текст)
    val qtyNote: String?,      // количество текстом («пару пачек»), null = число
    val unit: String,          // Unit.id
    val done: Boolean = false,
    val priority: String = "URGENT", // ShoppingPriority.name
    val sortOrder: Long = 0,   // ручной порядок: меньше = выше
    val sourceItemId: String?, // linked inventory item (auto-added from "running low")
    val section: String? = null, // FOOD/CHEM — куда вернуть после покупки (null = неизвестно)
    val price: Double? = null,   // цена purchases — история цен по продукту
    val store: String? = null,   // где покупали
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val dirty: Boolean = false,
)

/**
 * «База» — каталог всего, что когда-либо лежало в доме.
 *
 * Хранит не количество, а память о продукте: как он называется, в чём
 * измеряется, какая категория/порог/штрихкод и где он лежал в последний
 * раз. Запись живёт вечно: товар закончился, место удалили — база помнит,
 * куда вернуть покупку.
 *
 * `id` детерминирован (`SECTION:nameKey`), поэтому одна и та же позиция с
 * двух устройств приезжает одним документом, а не дублем.
 */
@Entity(
    tableName = "catalog",
    indices = [Index("section"), Index("barcode"), Index(value = ["section", "nameKey"], unique = true)]
)
data class CatalogEntity(
    @PrimaryKey val id: String,        // "FOOD:молоко"
    val name: String,                  // как назвали в последний раз
    val nameKey: String,               // нормализованное имя — ключ связи
    val section: String,               // Section.name
    val unit: String,                  // Unit.id
    val category: String,              // ItemCategory.id
    val minQty: Double,                // порог «заканчивается» по умолчанию
    val barcode: String? = null,
    val lastLocationId: String? = null,
    val lastLocationPath: String = "", // снимок пути: переживает удаление места
    val lastQty: Double = 1.0,         // сколько обычно берут
    val useCount: Int = 1,             // сколько раз добавляли/докупали
    val lastBoughtAt: Long? = null,    // последняя покупка — основа «пора докупить»
    val buyIntervalDays: Double = 0.0, // средний интервал между покупками
    val shelfLifeDays: Int? = null,    // срок годности по умолчанию при добавлении из базы
    val lastPrice: Double? = null,     // цена в последней покупке
    val lastStore: String? = null,     // магазин последней покупки
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val dirty: Boolean = false,
)
