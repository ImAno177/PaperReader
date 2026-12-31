package dev.paperreader.logic.data

import dev.paperreader.logic.data.repository.ManifestationKey
import dev.paperreader.logic.data.repository.manifestationKey
import dev.paperreader.logic.data.repository.normalizedManifestationRecord
import dev.paperreader.logic.data.repository.stableManifestationId
import dev.paperreader.logic.domain.Annotation
import dev.paperreader.logic.domain.CollectionId
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.domain.PaperCollection
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.PaperManifestation
import dev.paperreader.logic.domain.PaperTag
import dev.paperreader.logic.domain.PaperWork
import dev.paperreader.logic.domain.ReadingLocator
import dev.paperreader.logic.domain.ReadingState
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.identity.IdentityResolver
import dev.paperreader.logic.provider.RemoteManifestation
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.storage.sha256Hex
import java.time.Instant
import java.time.LocalDate

internal fun WorkEntity.toDomain(
    authors: List<AuthorEntity>,
    identifiers: List<IdentifierEntity>,
    manifestations: List<ManifestationEntity>,
    readingState: ReadingStateEntity?,
    files: List<FileEntity> = emptyList(),
    collections: List<CollectionEntity> = emptyList(),
    tags: List<TagEntity> = emptyList(),
    annotationCount: Int = 0,
    paperNote: String? = null,
    readLaterPosition: Int? = null,
): LibraryPaper = LibraryPaper(
    work = toDomain(authors, identifiers),
    manifestations = manifestations.sortedBy { it.id }.map(ManifestationEntity::toDomain),
    readingState = readingState?.toDomain(),
    localArtifacts = files.mapNotNull(FileEntity::toDomain).associateBy { it.manifestationId },
    collectionIds = collections.map { CollectionId(it.id) }.toSet(),
    tags = tags.sortedBy(TagEntity::nameKey).map(TagEntity::toDomain),
    annotationCount = annotationCount,
    paperNote = paperNote,
    readLaterPosition = readLaterPosition,
)

internal fun LibraryPaperAggregate.toDomain(): LibraryPaper = work.toDomain(
    authors = authors,
    identifiers = identifiers,
    manifestations = manifestations.map { it.manifestation },
    readingState = readingState,
    files = manifestations.flatMap { it.files },
    collections = collections,
    tags = tags,
    annotationCount = annotationCount,
    paperNote = paperNote?.body,
    readLaterPosition = readLater?.position,
)

internal fun TagEntity.toDomain() = PaperTag(
    id = TagId(id),
    name = name,
    createdAt = Instant.ofEpochMilli(createdAtEpochMillis),
)

internal fun CollectionEntity.toDomain() = PaperCollection(
    id = CollectionId(id),
    name = name,
    sortOrder = sortOrder,
    createdAt = Instant.ofEpochMilli(createdAtEpochMillis),
    updatedAt = Instant.ofEpochMilli(updatedAtEpochMillis),
)

internal fun WorkEntity.toDomain(
    authors: List<AuthorEntity>,
    identifiers: List<IdentifierEntity>,
): PaperWork = PaperWork(
    id = WorkId(id),
    title = title,
    abstractText = abstractText,
    subjects = subjects.split(SUBJECT_SEPARATOR).filter(String::isNotBlank).toSet(),
    authors = authors.sortedBy { it.position }.map { PaperAuthor(it.displayName, it.givenName, it.familyName, it.orcid) },
    identifiers = identifiers.map(IdentifierEntity::toDomain).toSet(),
    publishedDate = publishedDateEpochDay?.let(LocalDate::ofEpochDay),
    publicationYear = publicationYear,
    createdAt = Instant.ofEpochMilli(createdAtEpochMillis),
    updatedAt = Instant.ofEpochMilli(updatedAtEpochMillis),
)

internal fun IdentifierEntity.toDomain() = PaperIdentifier(
    type = IdentifierType.valueOf(type),
    value = value,
    authority = authority.takeIf(String::isNotEmpty),
)

