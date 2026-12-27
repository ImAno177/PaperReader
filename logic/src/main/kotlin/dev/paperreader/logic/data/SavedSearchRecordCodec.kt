package dev.paperreader.logic.data

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.provider.RemoteManifestation
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.provider.CitationMetrics
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

@OptIn(ExperimentalSerializationApi::class)
internal object SavedSearchRecordCodec {
    private val json = Json { encodeDefaults = true }

    fun encode(record: RemotePaper): String {
        requireBounded(record)
        val payload = json.encodeToString(Snapshot.from(record))
        require(payload.fitsPayloadLimit()) {
            "Saved-search provider record exceeds the local snapshot limit"
        }
        return payload
    }

    fun decode(payload: String): RemotePaper {
        require(payload.fitsPayloadLimit()) {
            "Saved-search provider record exceeds the local snapshot limit"
        }
        return json.decodeFromString<Snapshot>(payload).toRemotePaper().also(::requireBounded)
    }

    fun onlyCitationCheckTimeChanged(previous: SavedSearchHitEntity, incoming: RemotePaper): Boolean {
        val metrics = incoming.citationMetrics ?: return false
        val payload = previous.recordPayload
        if (!payload.fitsPayloadLimit() || fingerprint(payload) != previous.fingerprint) return false
        val snapshot = try {
            json.decodeFromString<Snapshot>(payload)
        } catch (_: IllegalArgumentException) {
            return false
        }
        val oldMetrics = snapshot.citationMetrics ?: return false
        return snapshot.copy(
            citationMetrics = oldMetrics.copy(observedAtEpochMillis = metrics.observedAt.toEpochMilli()),
        ) == Snapshot.from(incoming)
    }

    fun fingerprint(payload: String): String = MessageDigest.getInstance("SHA-256")
        .digest(payload.toByteArray(Charsets.UTF_8))
        .toHexString()

    private fun String.fitsPayloadLimit(): Boolean =
        length <= MAX_PAYLOAD_BYTES / MAX_UTF8_BYTES_PER_CODE_UNIT ||
            (length <= MAX_PAYLOAD_BYTES && toByteArray(Charsets.UTF_8).size <= MAX_PAYLOAD_BYTES)

    private fun requireBounded(record: RemotePaper) {
        require(record.authors.size <= MAX_AUTHORS)
        require(record.identifiers.size <= MAX_IDENTIFIERS)
        require(record.subjects.size <= MAX_SUBJECTS)
        require(record.manifestations.size <= MAX_MANIFESTATIONS)
        var characters = 0L
        fun account(value: String?) {
            characters += value?.length?.toLong() ?: 0L
            require(characters <= MAX_INPUT_CHARACTERS) {
                "Saved-search provider record exceeds the local input limit"
            }
        }
        account(record.providerId)
        account(record.providerRecordId)
        account(record.title)
        account(record.abstractText)
        record.authors.forEach { author ->
            account(author.displayName)
            account(author.givenName)
            account(author.familyName)
            account(author.orcid)
        }
        record.identifiers.forEach { identifier ->
            account(identifier.value)
            account(identifier.authority)
        }
        record.subjects.forEach(::account)
        record.manifestations.forEach { manifestation ->
            account(manifestation.version)
            account(manifestation.landingPageUrl)
            account(manifestation.pdfUrl)
            account(manifestation.license)
        }
        account(record.citationMetrics?.sourceId)
    }

    @Serializable
    private data class Snapshot(
        val schemaVersion: Int = SCHEMA_VERSION,
        val providerId: String,
        val providerRecordId: String,
        val title: String,
        val abstractText: String? = null,
        val authors: List<AuthorSnapshot> = emptyList(),
        val identifiers: List<IdentifierSnapshot> = emptyList(),
        val subjects: List<String> = emptyList(),
        val publishedDateEpochDay: Long? = null,
        val publicationYear: Int? = null,
        val updatedAtEpochMillis: Long? = null,
        val manifestations: List<ManifestationSnapshot> = emptyList(),
        @EncodeDefault(EncodeDefault.Mode.NEVER)
        val citationMetrics: CitationMetricsSnapshot? = null,
    ) {
        fun toRemotePaper(): RemotePaper {
            require(schemaVersion == SCHEMA_VERSION) { "Unsupported saved-search snapshot version" }
            return RemotePaper(
                providerId = providerId,
                providerRecordId = providerRecordId,
                title = title,
                abstractText = abstractText,
                authors = if (authors.isEmpty()) emptyList() else authors.map(AuthorSnapshot::toDomain),
                identifiers = if (identifiers.isEmpty()) emptySet() else identifiers.mapTo(linkedSetOf(), IdentifierSnapshot::toDomain),
                subjects = subjects.toSet(),
                publishedDate = publishedDateEpochDay?.let(LocalDate::ofEpochDay),
                publicationYear = publicationYear,
                updatedAt = updatedAtEpochMillis?.let(Instant::ofEpochMilli),
                manifestations = if (manifestations.isEmpty()) emptyList() else manifestations.map(ManifestationSnapshot::toDomain),
                citationMetrics = citationMetrics?.toDomain(),
            )
        }

        companion object {
            fun from(record: RemotePaper) = Snapshot(
                providerId = record.providerId,
                providerRecordId = record.providerRecordId,
                title = record.title,
                abstractText = record.abstractText,
                authors = if (record.authors.isEmpty()) emptyList() else record.authors.map(AuthorSnapshot::from),
                identifiers = IdentifierSnapshot.sorted(record.identifiers),
                subjects = record.subjects.sorted(),
                publishedDateEpochDay = record.publishedDate?.toEpochDay(),
                publicationYear = record.publicationYear,
                updatedAtEpochMillis = record.updatedAt?.toEpochMilli(),
                manifestations = ManifestationSnapshot.sorted(record.manifestations),
                citationMetrics = record.citationMetrics?.let(CitationMetricsSnapshot::from),
            )
        }
    }

