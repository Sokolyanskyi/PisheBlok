package com.pisheblok.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {

    @Query("SELECT * FROM locations WHERE isDeleted = 0 AND section = :section ORDER BY sortOrder, name")
    fun observeBySection(section: String): Flow<List<LocationEntity>>

    @Query("SELECT * FROM locations WHERE isDeleted = 0")
    fun observeAll(): Flow<List<LocationEntity>>

    @Query("SELECT * FROM locations WHERE id = :id")
    suspend fun byId(id: String): LocationEntity?

    @Query("SELECT * FROM locations")
    suspend fun allOnce(): List<LocationEntity>

    @Query("SELECT * FROM locations WHERE dirty = 1")
    suspend fun dirty(): List<LocationEntity>

    @Upsert
    suspend fun upsert(e: LocationEntity)

    @Upsert
    suspend fun upsertAll(list: List<LocationEntity>)

    @Query("UPDATE locations SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSyncedIfUnchanged(id: String, updatedAt: Long)

    @Query("SELECT MAX(sortOrder) FROM locations WHERE parentId IS :parentId AND isDeleted = 0")
    suspend fun maxSortOrder(parentId: String?): Int?
}

@Dao
interface ItemDao {

    @Query("SELECT * FROM items WHERE isDeleted = 0 AND section = :section")
    fun observeBySection(section: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE section = :section")
    fun observeBySectionIncludingDeleted(section: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE isDeleted = 0")
    fun observeAll(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun byId(id: String): ItemEntity?

    @Query("SELECT * FROM items")
    suspend fun allOnce(): List<ItemEntity>

    @Query("SELECT * FROM items WHERE dirty = 1")
    suspend fun dirty(): List<ItemEntity>

    @Upsert
    suspend fun upsert(e: ItemEntity)

    @Upsert
    suspend fun upsertAll(list: List<ItemEntity>)

    @Query("UPDATE items SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSyncedIfUnchanged(id: String, updatedAt: Long)
}

@Dao
interface ShoppingDao {

    @Query("SELECT * FROM shopping WHERE isDeleted = 0 ORDER BY done, sortOrder, createdAt DESC")
    fun observeAll(): Flow<List<ShoppingEntity>>

    @Query("SELECT * FROM shopping WHERE id = :id")
    suspend fun byId(id: String): ShoppingEntity?

    @Query("SELECT * FROM shopping WHERE isDeleted = 0")
    suspend fun allOnce(): List<ShoppingEntity>

    @Query("SELECT MIN(sortOrder) FROM shopping WHERE isDeleted = 0")
    suspend fun minSortOrder(): Long?

    @Query("SELECT * FROM shopping WHERE dirty = 1")
    suspend fun dirty(): List<ShoppingEntity>

    @Upsert
    suspend fun upsert(e: ShoppingEntity)

    @Upsert
    suspend fun upsertAll(list: List<ShoppingEntity>)

    @Query("UPDATE shopping SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSyncedIfUnchanged(id: String, updatedAt: Long)

    @Query("UPDATE shopping SET isDeleted = 1, dirty = 1, updatedAt = :now WHERE done = 1 AND isDeleted = 0")
    suspend fun clearDone(now: Long)
}

@Dao
interface CatalogDao {

    /** Вся база, «часто используемое» сверху. */
    @Query("SELECT * FROM catalog WHERE isDeleted = 0 ORDER BY useCount DESC, updatedAt DESC")
    fun observeAll(): Flow<List<CatalogEntity>>

    @Query("SELECT * FROM catalog WHERE isDeleted = 0 AND section = :section ORDER BY useCount DESC, updatedAt DESC")
    fun observeBySection(section: String): Flow<List<CatalogEntity>>

    @Query("SELECT * FROM catalog WHERE id = :id")
    suspend fun byId(id: String): CatalogEntity?

    /** Один штрихкод = один продукт, даже если название меняли. */
    @Query("SELECT * FROM catalog WHERE isDeleted = 0 AND barcode = :barcode LIMIT 1")
    suspend fun byBarcode(barcode: String): CatalogEntity?

    /** Включая tombstone-записи: backfill не должен воскрешать удалённое вручную. */
    @Query("SELECT * FROM catalog")
    suspend fun allOnce(): List<CatalogEntity>

    @Query("SELECT * FROM catalog WHERE dirty = 1")
    suspend fun dirty(): List<CatalogEntity>

    @Upsert
    suspend fun upsert(e: CatalogEntity)

    @Upsert
    suspend fun upsertAll(list: List<CatalogEntity>)

    @Query("DELETE FROM catalog WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE catalog SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSyncedIfUnchanged(id: String, updatedAt: Long)
}
