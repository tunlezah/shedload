package io.github.tunlezah.shedload.data

import androidx.room3.Room
import androidx.room3.executeSQL
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.photos.PhotoStore
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath

class TestClock : Clock {
    private var time = Instant.parse("2026-12-28T02:00:00Z")

    override fun now() = time

    operator fun plusAssign(duration: Duration) {
        time += duration
    }
}

/** An inventory on disk, with the real database engine. [reopen] is what a restart does. */
class TestInventory(private val directory: Path = newDirectory()) : AutoCloseable {
    val clock = TestClock()
    val photos = PhotoStore(directory / "photos", FileSystem.SYSTEM, Dispatchers.IO)
    private var database = open()
    var inventory = Inventory(database, photos, clock)
        private set

    val dao get() = database.dao()

    fun reopen() {
        database.close()
        database = open()
        inventory = Inventory(database, photos, clock)
    }

    override fun close() {
        database.close()
        FileSystem.SYSTEM.deleteRecursively(directory)
    }

    /** Every row that points at something missing. */
    suspend fun brokenLinks(): Int = database.useReaderConnection { connection ->
        connection.usePrepared("PRAGMA foreign_key_check") { rows ->
            var broken = 0
            while (rows.step()) broken++
            broken
        }
    }

    /** What the connection that saves things has a setting at. */
    suspend fun setting(name: String): String = database.useWriterConnection { connection ->
        connection.usePrepared("PRAGMA $name") { row ->
            row.step()
            row.getText(0)
        }
    }

    /** Makes every change to [table] fail, as a full phone would. */
    suspend fun failToSave(table: String) = database.useWriterConnection { connection ->
        for (change in listOf("INSERT", "UPDATE")) {
            connection.executeSQL("CREATE TRIGGER full_$change BEFORE $change ON $table BEGIN SELECT RAISE(ABORT, 'full'); END")
        }
    }

    private fun open() =
        Room.databaseBuilder<ShedloadDatabase>((directory / "shedload.db").toString()).open(Dispatchers.IO)

    private companion object {
        fun newDirectory() = kotlin.io.path.createTempDirectory("shedload").toOkioPath()
    }
}

/** Writes its name instead of a picture. */
fun fakePhoto(content: String = "photo") = IncomingPhoto { full, thumbnail ->
    FileSystem.SYSTEM.write(full) { writeUtf8(content) }
    FileSystem.SYSTEM.write(thumbnail) { writeUtf8("small $content") }
    1_798_400_000_000
}
