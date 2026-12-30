package dev.paperreader.logic.data

import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation

data class WorkTitleRow(val id: String, val title: String)

data class LibraryAnnotationRow(
    @Embedded val annotation: AnnotationEntity,
    val paperTitle: String,
)

data class LibraryHighlightTextRow(
    val workId: String,
    val quoteExact: String,
    val note: String?,
)

data class WorkIdentifiers(
    val id: String,
    @Relation(parentColumn = "id", entityColumn = "workId")
    val identifiers: List<IdentifierEntity>,
)

data class LibraryPaperAggregate(
    @Embedded val work: WorkEntity,
    val annotationCount: Int,
    @Relation(parentColumn = "id", entityColumn = "workId")
    val authors: List<AuthorEntity>,
    @Relation(parentColumn = "id", entityColumn = "workId")
    val identifiers: List<IdentifierEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "workId",
        entity = ManifestationEntity::class,
    )
    val manifestations: List<ManifestationWithFiles>,
    @Relation(parentColumn = "id", entityColumn = "workId")
    val readingState: ReadingStateEntity?,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = WorkCollectionEntity::class,
            parentColumn = "workId",
            entityColumn = "collectionId",
        ),
    )
    val collections: List<CollectionEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = WorkTagEntity::class,
            parentColumn = "workId",
            entityColumn = "tagId",
        ),
    )
    val tags: List<TagEntity>,
    @Relation(parentColumn = "id", entityColumn = "workId")
    val paperNote: PaperNoteEntity?,
    @Relation(parentColumn = "id", entityColumn = "workId")
    val readLater: ReadLaterEntity?,
)

data class ManifestationWithFiles(
    @Embedded val manifestation: ManifestationEntity,
    @Relation(parentColumn = "id", entityColumn = "manifestationId")
    val files: List<FileEntity>,
)

data class SavedSearchWithSources(
    @Embedded val search: SavedSearchEntity,
    @Relation(parentColumn = "id", entityColumn = "searchId")
    val sources: List<SavedSearchSourceEntity>,
)

data class SavedSearchAggregate(
    @Embedded val search: SavedSearchEntity,
    @Relation(parentColumn = "id", entityColumn = "searchId")
    val sources: List<SavedSearchSourceEntity>,
    @Relation(parentColumn = "id", entityColumn = "searchId")
    val hits: List<SavedSearchHitEntity>,
)
