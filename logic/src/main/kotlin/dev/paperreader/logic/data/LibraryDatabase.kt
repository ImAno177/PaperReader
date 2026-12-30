package dev.paperreader.logic.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        WorkEntity::class,
        CollectionEntity::class,
        WorkCollectionEntity::class,
        TagEntity::class,
        WorkTagEntity::class,
        AuthorEntity::class,
        IdentifierEntity::class,
        ManifestationEntity::class,
        FileEntity::class,
        ReadingStateEntity::class,
        ReadingBookmarkEntity::class,
        AnnotationEntity::class,
        TaskEntity::class,
        ReadingHistoryEntity::class,
        ReadingDayEntity::class,
        SavedSearchEntity::class,
        SavedSearchSourceEntity::class,
        SavedSearchHitEntity::class,
        PaperNoteEntity::class,
        ReadLaterEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class LibraryDatabase : RoomDatabase() {
    internal abstract fun libraryDao(): LibraryDao
    internal abstract fun libraryStatsDao(): LibraryStatsDao
    internal abstract fun taskDao(): TaskDao
    internal abstract fun readingHistoryDao(): ReadingHistoryDao
    internal abstract fun readingBookmarkDao(): ReadingBookmarkDao
    internal abstract fun readingDayDao(): ReadingDayDao
    internal abstract fun savedSearchDao(): SavedSearchDao
    internal abstract fun tagDao(): TagDao
    internal abstract fun paperNoteDao(): PaperNoteDao
    internal abstract fun readLaterDao(): ReadLaterDao
}
