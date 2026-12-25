package dev.paperreader.logic.data

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        LibraryDatabase::class.java,
    )

    @After
    fun cleanUp() {
        java.io.File(DATABASE_NAME).delete()
    }

    @Test
    fun migrationOneToTwoPreservesExistingRowsAndAddsCollections() {
        helper.createDatabase(DATABASE_NAME, 1).use { db -> seedVersionOne(db) }

        helper.runMigrationsAndValidate(
            DATABASE_NAME,
            2,
            true,
            LibraryDatabaseMigrations.MIGRATION_1_2,
        ).use { db ->
            assertEquals(1, db.count("works"))
            assertEquals(1, db.count("files"))
            assertEquals(1, db.count("paper_tasks"))
            assertEquals(0, db.count("collections"))
            db.execSQL(
                "INSERT INTO collections (name, sortOrder, createdAtEpochMillis, updatedAtEpochMillis) " +
                    "VALUES ('Migration kept data', 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO work_collections (workId, collectionId) " +
                    "VALUES ('work-existing', (SELECT id FROM collections LIMIT 1))",
            )
            assertEquals(1, db.count("work_collections"))
        }
    }

    @Test
    fun migrationTwoToThreePreservesCollectionsAndReaderStateAndAddsBookmarks() {
        helper.createDatabase(DATABASE_NAME, 2).use { db ->
            seedVersionOne(db)
            db.execSQL(
                "INSERT INTO collections (name, sortOrder, createdAtEpochMillis, updatedAtEpochMillis) " +
                    "VALUES ('Existing collection', 0, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO work_collections (workId, collectionId) " +
                    "VALUES ('work-existing', (SELECT id FROM collections LIMIT 1))",
            )
            db.execSQL(
                """
                INSERT INTO reading_state (
                    workId, manifestationId, documentSha256, blockId, characterOffset,
                    pageIndex, progression, status, updatedAtEpochMillis
                ) VALUES ('work-existing', 'manifestation-existing', '${"a".repeat(64)}', NULL, 0, 4, 0.5, 'READING', 1)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(
            DATABASE_NAME,
            3,
            true,
            LibraryDatabaseMigrations.MIGRATION_2_3,
        ).use { db ->
            assertEquals(1, db.count("works"))
            assertEquals(1, db.count("files"))
            assertEquals(1, db.count("paper_tasks"))
            assertEquals(1, db.count("collections"))
            assertEquals(1, db.count("work_collections"))
            assertEquals(1, db.count("reading_state"))
            assertEquals(0, db.count("reading_bookmarks"))
            db.execSQL(
                """
                INSERT INTO reading_bookmarks (
                    workId, manifestationId, documentSha256, pageIndex, id, createdAtEpochMillis
                ) VALUES ('work-existing', 'manifestation-existing', '${"a".repeat(64)}', 4, '${"b".repeat(64)}', 1)
                """.trimIndent(),
            )
            assertEquals(1, db.count("reading_bookmarks"))
        }
    }

    @Test
    fun migrationThreeToFourPreservesLibraryAndAddsSavedSearchFeedTables() {
        helper.createDatabase(DATABASE_NAME, 3).use { db -> seedVersionOne(db) }

        helper.runMigrationsAndValidate(
            DATABASE_NAME,
            4,
            true,
            LibraryDatabaseMigrations.MIGRATION_3_4,
        ).use { db ->
            assertEquals(1, db.count("works"))
            assertEquals(1, db.count("files"))
            assertEquals(1, db.count("paper_tasks"))
            assertEquals(0, db.count("saved_searches"))
            assertEquals(0, db.count("saved_search_sources"))
            assertEquals(0, db.count("saved_search_hits"))
            db.execSQL(
                "INSERT INTO saved_searches (id, queryText, createdAtEpochMillis) " +
                    "VALUES ('saved-1', 'migration', 1)",
            )
            db.execSQL(
                "INSERT INTO saved_search_sources " +
                    "(searchId, providerId, lastCheckedAtEpochMillis, lastSuccessAtEpochMillis, failureKind, retryAfterEpochMillis) " +
                    "VALUES ('saved-1', 'arxiv', NULL, NULL, NULL, NULL)",
            )
            assertEquals(1, db.count("saved_search_sources"))
        }
    }

    @Test
    fun migrationFourToFivePreservesRowsAndAllowsYearWithoutInventingDate() {
        helper.createDatabase(DATABASE_NAME, 4).use { db -> seedVersionOne(db) }
        helper.runMigrationsAndValidate(DATABASE_NAME, 5, true, LibraryDatabaseMigrations.MIGRATION_4_5).use { db ->
            assertEquals(1, db.count("works"))
            assertEquals(1, db.count("files"))
            assertEquals(1, db.count("paper_tasks"))
            db.query("SELECT publicationYear FROM works").use { cursor ->
                check(cursor.moveToFirst())
                org.junit.Assert.assertTrue(cursor.isNull(0))
            }
            db.execSQL("UPDATE works SET publicationYear = 2024")
            db.query("SELECT publicationYear, publishedDateEpochDay FROM works").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals(2024, cursor.getInt(0))
                org.junit.Assert.assertTrue(cursor.isNull(1))
            }
        }
    }

    @Test
    fun migrationFiveToSixPreservesLibraryAndAddsReadingDays() {
        helper.createDatabase(DATABASE_NAME, 5).use { db -> seedVersionOne(db) }
        helper.runMigrationsAndValidate(DATABASE_NAME, 6, true, LibraryDatabaseMigrations.MIGRATION_5_6).use { db ->
            assertEquals(1, db.count("works"))
            assertEquals(1, db.count("files"))
            assertEquals(1, db.count("paper_tasks"))
            assertEquals(0, db.count("reading_days"))
            db.execSQL("INSERT INTO reading_days (epochDay, durationMillis) VALUES (20000, 600000)")
            db.execSQL("INSERT INTO reading_days (epochDay, durationMillis) VALUES (20001, 60000)")
            assertEquals(2, db.count("reading_days"))
        }
    }

    @Test
    fun migrationSixToSevenPreservesLibraryAndAddsTagsWithCaseInsensitiveUniqueness() {
        helper.createDatabase(DATABASE_NAME, 6).use { db -> seedVersionOne(db) }
        helper.runMigrationsAndValidate(DATABASE_NAME, 7, true, LibraryDatabaseMigrations.MIGRATION_6_7).use { db ->
            assertEquals(1, db.count("works"))
            assertEquals(1, db.count("files"))
            assertEquals(1, db.count("paper_tasks"))
            assertEquals(0, db.count("tags"))
            assertEquals(0, db.count("work_tags"))
            db.execSQL("INSERT INTO tags (name, nameKey, createdAtEpochMillis) VALUES ('Methods', 'methods', 1)")
            db.execSQL(
                "INSERT INTO work_tags (workId, tagId) VALUES ('work-existing', (SELECT id FROM tags LIMIT 1))",
            )
            assertEquals(1, db.count("work_tags"))
            assertThrowsConstraint {
                db.execSQL("INSERT INTO tags (name, nameKey, createdAtEpochMillis) VALUES ('METHODS', 'methods', 2)")
            }
            db.execSQL("PRAGMA foreign_keys = ON")
            db.execSQL("DELETE FROM works WHERE id = 'work-existing'")
            assertEquals(0, db.count("work_tags"))
            assertEquals(1, db.count("tags"))
        }
    }

    private fun assertThrowsConstraint(block: () -> Unit) {
        try {
            block()
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            return
        }
        org.junit.Assert.fail("Expected a unique constraint violation")
    }

    private fun seedVersionOne(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            INSERT INTO works (
                id, title, abstractText, subjects, publishedDateEpochDay,
                createdAtEpochMillis, updatedAtEpochMillis
            ) VALUES ('work-existing', 'Existing paper', NULL, '', NULL, 1, 1)
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO manifestations (
                id, workId, type, sourceProvider, sourceRecordId, version,
                landingPageUrl, pdfUrl, license, publishedDateEpochDay, updatedAtEpochMillis
            ) VALUES (
                'manifestation-existing', 'work-existing', 'VERSION_OF_RECORD', 'fixture', 'record-1',
                NULL, NULL, 'https://example.org/paper.pdf', NULL, NULL, 1
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO files (
                id, manifestationId, localPath, sha256, byteLength, mimeType,
                extractionStatus, extractionManifestPath, updatedAtEpochMillis
            ) VALUES (
                'file-existing', 'manifestation-existing', 'papers/existing.pdf',
                '${"a".repeat(64)}', 42, 'application/pdf', 'NOT_STARTED', NULL, 1
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO paper_tasks (
                id, kind, workId, targetKey, state, progress, attempt,
                failureCode, createdAtEpochMillis, updatedAtEpochMillis
            ) VALUES (
                'task-existing', 'DOWNLOAD', 'work-existing', 'manifestation-existing',
                'SUCCEEDED', 1.0, 1, NULL, 1, 1
            )
            """.trimIndent(),
        )
    }

    private fun SupportSQLiteDatabase.count(table: String): Int =
        query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private companion object {
        val DATABASE_NAME: String = ApplicationProvider.getApplicationContext<Context>()
            .getDatabasePath("collections-migration-test").absolutePath
    }
}
