package app.yunxia.feature.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.AppException
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.LinkFormat
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.SettingsRepository
import app.yunxia.core.data.ShareLink
import app.yunxia.core.data.ShareRequest
import app.yunxia.core.data.UiError
import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.BucketRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ShareMode { Signed, Public }

data class ShareUiState(
    val fileName: String,
    val bucketName: String,
    val folder: String = "",
    val acl: Acl? = null,
    val checkingAcl: Boolean = false,
    val mode: ShareMode = ShareMode.Signed,
    val maxExpirySeconds: Long = 604_800,
    val expirySeconds: Long = 86_400,
    val customExpiry: Boolean = false,
    val format: LinkFormat = LinkFormat.Url,
    val customDomain: String? = null,
    val useCustomDomain: Boolean = false,
    val link: ShareLink? = null,
    val loading: Boolean = true,
    val error: UiError? = null,
    val now: Long = System.currentTimeMillis(),
) {
    val publicAvailable: Boolean get() = acl == Acl.PublicRead || acl == Acl.PublicReadWrite
}

class ShareLinkViewModel(
    private val bucket: BucketRef,
    private val key: String,
    private val objects: ObjectRepository,
    settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state: MutableStateFlow<ShareUiState>
    val state: StateFlow<ShareUiState>
    private var generation: Job? = null
    private var aclCheck: Job? = null

    init {
        val s = settings.settings.value
        val max = objects.maxShareExpirySeconds()
        val expiry = initialExpiry(s.defaultShareExpiry.seconds, max)
        _state = MutableStateFlow(
            ShareUiState(
                fileName = key.substringAfterLast('/'), bucketName = bucket.name,
                folder = key.take(key.lastIndexOf('/') + 1), maxExpirySeconds = max, expirySeconds = expiry,
                customExpiry = expiry > 0 && PresetExpiries.none { it.second == expiry },
                format = s.defaultLinkFormat, customDomain = s.customDomain,
                useCustomDomain = s.customDomain != null, now = clock(),
            ),
        )
        state = _state.asStateFlow()
        // Signing works locally, even when GetObjectAcl is denied or the network is slow.
        refreshAcl()
        generate(_state.value)
    }

    fun refreshAcl() {
        if (_state.value.mode == ShareMode.Public) return
        aclCheck?.cancel()
        _state.update { it.copy(checkingAcl = true, acl = null) }
        aclCheck = viewModelScope.launch {
            val acl = try {
                objects.effectiveAcl(bucket, key)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            ensureActive()
            _state.update { it.copy(checkingAcl = false, acl = acl) }
        }
    }

    private fun generate(next: ShareUiState) {
        generation?.cancel()
        // Clear synchronously: a tap before recomposition must never copy the old format or scope.
        _state.value = next.copy(link = null, loading = true, error = null)
        generation = viewModelScope.launch {
            try {
                val link = objects.shareLink(
                    bucket, key, ShareRequest(
                        if (next.mode == ShareMode.Public) null else next.expirySeconds,
                        next.format, next.customDomain.takeIf { next.useCustomDomain },
                    ),
                )
                ensureActive()
                val seconds = next.expirySeconds.coerceAtMost(link.maxExpirySeconds)
                _state.update {
                    it.copy(
                        link = link, loading = false, now = clock(), maxExpirySeconds = link.maxExpirySeconds,
                        expirySeconds = seconds, customExpiry = next.customExpiry || PresetExpiries.none { p -> p.second == seconds },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val err = (e as? AppException)?.error
                    ?: UiError(ErrorKind.Unknown, "生成链接失败", "请检查网络和账号后重试。", retryable = true)
                _state.update { it.copy(link = null, loading = false, error = err) }
                if (next.mode == ShareMode.Public && err.kind == ErrorKind.AccessDenied) {
                    // ACL changed between opening the screen and requesting the public address.
                    _state.update { it.copy(mode = ShareMode.Signed, acl = null) }
                    refreshAcl()
                }
            }
        }
    }

    fun setMode(mode: ShareMode) {
        val s = state.value
        if (s.mode == mode || (mode == ShareMode.Public && !s.publicAvailable)) return
        generate(s.copy(mode = mode))
    }

    fun setExpiry(seconds: Long, custom: Boolean) {
        val s = state.value
        if (s.mode != ShareMode.Signed || !isExpiryAllowed(seconds, s.maxExpirySeconds)) return
        generate(s.copy(expirySeconds = seconds, customExpiry = custom))
    }

    fun setFormat(format: LinkFormat) {
        val s = state.value
        if (format != s.format) generate(s.copy(format = format))
    }

    fun setUseCustomDomain(use: Boolean) {
        val s = state.value
        if (s.customDomain != null && s.useCustomDomain != use) generate(s.copy(useCustomDomain = use))
    }

    fun retry() = generate(state.value)

    /** Revalidate on action, even if the app was left in the background across expiration. */
    fun currentLink(): ShareLink? {
        val link = state.value.link ?: return null
        if ((link.expiresAtMillis ?: Long.MAX_VALUE) > clock()) return link
        retry()
        return null
    }
}
