package dev.paperreader.logic.data

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LibraryDatabase::class.java)

    private val databasePath = ApplicationProvider.getApplicationContext<Context>()
        .getDatabasePath("library-migration-test").absolutePath

    @After
    fun deleteDatabase() {
        File(databasePath).delete()
    }

    @Test
    fun `every shipped migration keeps a version one library and matches the current schema`() {
        helper.createDatabase(databasePath, 1).use(::seedVersionOne)

        helper.runMigrationsAndValidate(databasePath, LATEST_VERSION, true, *LibraryDatabaseMigrations.ALL).use { db ->
            assertEquals(1, db.count("works"))
            assertEquals(1, db.count("manifestations"))
            assertEquals(1, db.count("files"))
            assertEquals(1, db.count("paper_tasks"))
        }
    }

    private fun seedVersionOne(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO works (id, title, abstractText, subjects, publishedDateEpochDay, createdAtEpochMillis, " +
                "updatedAtEpochMillis) VALUES ('work', 'Existing paper', NULL, '', NULL, 1, 1)",
        )
        db.execSQL(
            "INSERT INTO manifestations (id, workId, type, sourceProvider, sourceRecordId, version, landingPageUrl, " +
                "pdfUrl, license, publishedDateEpochDay, updatedAtEpochMillis) VALUES ('manifestation', 'work', " +
                "'VERSION_OF_RECORD', 'fixture', 'record-1', NULL, NULL, 'https://example.org/paper.pdf', NULL, NULL, 1)",
        )
        db.execSQL(
            "INSERT INTO files (id, manifestationId, localPath, sha256, byteLength, mimeType, extractionStatus, " +
                "extractionManifestPath, updatedAtEpochMillis) VALUES ('file', 'manifestation', 'papers/existing.pdf', " +
                "'${"a".repeat(64)}', 42, 'application/pdf', 'NOT_STARTED', NULL, 1)",
        )
        db.execSQL(
            "INSERT INTO paper_tasks (id, kind, workId, targetKey, state, progress, attempt, failureCode, " +
                "createdAtEpochMillis, updatedAtEpochMillis) VALUES ('task', 'DOWNLOAD', 'work', 'manifestation', " +
                "'SUCCEEDED', 1.0, 1, NULL, 1, 1)",
        )
    }

    private fun SupportSQLiteDatabase.count(table: String): Int =
        query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private companion object {
        const val LATEST_VERSION = 7
    }
}
