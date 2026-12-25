package dev.paperreader.app.ui.screen

import dev.paperreader.logic.plugin.ExtensionReleaseKind
import dev.paperreader.logic.plugin.ExtensionStoreRecord
import dev.paperreader.logic.plugin.VerifiedExtensionRelease
import dev.paperreader.logic.plugin.VerifiedExtensionStoreIndex
import dev.paperreader.logic.provider.AvailableProviderPlugin
import dev.paperreader.logic.provider.ProviderManagerState
import dev.paperreader.logic.provider.UntrustedProviderPlugin
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class MarketplacePresentationTest {
    private val stores = listOf(
        store("Official", release(ExtensionReleaseKind.SOURCE, "Crossref"), release(ExtensionReleaseKind.THEME, "sepia")),
        store("Community", release(ExtensionReleaseKind.SOURCE, "arXiv")),
    )

    @Test
    fun `releases from every store share one case-insensitive order`() {
        assertEquals(listOf("arXiv", "Crossref", "sepia"), names(kind = null, query = "  "))
        assertEquals("Community", marketplaceEntries(stores, null, "arxiv").single().storeName)
    }

    @Test
    fun `kind and query narrow the list together`() {
        assertEquals(listOf("sepia"), names(ExtensionReleaseKind.THEME, ""))
        assertEquals(listOf("Crossref", "sepia"), names(null, "official"))
        assertEquals(listOf("Crossref"), names(ExtensionReleaseKind.SOURCE, "OFFICIAL"))
        assertEquals(emptyList<String>(), names(ExtensionReleaseKind.THEME, "arxiv"))
    }

    @Test
    fun `an outdated source stays updatable while an unrecoverable one is blocked`() {
        val providers = ProviderManagerState(
            available = listOf(
                AvailableProviderPlugin("dev.old", "Old", 2, setOf("old"), installedVersionCode = 1),
                AvailableProviderPlugin("dev.new", "New", 2, setOf("new")),
            ),
            untrusted = listOf(
                UntrustedProviderPlugin("dev.old", "ab", "Outdated", updateCanRemediate = true),
                UntrustedProviderPlugin("dev.bad", "cd", "Signer mismatch"),
            ),
        )

        assertEquals(
            mapOf("dev.old" to 1L, "dev.theme" to 4L),
            providers.installedExtensionVersions(mapOf("dev.theme" to 4L)),
        )
        assertEquals(setOf("dev.bad", "dev.broken"), providers.blockedExtensionPackages(setOf("dev.broken")))
    }

    private fun names(kind: ExtensionReleaseKind?, query: String): List<String> =
        marketplaceEntries(stores, kind, query).map { it.release.displayName }

    private fun store(name: String, vararg releases: VerifiedExtensionRelease) = ExtensionStoreRecord(
        indexUrl = "https://example.org/$name.json",
        pinned = false,
        index = VerifiedExtensionStoreIndex(
            storeId = name.lowercase(),
            displayName = name,
            websiteUrl = "https://example.org",
            sequence = 1,
            generatedAt = Instant.EPOCH,
            publicKeySha256 = "ab".repeat(32),
            signedPayloadSha256 = "ef".repeat(32),
            releases = releases.toList(),
        ),
    )

    private fun release(kind: ExtensionReleaseKind, name: String) = VerifiedExtensionRelease(
        kind = kind,
        packageName = "dev.example.${name.lowercase()}",
        serviceClassName = "dev.example.${name.lowercase()}.Service",
        displayName = name,
        versionCode = 2,
        minimumVersionCode = 1,
        versionName = "1.0.0",
        signerSha256 = "cd".repeat(32),
        minimumHostApi = 2,
        maximumHostApi = 2,
        installUrl = "https://example.org/extension.apk",
        license = "Apache-2.0",
        privacyUrl = null,
    )
}
