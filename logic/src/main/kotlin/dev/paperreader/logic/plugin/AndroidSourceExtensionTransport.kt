package dev.paperreader.logic.plugin

import android.content.ComponentName
import dev.paperreader.logic.provider.ProviderTrustIssue
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.os.IBinder
import dev.paperreader.extensions.api.ExtensionFailure
import dev.paperreader.extensions.api.IPaperSourceCallback
import dev.paperreader.extensions.api.IPaperReadableDocumentCallback
import dev.paperreader.extensions.api.IPaperSourceService
import dev.paperreader.extensions.api.PaperExtensionContract
import dev.paperreader.extensions.api.SourceExtensionDescriptor
import dev.paperreader.extensions.api.SourceCapability
import dev.paperreader.extensions.api.SourceIdentifierType
import dev.paperreader.extensions.api.SourceRole
import dev.paperreader.extensions.api.SourceSearchSort
import dev.paperreader.extensions.api.SourceGetPaperRequest
import dev.paperreader.extensions.api.SourcePaperRecord
import dev.paperreader.extensions.api.SourcePaperResponse
import dev.paperreader.extensions.api.SourceSearchPage
import dev.paperreader.extensions.api.SourceSearchRequest
import dev.paperreader.extensions.api.SourceRelatedPapersRequest
import dev.paperreader.extensions.api.SourceGetReadableDocumentRequest
import dev.paperreader.extensions.api.SourceReadableDocumentChunk
import dev.paperreader.extensions.api.SourceReadableDocumentMetadata
import java.util.concurrent.atomic.AtomicBoolean
import java.net.URI
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class TrustedSourceExtension(
    val packageName: String,
    val serviceClassName: String,
    val versionCode: Long,
    val signerSha256: String,
    val providerId: String,
    val displayName: String,
    val minimumRequestIntervalMillis: Long,
    val capabilities: Set<SourceCapability> = setOf(SourceCapability.SEARCH, SourceCapability.DETAILS),
    val roles: Set<SourceRole> = setOf(SourceRole.CONTENT_SOURCE),
    val identifierLookupTypes: Set<SourceIdentifierType> = SourceIdentifierType.entries.toSet(),
    val supportedSorts: Set<SourceSearchSort> = SourceSearchSort.entries.toSet(),
    val versionName: String? = null,
    val installUrl: String? = null,
    val apkSha256: String? = null,
    val apkSizeBytes: Long? = null,
    val minimumVersionCode: Long = versionCode,
) {
    init {
        require(packageName.contains('.'))
        require(serviceClassName.startsWith("$packageName."))
        require(versionCode > 0)
        require(normalizeFingerprint(signerSha256).length == 64)
        SourceExtensionDescriptor(
            packageName = packageName,
            providerId = providerId,
            displayName = displayName,
            minimumRequestIntervalMillis = minimumRequestIntervalMillis,
            capabilities = capabilities,
            roles = roles,
            identifierLookupTypes = identifierLookupTypes,
            supportedSorts = supportedSorts,
        )
        require(versionName == null || versionName.isNotBlank())
        installUrl?.let { rawUrl ->
            val uri = URI(rawUrl)
            require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.fragment == null)
        }
        require((apkSha256 == null) == (apkSizeBytes == null))
        apkSha256?.let { require(it.matches(Regex("[0-9a-fA-F]{64}"))) }
        apkSizeBytes?.let { require(it in 1..100L * 1024L * 1024L) }
        require(minimumVersionCode in 1..versionCode)
    }

    internal fun descriptor() = SourceExtensionDescriptor(
        packageName = packageName,
        providerId = providerId,
        displayName = displayName,
        minimumRequestIntervalMillis = minimumRequestIntervalMillis,
        capabilities = capabilities,
        roles = roles,
        identifierLookupTypes = identifierLookupTypes,
        supportedSorts = supportedSorts,
    )
}

