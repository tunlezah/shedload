package io.github.tunlezah.shedload.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Path.Companion.toOkioPath

/** Opens a database made by an older version of the app. Nothing in it may be lost. */
class MigrationTest {
    private val directory = kotlin.io.path.createTempDirectory("shedload").toOkioPath()

    @Test
    fun locationsBecomePlacesAndNothingIsLost() = runBlocking {
        makeVersion1 {
            execSQL("INSERT INTO location VALUES (1, 'Left wall, shelf 2'), (2, 'Not used any more'), (3, 'Under the bench')")
            execSQL(
                """
                INSERT INTO box VALUES (1, 'N1', 'Drill gear', 1, 'Heavy', 11, 100), (4, 'N2', '', 3, '', NULL, 300),
                    (7, 'N3', 'Paint', 1, '', NULL, 200), (9, 'N4', 'Loose', NULL, '', NULL, 50)
                """,
            )
            execSQL("INSERT INTO sticker VALUES ('ab', 1, 'N1', x'1216')")
            execSQL(
                """
                INSERT INTO item VALUES ('BCDF2345', 1, 'Hammer', 2, 'each', 'Hand tools', '', '', '', '', 'low', 10, NULL),
                    ('BCDF2346', 7, 'Brush', 1, 'each', 'Other', '', '', '', '', NULL, 11, 12)
                """,
            )
            execSQL("INSERT INTO photo VALUES (10, 1, NULL, 'a.jpg', 0, 5), (11, 1, NULL, 'b.jpg', 1, 6), (12, NULL, 'BCDF2345', 'c.jpg', 0, 7)")
            execSQL("INSERT INTO history VALUES (1, 'BCDF2345', 'Moved', 7, 1, 20)")
        }

        TestInventory(directory).use { test ->
            val boxes = test.inventory.boxes.first().associateBy { it.label.title }
            assertEquals(
                mapOf(
                    "Drill gear" to "In Left wall, shelf 2",
                    "Box N2" to "In Under the bench",
                    "Paint" to "In Left wall, shelf 2",
                    "Loose" to null,
                    "Left wall, shelf 2" to null,
                    "Under the bench" to null,
                ),
                boxes.mapValues { it.value.where },
            )
            assertEquals(listOf("N1", null), listOf("Drill gear", "Left wall, shelf 2").map { boxes.getValue(it).code })
            assertEquals("Heavy", boxes.getValue("Drill gear").notes)
            assertEquals("b.jpg", boxes.getValue("Drill gear").coverFile)
            assertEquals(2 to 1, boxes.getValue("Left wall, shelf 2").let { it.boxCount to it.itemCount })
            assertEquals(listOf("Hammer" to 2), test.inventory.itemsIn(1).first().map { it.name to it.quantity })
            assertEquals("Brush", test.inventory.bin.first().single().name)
            assertEquals(StickerLink("ab", 1, "N1"), test.inventory.stickers.first().single())
            assertEquals(2, test.inventory.photosOf(PhotoOwner.Box(1)).first().size)
            assertEquals(1, test.inventory.photosOf(PhotoOwner.Item("BCDF2345")).first().size)
            assertEquals(listOf("N3" to "N1"), test.inventory.history("BCDF2345").first().map { it.fromBox to it.toBox })
            assertEquals(0, test.brokenLinks())

            // The rules still hold afterwards.
            assertEquals(false, test.inventory.deleteBox(boxes.getValue("Under the bench").id))
            assertEquals(null, test.inventory.createBox("n1"))
        }
    }

    @Test
    fun anEmptyDatabaseUpgradesToo() = runBlocking {
        makeVersion1 {}
        TestInventory(directory).use { test ->
            assertEquals(emptyList(), test.inventory.boxes.first())
            test.inventory.createBox("N1", keptIn = KeptIn.NewPlace("Shed"))
            assertEquals(2, test.inventory.boxes.first().size)
        }
    }

    /** Makes the tables from the layout that version 1 was built with. */
    private fun makeVersion1(fill: SQLiteConnection.() -> Unit) {
        val layout = Json.parseToJsonElement(File("schemas/${ShedloadDatabase::class.qualifiedName}/1.json").readText())
            .jsonObject.getValue("database").jsonObject
        BundledSQLiteDriver().open((directory / "shedload.db").toString()).use { connection ->
            for (table in layout.getValue("entities").jsonArray.map { it.jsonObject }) {
                val name = table.getValue("tableName").jsonPrimitive.content
                val indices = table["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
                for (part in listOf(table) + indices) {
                    connection.execSQL(part.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", name))
                }
            }
            layout.getValue("setupQueries").jsonArray.forEach { connection.execSQL(it.jsonPrimitive.content) }
            connection.execSQL("PRAGMA user_version = 1")
            connection.fill()
        }
    }
}
