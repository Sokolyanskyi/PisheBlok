package com.pisheblok.app

import android.app.Application
import androidx.room.Room
import com.pisheblok.app.auth.AuthManager
import com.pisheblok.app.data.local.AppDatabase
import com.pisheblok.app.data.repo.Repository
import com.pisheblok.app.sync.NetworkObserver
import com.pisheblok.app.sync.SyncManager
import com.pisheblok.app.sync.SyncStatus
import com.pisheblok.app.widget.refreshWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Simple manual dependency container. */
@OptIn(FlowPreview::class)
class AppContainer(app: Application) {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: AppDatabase = Room.databaseBuilder(app, AppDatabase::class.java, "pisheblok.db")
        .addMigrations(
            AppDatabase.MIGRATION_1_2,
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5,
            AppDatabase.MIGRATION_5_6,
            AppDatabase.MIGRATION_6_7,
        )
        .fallbackToDestructiveMigration()
        .build()

    val repository = Repository(
        database.locationDao(),
        database.itemDao(),
        database.shoppingDao(),
        database.catalogDao(),
    )
    val network = NetworkObserver(app)
    val auth = AuthManager(app)
    val sync = SyncManager(appScope, repository, auth, network)

    init {
        sync.start()
        appScope.launch {
            // «База» засевается из уже существующих товаров: после миграции
            // 5→6 таблица пустая, а у второго устройства товары приезжают
            // из облака позже — поэтому один повторный засев после синка.
            repository.backfillCatalog()
            // Одноразовая миграция старых статичных эмодзи на анимированную
            // библиотеку (идемпотентна: уже перенесённые не трогает).
            repository.migrateOldEmojiIcons()
            sync.status.filter { it is SyncStatus.Ok }.first()
            repository.backfillCatalog()
        }
        // keep the home-screen widget in sync with local data changes
        appScope.launch {
            repository.changes.debounce(3000).collect {
                refreshWidget(app)
            }
        }
    }
}