internal class AndroidSourceExtensionTransport(
    context: Context,
    override val descriptor: SourceExtensionDescriptor,
    private val trustedRelease: TrustedSourceExtension,
    private val timeoutMillis: Long = DEFAULT_REQUEST_TIMEOUT_MILLIS,
) : SourceExtensionTransport {
    private val applicationContext = context.applicationContext
    private val component = ComponentName(trustedRelease.packageName, trustedRelease.serviceClassName)
    private val bindings = IdleBindingCache<BoundSourceService>(
        idleMillis = BINDING_IDLE_MILLIS,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        isUsable = { it.service.asBinder().isBinderAlive },
        close = BoundSourceService::close,
    )

    init {
        require(descriptor == trustedRelease.descriptor())
        require(timeoutMillis in 1_000..60_000)
    }

    override suspend fun search(request: SourceSearchRequest): SourceSearchPage =
        execute(request.requestId, SourceSearchPage::fromBundle) { service, callback ->
            service.search(request.toBundle(), callback)
        }.also { response ->
            if (response.requestId != request.requestId) {
                throw SourceExtensionProtocolException("Mismatched source response request ID")
            }
        }

    override suspend fun getPaper(request: SourceGetPaperRequest): SourcePaperRecord? =
        execute(request.requestId, SourcePaperResponse::fromBundle) { service, callback ->
            service.getPaper(request.toBundle(), callback)
        }.also { response ->
            if (response.requestId != request.requestId) {
                throw SourceExtensionProtocolException("Mismatched source response request ID")
            }
        }.record

    override suspend fun getRelatedPapers(request: SourceRelatedPapersRequest): SourceSearchPage =
        execute(request.requestId, SourceSearchPage::fromBundle) { service, callback ->
            service.getRelatedPapers(request.toBundle(), callback)
        }.also { response ->
            if (response.requestId != request.requestId) {
                throw SourceExtensionProtocolException("Mismatched source response request ID")
            }
        }

    override suspend fun getReadableDocument(request: SourceGetReadableDocumentRequest): RemoteReadableDocument =
        withSourceRequestTimeout(timeoutMillis) {
            withVerifiedService { service -> awaitReadableResponse(request, service) }
        }

    suspend fun verifyRemoteDescriptor() = withSourceRequestTimeout(timeoutMillis) {
        withVerifiedService { }
    }

    private suspend fun <T> execute(
        requestId: String,
        decode: (Bundle) -> T,
        invoke: (IPaperSourceService, IPaperSourceCallback) -> Unit,
    ): T = withSourceRequestTimeout(timeoutMillis) {
        withVerifiedService { service -> awaitResponse(requestId, service, decode, invoke) }
    }

    private suspend fun <T> withVerifiedService(block: suspend (IPaperSourceService) -> T): T {
        withContext(Dispatchers.IO) { verifyInstalledPackage() }
        return bindings.use(open = ::bindVerified) { bound ->
            withContext(Dispatchers.IO) { block(bound.service) }
        }
    }

    private suspend fun bindVerified(): BoundSourceService {
        val bound = bind()
        try {
            withContext(Dispatchers.IO) { requireMatchingDescriptor(bound.service) }
        } catch (error: Throwable) {
            bound.close()
            throw error
        }
        return bound
    }

    private fun requireMatchingDescriptor(service: IPaperSourceService) {
        val remoteDescriptor = runCatching {
            SourceExtensionDescriptor.fromBundle(service.descriptor)
        }.getOrElse { throw SourceExtensionProtocolException("Source rejected host preflight", it, ProviderTrustIssue.HOST_REJECTED) }
        if (remoteDescriptor != descriptor) {
            throw SourceExtensionProtocolException("Source descriptor does not match the trusted index", trustIssue = ProviderTrustIssue.DESCRIPTOR_MISMATCH)
        }
    }

    private suspend fun <T> awaitResponse(
        requestId: String,
        service: IPaperSourceService,
        decode: (Bundle) -> T,
        invoke: (IPaperSourceService, IPaperSourceCallback) -> Unit,
    ): T = suspendCancellableCoroutine { continuation ->
        val settled = AtomicBoolean(false)
        fun resumeSuccess(value: T) {
            if (settled.compareAndSet(false, true) && continuation.isActive) {
                continuation.resume(value)
            }
        }
        fun resumeFailure(error: Throwable) {
            if (settled.compareAndSet(false, true) && continuation.isActive) {
                continuation.resumeWithException(error)
            }
        }
        val callback = object : IPaperSourceCallback.Stub() {
            override fun onSuccess(response: Bundle) {
                if (settled.get() || !continuation.isActive) return
                runCatching { decode(response) }
                    .onSuccess(::resumeSuccess)
                    .onFailure { resumeFailure(SourceExtensionProtocolException("Invalid source response", it)) }
            }

            override fun onFailure(failure: Bundle) {
                if (settled.get() || !continuation.isActive) return
                runCatching { ExtensionFailure.fromBundle(failure) }
                    .onSuccess { decoded ->
                        if (decoded.requestId == requestId) {
                            resumeFailure(SourceExtensionRequestException(decoded))
                        } else {
                            resumeFailure(SourceExtensionProtocolException("Mismatched failure request ID"))
                        }
                    }
                    .onFailure { resumeFailure(SourceExtensionProtocolException("Invalid source failure", it)) }
            }
        }
        continuation.invokeOnCancellation {
            settled.set(true)
            runCatching { service.cancel(requestId) }
        }
        try {
            invoke(service, callback)
        } catch (cancelled: CancellationException) {
            settled.set(true)
            throw cancelled
        } catch (error: Exception) {
            resumeFailure(error)
        }
    }

    private suspend fun awaitReadableResponse(
        request: SourceGetReadableDocumentRequest,
        service: IPaperSourceService,
    ): RemoteReadableDocument = suspendCancellableCoroutine { continuation ->
        val lock = Any()
        val settled = AtomicBoolean(false)
        val chunks = sortedMapOf<Int, ByteArray>()
        var totalBytes = 0L
        fun finishSuccess(document: RemoteReadableDocument) {
            synchronized(lock) {
                if (settled.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(document)
                }
            }
        }
        fun finishFailure(error: Throwable) {
            synchronized(lock) {
                if (settled.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resumeWithException(error)
                }
            }
        }
        val callback = object : IPaperReadableDocumentCallback.Stub() {
            override fun onChunk(chunk: Bundle) {
                if (settled.get() || !continuation.isActive) return
                val decoded = runCatching { SourceReadableDocumentChunk.fromBundle(chunk) }
                    .getOrElse {
                        finishFailure(SourceExtensionProtocolException("Invalid readable document chunk", it))
                        return
                    }
                synchronized(lock) {
                    if (settled.get() || !continuation.isActive) return
                    if (decoded.requestId != request.requestId || chunks.containsKey(decoded.sequence)) {
                        if (settled.compareAndSet(false, true) && continuation.isActive) {
                            continuation.resumeWithException(
                                SourceExtensionProtocolException("Invalid readable document chunk sequence"),
                            )
                        }
                        return
                    }
                    totalBytes += decoded.bytes.size
                    if (totalBytes > PaperExtensionContract.MAX_READABLE_DOCUMENT_BYTES) {
                        if (settled.compareAndSet(false, true) && continuation.isActive) {
                            continuation.resumeWithException(
                                SourceExtensionProtocolException("Readable document is too large"),
                            )
                        }
                        return
                    }
                    chunks[decoded.sequence] = decoded.bytes
                }
            }

            override fun onComplete(metadata: Bundle) {
                if (settled.get() || !continuation.isActive) return
                runCatching {
                    val decoded = SourceReadableDocumentMetadata.fromBundle(metadata)
                    require(decoded.requestId == request.requestId) {
                        "Mismatched readable document metadata request ID"
                    }
                    val output = synchronized(lock) {
                        val buffer = ByteArray(totalBytes.toInt())
                        var offset = 0
                        chunks.entries.forEachIndexed { expectedSequence, (sequence, bytes) ->
                            require(sequence == expectedSequence) { "Readable document chunks are not contiguous" }
                            bytes.copyInto(buffer, destinationOffset = offset)
                            offset += bytes.size
                        }
                        buffer
                    }
                    require(output.isNotEmpty()) { "Readable document is empty" }
                    RemoteReadableDocument(decoded, output)
                }
                    .onSuccess(::finishSuccess)
                    .onFailure { finishFailure(SourceExtensionProtocolException("Invalid readable document", it)) }
            }

            override fun onFailure(failure: Bundle) {
                if (settled.get() || !continuation.isActive) return
                runCatching { ExtensionFailure.fromBundle(failure) }
                    .onSuccess { decoded ->
                        if (decoded.requestId == request.requestId) {
                            finishFailure(SourceExtensionRequestException(decoded))
                        } else {
                            finishFailure(SourceExtensionProtocolException("Mismatched failure request ID"))
                        }
                    }
                    .onFailure { finishFailure(SourceExtensionProtocolException("Invalid source failure", it)) }
            }
        }
        continuation.invokeOnCancellation {
            settled.set(true)
            runCatching { service.cancel(request.requestId) }
        }
        try {
            service.getReadableDocument(request.toBundle(), callback)
        } catch (cancelled: CancellationException) {
            settled.set(true)
            throw cancelled
        } catch (error: Exception) {
            finishFailure(error)
        }
    }

    private suspend fun bind(): BoundSourceService = suspendCancellableCoroutine { continuation ->
        lateinit var connection: ServiceConnection
        val state = SourceConnectionState<BoundSourceService>(
            unbind = { applicationContext.unbindService(connection) },
            onLost = bindings::invalidate,
            settle = { result ->
                continuation.isActive.also { active ->
                    if (active) continuation.resumeWith(result)
                }
            },
        )
        connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                state.connected(IPaperSourceService.Stub.asInterface(binder)?.let { BoundSourceService(it, state::close) })
            }

            override fun onServiceDisconnected(name: ComponentName) = state.disconnected()

            override fun onBindingDied(name: ComponentName) = state.died()

            override fun onNullBinding(name: ComponentName) {
                state.fail(SourceExtensionProtocolException("Source returned a null binding"))
            }
        }
        continuation.invokeOnCancellation { state.cancel() }
        val intent = Intent(PaperExtensionContract.SOURCE_SERVICE_ACTION).setComponent(component)
        val bindFlags = Context.BIND_AUTO_CREATE or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Context.BIND_INCLUDE_CAPABILITIES
        } else {
            0
        }
        val didBind = runCatching {
            applicationContext.bindService(intent, connection, bindFlags)
        }.getOrDefault(false)
        if (!didBind) {
            state.fail(SourceExtensionProtocolException("Unable to bind source extension"))
        }
    }

    internal fun verifyInstalledPackage(): Long {
        val packageManager = applicationContext.packageManager
        val packageInfo = packageManager.getPackageInfo(
            trustedRelease.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES,
        )
        val fingerprint = normalizeFingerprint(trustedRelease.signerSha256)
        if (!packageManager.hasSigningCertificate(
                trustedRelease.packageName,
                fingerprint.hexToByteArray(),
                PackageManager.CERT_INPUT_SHA256,
            )) throw SourceTrustValidationException(ProviderTrustIssue.SIGNER_MISMATCH, "Installed source signer does not match the trusted index")
        val serviceInfo = packageManager.getServiceInfo(component, PackageManager.GET_META_DATA)
        if (!serviceInfo.enabled || !serviceInfo.exported) throw SourceTrustValidationException(
            ProviderTrustIssue.INVALID_SERVICE, "Source service is not bindable")
        if (serviceInfo.applicationInfo?.uid == applicationContext.applicationInfo.uid) throw SourceTrustValidationException(
            ProviderTrustIssue.INVALID_SERVICE, "Source extension must run under a separate UID")
        if (serviceInfo.metaData?.getInt(PaperExtensionContract.META_API_VERSION, -1) != PaperExtensionContract.API_VERSION) {
            throw SourceTrustValidationException(ProviderTrustIssue.INCOMPATIBLE_API, "Source service API version is incompatible")
        }
        if (serviceInfo.metaData?.getString(PaperExtensionContract.META_EXTENSION_KIND) != PaperExtensionContract.EXTENSION_KIND_SOURCE) {
            throw SourceTrustValidationException(ProviderTrustIssue.INVALID_SERVICE, "Source service kind is invalid")
        }
        requireTrustedSourceVersion(
            installedVersionCode = packageInfo.longVersionCode,
            minimumVersionCode = trustedRelease.minimumVersionCode,
            maximumVersionCode = trustedRelease.versionCode,
        )
        return packageInfo.longVersionCode
    }

    private class BoundSourceService(
        val service: IPaperSourceService,
        private val closeAction: () -> Unit,
    ) : AutoCloseable {
        override fun close() = closeAction()
    }
}

