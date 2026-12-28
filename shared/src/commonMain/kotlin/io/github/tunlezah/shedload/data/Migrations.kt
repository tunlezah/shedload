package io.github.tunlezah.shedload.data

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Version 1 had a location written on each box. Now a box can be in another box, so each location in
 * use becomes a place that holds the boxes that were there.
 */
internal object LocationsBecomePlaces : Migration(1, 2) {
    override suspend fun migrate(connection: SQLiteConnection) {
        // SQLite can't make a column optional, so this builds the table again. Room leaves foreign keys
        // unchecked during a migration, so dropping the old table takes nothing else with it.
        for (sql in listOf(
            """
            CREATE TABLE `_new_box` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `code` TEXT COLLATE NOCASE,
                `name` TEXT NOT NULL, `parentId` INTEGER, `notes` TEXT NOT NULL, `coverPhotoId` INTEGER,
                `openedAt` INTEGER NOT NULL,
                FOREIGN KEY(`parentId`) REFERENCES `box`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)
            """,
            """
            INSERT INTO _new_box (id, code, name, parentId, notes, coverPhotoId, openedAt)
            SELECT id, code, name, locationId + (SELECT MAX(id) FROM box), notes, coverPhotoId, openedAt FROM box
            """,
            """
            INSERT INTO _new_box (id, code, name, parentId, notes, coverPhotoId, openedAt)
            SELECT location.id + (SELECT MAX(id) FROM box), NULL, location.name, NULL, '', NULL, MAX(box.openedAt)
            FROM location JOIN box ON box.locationId = location.id GROUP BY location.id
            """,
            "DROP TABLE box",
            "ALTER TABLE `_new_box` RENAME TO `box`",
            "DROP TABLE location",
            "CREATE UNIQUE INDEX `index_box_code` ON `box` (`code`)",
            "CREATE INDEX `index_box_parentId` ON `box` (`parentId`)",
        )) {
            connection.execSQL(sql.trimIndent())
        }
    }
}