    @Serializable
    private data class CitationMetricsSnapshot(
        val count: Int,
        val sourceId: String,
        val observedAtEpochMillis: Long,
    ) {
        fun toDomain() = CitationMetrics(count, sourceId, Instant.ofEpochMilli(observedAtEpochMillis))

        companion object {
            fun from(metrics: CitationMetrics) = CitationMetricsSnapshot(
                count = metrics.count,
                sourceId = metrics.sourceId,
                observedAtEpochMillis = metrics.observedAt.toEpochMilli(),
            )
        }
    }

    @Serializable
    private data class AuthorSnapshot(
        val displayName: String,
        val givenName: String? = null,
        val familyName: String? = null,
        val orcid: String? = null,
    ) {
        fun toDomain() = PaperAuthor(displayName, givenName, familyName, orcid)

        companion object {
            fun from(author: PaperAuthor) = AuthorSnapshot(
                author.displayName,
                author.givenName,
                author.familyName,
                author.orcid,
            )
        }
    }

    @Serializable
    private data class IdentifierSnapshot(
        val type: String,
        val value: String,
        val authority: String? = null,
    ) {
        fun toDomain() = PaperIdentifier(IdentifierType.valueOf(type), value, authority)

        companion object {
            private val order = compareBy(IdentifierSnapshot::type, IdentifierSnapshot::value, IdentifierSnapshot::authority)

            fun sorted(identifiers: Set<PaperIdentifier>): List<IdentifierSnapshot> = when (identifiers.size) {
                0 -> emptyList()
                1 -> listOf(from(identifiers.first()))
                else -> identifiers.map(::from).sortedWith(order)
            }

            fun from(identifier: PaperIdentifier) = IdentifierSnapshot(
                identifier.type.name,
                identifier.value,
                identifier.authority,
            )
        }
    }

    @Serializable
    private data class ManifestationSnapshot(
        val type: String,
        val version: String? = null,
        val landingPageUrl: String? = null,
        val pdfUrl: String? = null,
        val license: String? = null,
        val publishedDateEpochDay: Long? = null,
    ) {
        val stableKey: String
            get() = "$type|$version|$landingPageUrl|$pdfUrl|$license|$publishedDateEpochDay"

        fun toDomain() = RemoteManifestation(
            type = ManifestationType.valueOf(type),
            version = version,
            landingPageUrl = landingPageUrl,
            pdfUrl = pdfUrl,
            license = license,
            publishedDate = publishedDateEpochDay?.let(LocalDate::ofEpochDay),
        )

        companion object {
            fun sorted(records: List<RemoteManifestation>): List<ManifestationSnapshot> {
                if (records.isEmpty()) return emptyList()
                if (records.size == 1) return listOf(from(records.first()))
                val keyed = records.mapTo(ArrayList(records.size)) { record ->
                    val snapshot = from(record)
                    snapshot.stableKey to snapshot
                }
                keyed.sortBy { it.first }
                return keyed.map { it.second }
            }

            fun from(manifestation: RemoteManifestation) = ManifestationSnapshot(
                manifestation.type.name,
                manifestation.version,
                manifestation.landingPageUrl,
                manifestation.pdfUrl,
                manifestation.license,
                manifestation.publishedDate?.toEpochDay(),
            )
        }
    }

    private const val SCHEMA_VERSION = 1
    private const val MAX_UTF8_BYTES_PER_CODE_UNIT = 3
    private const val MAX_PAYLOAD_BYTES = 512 * 1024
    private const val MAX_INPUT_CHARACTERS = 256L * 1024L
    private const val MAX_AUTHORS = 512
    private const val MAX_IDENTIFIERS = 256
    private const val MAX_SUBJECTS = 512
    private const val MAX_MANIFESTATIONS = 128
}