private const val DEFAULT_REQUEST_TIMEOUT_MILLIS = 35_000L
private const val BINDING_IDLE_MILLIS = 30_000L

internal class InstalledSourceVersionOutOfRangeException(
    val installedVersionCode: Long,
    val minimumVersionCode: Long,
    val maximumVersionCode: Long,
) : IllegalArgumentException("Installed source version is outside the trusted release range") {
    val updateCanRemediate: Boolean = installedVersionCode < minimumVersionCode
}

internal fun requireTrustedSourceVersion(
    installedVersionCode: Long,
    minimumVersionCode: Long,
    maximumVersionCode: Long,
) {
    if (installedVersionCode !in minimumVersionCode..maximumVersionCode) {
        throw InstalledSourceVersionOutOfRangeException(installedVersionCode, minimumVersionCode, maximumVersionCode)
    }
}

internal class SourceTrustValidationException(val issue: ProviderTrustIssue, message: String) : IllegalArgumentException(message)

internal class SourceExtensionProtocolException(
    message: String,
    cause: Throwable? = null,
    val trustIssue: ProviderTrustIssue? = null,
) : Exception(message, cause)

internal suspend fun <T> withSourceRequestTimeout(timeoutMillis: Long, block: suspend CoroutineScope.() -> T): T {
    val completed = withTimeoutOrNull(timeoutMillis) { Result.success(block()) }
        ?: throw SourceExtensionProtocolException("Source request timed out")
    return completed.getOrThrow()
}

private fun String.hexToByteArray(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