internal fun ManifestationEntity.toDomain() = PaperManifestation(
    id = ManifestationId(id), workId = WorkId(workId), type = ManifestationType.valueOf(type),
    sourceProvider = sourceProvider, sourceRecordId = sourceRecordId, version = version,
    landingPageUrl = landingPageUrl, pdfUrl = pdfUrl, license = license,
    publishedDate = publishedDateEpochDay?.let(LocalDate::ofEpochDay),
    updatedAt = Instant.ofEpochMilli(updatedAtEpochMillis),
)

private fun ReadingStateEntity.toDomain() = ReadingState(
    workId = WorkId(workId), manifestationId = manifestationId?.let(::ManifestationId),
    locator = ReadingLocator(documentSha256, blockId, characterOffset, pageIndex, progression),
    status = ReadingStatus.valueOf(status), updatedAt = Instant.ofEpochMilli(updatedAtEpochMillis),
)

internal fun FileEntity.toDomain(): dev.paperreader.logic.domain.LocalPaperArtifact? {
    val path = localPath ?: return null
    val hash = sha256 ?: return null
    val length = byteLength ?: return null
    return dev.paperreader.logic.domain.LocalPaperArtifact(
        id = id,
        manifestationId = ManifestationId(manifestationId),
        storagePath = path,
        sha256 = hash,
        byteLength = length,
        mimeType = mimeType,
        updatedAt = Instant.ofEpochMilli(updatedAtEpochMillis),
    )
}

internal fun ReadingState.toEntity() = ReadingStateEntity(
    workId = workId.value, manifestationId = manifestationId?.value,
    documentSha256 = locator.documentSha256, blockId = locator.blockId,
    characterOffset = locator.characterOffset, pageIndex = locator.pageIndex,
    progression = locator.progression, status = status.name, updatedAtEpochMillis = updatedAt.toEpochMilli(),
)

internal fun RemotePaper.toEntities(
    workId: WorkId,
    now: Instant,
    canonicalIdentifiers: List<PaperIdentifier>,
    existingManifestations: List<ManifestationEntity>,
): RemotePaperEntities {
    val identifiers = canonicalIdentifiers.distinctBy(IdentityResolver::exactKey)
    val keys = manifestations.map { manifestation ->
        ManifestationKey(
            provider = providerId.lowercase(),
            record = providerRecordId.normalizedManifestationRecord(providerId),
            type = manifestation.type.name,
            version = manifestation.version,
        )
    }
    val ids = manifestationIds(workId, keys, manifestations, existingManifestations)
    return RemotePaperEntities(
        work = WorkEntity(workId.value, title, abstractText, subjects.joinToString(SUBJECT_SEPARATOR), publishedDate?.toEpochDay(), now.toEpochMilli(), (updatedAt ?: now).toEpochMilli(), publicationYear),
        authors = authors.mapIndexed { index, author -> AuthorEntity(workId.value, index, author.displayName, author.givenName, author.familyName, author.orcid) },
        identifiers = identifiers.map { IdentifierEntity(workId.value, it.type.name, it.value, it.authority.orEmpty()) },
        manifestations = manifestations.mapIndexed { index, manifestation ->
            ManifestationEntity(
                id = ids[index],
                workId = workId.value, type = manifestation.type.name, sourceProvider = providerId,
                sourceRecordId = providerRecordId, version = manifestation.version,
                landingPageUrl = manifestation.landingPageUrl, pdfUrl = manifestation.pdfUrl,
                license = manifestation.license, publishedDateEpochDay = manifestation.publishedDate?.toEpochDay(),
                updatedAtEpochMillis = (updatedAt ?: now).toEpochMilli(),
            )
        },
    )
}

