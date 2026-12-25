package dev.paperreader.logic.data

import android.database.Cursor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryQueryEquivalenceTest {
    private lateinit var database: LibraryDatabase

    @Before
    fun setUp() {
        database = openSeededLibraryDatabase()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun libraryAnnotationCountsMatchTheCorrelatedSubqueryOnTheSeed() = runBlocking {
        val expected = rawRows(CORRELATED_COUNT_QUERY) { cursor -> cursor.getString(0) to cursor.getInt(1) }
        val actual = database.libraryDao().observeLibrary().first().map { it.work.id to it.annotationCount }

        assertEquals(LIBRARY_QUERY_PAPERS, actual.size)
        assertEquals(expected, actual)
        assertTrue(actual.any { it.second == 0 })
        assertTrue(actual.any { it.second > 1 })
    }

    @Test
    fun libraryHighlightTextsMatchTheFullAnnotationRowsInOrderOnTheSeed() = runBlocking {
        val dao = database.libraryDao()
        val expected = dao.observeLibraryAnnotations().first().map {
            listOf(it.annotation.workId, it.annotation.quoteExact, it.annotation.note)
        }
        val actual = dao.observeLibraryHighlightTexts().first().map { listOf(it.workId, it.quoteExact, it.note) }

        assertEquals(LIBRARY_QUERY_ANNOTATIONS, actual.size)
        assertEquals(expected, actual)
        assertTrue(actual.any { it[2] == null })
        assertTrue(actual.any { it[2] != null })
    }

    private fun <T> rawRows(sql: String, read: (Cursor) -> T): List<T> =
        database.openHelper.readableDatabase.query(sql).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(read(cursor))
            }
        }

    private companion object {
        const val CORRELATED_COUNT_QUERY = "SELECT works.id, " +
            "(SELECT COUNT(*) FROM annotations WHERE annotations.workId = works.id) AS annotationCount " +
            "FROM works ORDER BY works.createdAtEpochMillis DESC, works.id"
    }
}
