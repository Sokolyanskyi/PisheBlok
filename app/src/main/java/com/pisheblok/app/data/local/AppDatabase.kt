package com.pisheblok.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [LocationEntity::class, ItemEntity::class, ShoppingEntity::class, CatalogEntity::class],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun locationDao(): LocationDao
    abstract fun itemDao(): ItemDao
    abstract fun shoppingDao(): ShoppingDao
    abstract fun catalogDao(): CatalogDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shopping ADD COLUMN priority TEXT NOT NULL DEFAULT 'URGENT'")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN barcode TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE locations ADD COLUMN iconStyle INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Списку покупок — текстовое количество и ручной порядок.
         * Порядок засеян от createdAt (-createdAt = «новые вперёд»), как было
         * до сортировки, чтобы перенос не перемешал существующие списки.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shopping ADD COLUMN qtyNote TEXT")
                db.execSQL("ALTER TABLE shopping ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE shopping SET sortOrder = -createdAt")
            }
        }

        /**
         * «База» продуктов: отдельная таблица-каталог + секция у списка покупок.
         *
         * Каталог создаётся пустым: засев из текущих товаров делает
         * [com.pisheblok.app.data.repo.Repository.backfillCatalog] на Kotlin —
         * SQLite `lower()` не понимает кириллицу, и ключи разошлись бы с теми,
         * что строит приложение.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `catalog` (" +
                        "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `nameKey` TEXT NOT NULL, " +
                        "`section` TEXT NOT NULL, `unit` TEXT NOT NULL, `category` TEXT NOT NULL, " +
                        "`minQty` REAL NOT NULL, `barcode` TEXT, `lastLocationId` TEXT, " +
                        "`lastLocationPath` TEXT NOT NULL, `lastQty` REAL NOT NULL, " +
                        "`useCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, `isDeleted` INTEGER NOT NULL, " +
                        "`dirty` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalog_section` ON `catalog` (`section`)")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_catalog_section_nameKey` " +
                        "ON `catalog` (`section`, `nameKey`)"
                )
                db.execSQL("ALTER TABLE shopping ADD COLUMN section TEXT")
            }
        }

        /**
         * Привычки покупок и цены: по ним база сама подсказывает «пора
         * докупить», подставляет срок годности и помнит последнюю цену.
         * Один штрихкод теперь склеивает переименованные продукты.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE catalog ADD COLUMN lastBoughtAt INTEGER")
                db.execSQL("ALTER TABLE catalog ADD COLUMN buyIntervalDays REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE catalog ADD COLUMN shelfLifeDays INTEGER")
                db.execSQL("ALTER TABLE catalog ADD COLUMN lastPrice REAL")
                db.execSQL("ALTER TABLE catalog ADD COLUMN lastStore TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_catalog_barcode` ON `catalog` (`barcode`)")
                db.execSQL("ALTER TABLE shopping ADD COLUMN price REAL")
                db.execSQL("ALTER TABLE shopping ADD COLUMN store TEXT")
            }
        }
    }
}