private fun manifestationIds(
    workId: WorkId,
    keys: List<ManifestationKey>,
    incoming: List<RemoteManifestation>,
    existing: List<ManifestationEntity>,
): List<String> {
    val occurrences = HashMap<ManifestationKey, Int>()
    val expected = keys.map { key ->
        val occurrence = occurrences.merge(key, 1, Int::plus)!! - 1
        val stableId = stableManifestationId(workId, key)
        if (occurrence == 0) stableId else "m-" + sha256Hex("$stableId|$occurrence")
    }
    val unclaimed = existing.groupByTo(HashMap(), ::manifestationKey) { it }
    val ids = arrayOfNulls<String>(keys.size)
    fun claim(index: Int, matches: (ManifestationEntity) -> Boolean) {
        val rows = unclaimed[keys[index]] ?: return
        val row = rows.firstOrNull(matches) ?: return
        rows.remove(row)
        ids[index] = row.id
    }
    keys.indices.forEach { index ->
        claim(index) { it.landingPageUrl == incoming[index].landingPageUrl && it.pdfUrl == incoming[index].pdfUrl }
    }
    fun claimUniqueUrls(incomingUrl: (RemoteManifestation) -> String?, savedUrl: (ManifestationEntity) -> String?) {
        val pending = keys.indices.filter { ids[it] == null }.groupBy { keys[it] to incomingUrl(incoming[it]) }
        for ((identity, indices) in pending) {
            val (key, url) = identity
            if (url == null) continue
            val index = indices.singleOrNull() ?: continue
            val rows = unclaimed[key] ?: continue
            val row = rows.singleOrNull { savedUrl(it) == url } ?: continue
            rows.remove(row)
            ids[index] = row.id
        }
    }
    claimUniqueUrls(RemoteManifestation::landingPageUrl, ManifestationEntity::landingPageUrl)
    claimUniqueUrls(RemoteManifestation::pdfUrl, ManifestationEntity::pdfUrl)
    keys.indices.filter { ids[it] == null && incoming[it].landingPageUrl != null }.forEach { index ->
        claim(index) { it.landingPageUrl == incoming[index].landingPageUrl }
    }
    keys.indices.filter { ids[it] == null && incoming[it].pdfUrl != null }.forEach { index ->
        claim(index) { it.pdfUrl == incoming[index].pdfUrl }
    }
    keys.indices.filter { ids[it] == null }.forEach { index -> claim(index) { it.id == expected[index] } }
    val expectedIds = expected.toHashSet()
    keys.indices.filter { ids[it] == null }.forEach { index -> claim(index) { it.id !in expectedIds } }
    val taken = ids.filterNotNullTo(HashSet())
    return keys.indices.map { index ->
        ids[index] ?: generateSequence(expected[index]) { "m-" + sha256Hex("$it|$index") }
            .first { it !in taken }
            .also(taken::add)
    }
}

internal data class RemotePaperEntities(
    val work: WorkEntity,
    val authors: List<AuthorEntity>,
    val identifiers: List<IdentifierEntity>,
    val manifestations: List<ManifestationEntity>,
)

internal fun mergeIdentifiers(
    existing: List<IdentifierEntity>,
    incoming: List<IdentifierEntity>,
): List<IdentifierEntity> = (existing + incoming).distinct()

internal fun mergeWork(existing: WorkEntity?, incoming: WorkEntity): WorkEntity {
    if (existing == null) return incoming
    val subjects = (existing.subjects.split(SUBJECT_SEPARATOR) + incoming.subjects.split(SUBJECT_SEPARATOR))
        .filter(String::isNotBlank)
        .toSortedSet()
        .joinToString(SUBJECT_SEPARATOR)
    return incoming.copy(
        abstractText = incoming.abstractText ?: existing.abstractText,
        subjects = subjects,
        publishedDateEpochDay = incoming.publishedDateEpochDay ?: existing.publishedDateEpochDay,
        publicationYear = (incoming.publishedDateEpochDay ?: existing.publishedDateEpochDay)
            ?.let { LocalDate.ofEpochDay(it).year.takeIf { year -> year in 1..9999 } }
            ?: incoming.publicationYear ?: existing.publicationYear,
        createdAtEpochMillis = existing.createdAtEpochMillis,
        updatedAtEpochMillis = maxOf(existing.updatedAtEpochMillis, incoming.updatedAtEpochMillis),
    )
}

internal fun stableWorkId(identifiers: Iterable<PaperIdentifier>): WorkId {
    val key = identifiers.minOfOrNull(IdentityResolver::exactKey)
        ?: error("A paper must have at least one exact identifier")
    return WorkId("w-" + sha256Hex(key))
}

private const val SUBJECT_SEPARATOR = "\u001f"
