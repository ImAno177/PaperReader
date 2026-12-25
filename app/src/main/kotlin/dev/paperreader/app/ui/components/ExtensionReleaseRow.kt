package dev.paperreader.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.extensions.ExtensionInstallState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.plugin.ExtensionReleaseKind
import dev.paperreader.logic.plugin.VerifiedExtensionRelease

@Composable
internal fun ExtensionReleaseRow(
    release: VerifiedExtensionRelease,
    installState: ExtensionInstallState?,
    blocked: Boolean,
    installedVersionCode: Long?,
    onInstallExtension: (VerifiedExtensionRelease) -> Unit,
    onDismissInstallState: (String) -> Unit,
    onRefreshStore: (() -> Unit)?,
    storeName: String? = null,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        color = PaperTheme.tokens.surfaceMuted,
        shape = RoundedCornerShape(PaperTheme.tokens.cornerRadius),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val artifactReady = release.apkSha256 != null && release.apkSizeBytes != null
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        release.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(R.string.extension_version_and_license, release.versionName, release.license),
                        color = PaperTheme.tokens.inkMuted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    storeName?.let { name ->
                        Text(
                            stringResource(R.string.marketplace_release_store, name),
                            color = PaperTheme.tokens.inkMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!release.compatible || release.kind == ExtensionReleaseKind.THEME) {
                        StatusBadge(
                            text = if (release.compatible) {
                                stringResource(R.string.extension_kind_theme)
                            } else {
                                stringResource(R.string.extension_incompatible)
                            },
                            color = if (release.compatible) PaperTheme.tokens.success else PaperTheme.tokens.danger,
                        )
                    }
                    when {
                        blocked -> StatusBadge(
                            text = stringResource(R.string.extension_blocked),
                            icon = PaperIconKey.ERROR,
                            color = PaperTheme.tokens.danger,
                        )
                        installedVersionCode != null && installedVersionCode >= release.versionCode -> StatusBadge(
                            text = stringResource(R.string.provider_installed_section),
                            color = PaperTheme.tokens.success,
                        )
                        release.compatible && !artifactReady -> StatusBadge(
                            text = stringResource(R.string.extension_unavailable),
                            color = PaperTheme.tokens.warning,
                        )
                    }
                }
            }
            if (!blocked &&
                (installedVersionCode == null || installedVersionCode < release.versionCode) &&
                release.compatible &&
                artifactReady
            ) {
                ExtensionInstallAction(
                    release = release,
                    state = installState,
                    update = installedVersionCode != null,
                    onInstall = onInstallExtension,
                    onDismissState = onDismissInstallState,
                    onRefreshStore = onRefreshStore,
                )
            }
        }
    }
}

@Composable
internal fun ExtensionInstallAction(
    release: VerifiedExtensionRelease,
    state: ExtensionInstallState?,
    update: Boolean,
    onInstall: (VerifiedExtensionRelease) -> Unit,
    onDismissState: (String) -> Unit,
    onRefreshStore: (() -> Unit)? = null,
) {
    val busy = state is ExtensionInstallState.Pending ||
        state is ExtensionInstallState.Downloading ||
        state is ExtensionInstallState.Installing ||
        state is ExtensionInstallState.AwaitingConfirmation
    val terminal = state is ExtensionInstallState.Installed ||
        state is ExtensionInstallState.Cancelled ||
        state is ExtensionInstallState.Failed
    val accessibleDescription = if (state == null) {
        stringResource(
            if (update) R.string.update_extension_named else R.string.install_extension_named,
            release.displayName,
        )
    } else {
        null
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        PaperSecondaryButton(
            onClick = {
                if (busy || terminal) onDismissState(release.packageName) else onInstall(release)
            },
            contentDescription = accessibleDescription,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = PaperTheme.tokens.ink,
                    strokeWidth = 2.dp,
                )
            } else {
                PaperIcon(
                    if (terminal) PaperIconKey.CLOSE else PaperIconKey.DOWNLOAD,
                    contentDescription = null,
                )
            }
            Spacer(Modifier.size(8.dp))
            Text(
                when (state) {
                    ExtensionInstallState.Pending -> stringResource(R.string.extension_install_pending)
                    is ExtensionInstallState.Downloading -> {
                        val percentage = ((state.bytesRead * 100L) / state.totalBytes.coerceAtLeast(1L)).coerceIn(0L, 100L)
                        stringResource(R.string.extension_download_progress, percentage)
                    }
                    ExtensionInstallState.Installing -> stringResource(R.string.extension_installing)
                    ExtensionInstallState.AwaitingConfirmation -> stringResource(R.string.extension_awaiting_confirmation)
                    ExtensionInstallState.Installed -> stringResource(R.string.extension_installed)
                    ExtensionInstallState.Cancelled -> stringResource(R.string.extension_install_cancelled)
                    is ExtensionInstallState.Failed -> stringResource(R.string.dismiss)
                    null -> stringResource(if (update) R.string.update_extension else R.string.install_extension)
                },
            )
        }
    }
    if (state is ExtensionInstallState.Failed) {
        Text(
            stringResource(R.string.extension_install_failed, state.message),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = PaperTheme.tokens.danger,
            style = MaterialTheme.typography.bodySmall,
        )
        onRefreshStore?.let { refreshStore ->
            TextButton(
                onClick = {
                    onDismissState(release.packageName)
                    refreshStore()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.refresh_store))
            }
        }
    }
}
