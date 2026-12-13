package dev.paperreader.app.extensions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.logic.plugin.ExtensionReleaseKind
import dev.paperreader.logic.plugin.VerifiedExtensionRelease
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CancellationException

internal class UserInstallCancellationException : CancellationException("Extension installation cancelled")

class ExtensionInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val application = context.applicationContext as? PaperReaderApplication ?: return
        application.extensionInstaller.handleInstallerStatus(intent)
    }
}

class ExtensionPackageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            !shouldHandlePackageChangeBroadcast(
                action = intent.action,
                replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false),
            )
        ) {
            return
        }
        val application = context.applicationContext as? PaperReaderApplication ?: return
        application.extensionInstaller.handlePackageChanged(
            packageName = intent.data?.schemeSpecificPart,
            installed = intent.action != Intent.ACTION_PACKAGE_REMOVED,
        )
    }
}

internal fun shouldHandlePackageChangeBroadcast(action: String?, replacing: Boolean): Boolean =
    !(action == Intent.ACTION_PACKAGE_REMOVED && replacing)

internal fun verifyDownloadedApk(file: File, expectedHash: String, expectedSize: Long) {
    require(file.length() == expectedSize) { "Downloaded APK size does not match the signed registry" }
    require(sha256(file).equals(expectedHash, ignoreCase = true)) {
        "Downloaded APK SHA-256 does not match the signed registry"
    }
}

private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().toHex()
}

internal fun ByteArray.toHex(): String = joinToString("") { byte -> "%02x".format(byte) }

internal data class InstallRequest(
    val kind: ExtensionReleaseKind,
    val packageName: String,
    val versionCode: Long,
    val serviceClassName: String,
    val signerSha256: String,
    val installUrl: String,
    val apkSha256: String,
    val apkSizeBytes: Long,
)

internal data class ActiveInstallSession(
    val sessionId: Int,
    val versionCode: Long,
) {
    fun encode(): String = "$sessionId:$versionCode"

    companion object {
        fun decode(value: String): ActiveInstallSession? {
            val parts = value.split(':', limit = 2)
            val sessionId = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val versionCode = parts.getOrNull(1)?.toLongOrNull() ?: return null
            return ActiveInstallSession(sessionId, versionCode).takeIf { sessionId >= 0 && versionCode > 0 }
        }
    }
}

internal fun VerifiedExtensionRelease.installRequest(): InstallRequest {
    require(compatible) { "This extension is not compatible with PaperReader" }
    require(packageName.matches(EXTENSION_PACKAGE_REGEX)) { "The signed extension package name is invalid" }
    require(serviceClassName.startsWith("$packageName.")) { "The signed extension service is invalid" }
    require(versionCode > 0) { "The signed extension version is invalid" }
    require(signerSha256.matches(SHA256_REGEX)) { "The signed extension fingerprint is invalid" }
    require(apkSha256?.matches(SHA256_REGEX) == true) { "The signed release has no valid APK SHA-256" }
    require(apkSizeBytes != null && apkSizeBytes in 1..MAX_APK_BYTES) {
        "The signed release has no valid APK byte size"
    }
    when (kind) {
        ExtensionReleaseKind.SOURCE -> require(providerId != null) { "The source provider ID is missing" }
        ExtensionReleaseKind.THEME -> require(themeIds.isNotEmpty()) { "The theme IDs are missing" }
    }
    return InstallRequest(
        kind = kind,
        packageName = packageName,
        versionCode = versionCode,
        serviceClassName = serviceClassName,
        signerSha256 = signerSha256,
        installUrl = installUrl,
        apkSha256 = requireNotNull(apkSha256),
        apkSizeBytes = requireNotNull(apkSizeBytes),
    )
}

internal fun isCurrentInstallSession(active: Int?, callback: Int, platform: Int): Boolean =
    active != null && active == callback && active == platform

internal fun recoveredInstallState(installedVersionCode: Long?, expectedVersionCode: Long): ExtensionInstallState =
    if (installedVersionCode != null && installedVersionCode >= expectedVersionCode) {
        ExtensionInstallState.Installed
    } else {
        ExtensionInstallState.Failed("The previous Android install session ended before completion")
    }

internal const val ACTION_INSTALL_STATUS = "dev.paperreader.app.action.EXTENSION_INSTALL_STATUS"
internal const val EXTRA_PACKAGE_NAME = "extension_package"
internal const val EXTRA_INSTALL_SESSION_ID = "extension_install_session"
internal const val INVALID_SESSION_ID = -1
internal const val SESSION_PREFERENCES = "extension-install-sessions"
internal const val MAX_APK_BYTES = 100L * 1024L * 1024L
private const val DOWNLOAD_BUFFER_BYTES = 32 * 1024
internal val EXTENSION_PACKAGE_REGEX = Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")
internal val SHA256_REGEX = Regex("[0-9a-fA-F]{64}")
