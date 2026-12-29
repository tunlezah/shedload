package io.github.tunlezah.shedload.data

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.coroutines.CoroutineContext

/**
 * Every change to a table needs a higher version and a migration. Never add a destructive fallback:
 * this is the only copy of someone's inventory. The same goes for `BACKUP_FORMAT`, and a new table has
 * to be added to [Everything].
 */
@Database(
    entities = [
        BoxRow::class,
        StickerRow::class,
        ItemRow::class,
        PhotoRow::class,
        HistoryRow::class,
    ],
    version = 2,
)
@ConstructedBy(ShedloadDatabaseConstructor::class)
abstract class ShedloadDatabase : RoomDatabase() {
    abstract fun dao(): ShedloadDao
    abstract fun everythingDao(): EverythingDao
}

// Room writes the actual declarations.
@Suppress("KotlinNoActualForExpect")
expect object ShedloadDatabaseConstructor : RoomDatabaseConstructor<ShedloadDatabase> {
    override fun initialize(): ShedloadDatabase
}

fun RoomDatabase.Builder<ShedloadDatabase>.open(queries: CoroutineContext): ShedloadDatabase =
    setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(queries)
        .addMigrations(LocationsBecomePlaces)
        .build()
