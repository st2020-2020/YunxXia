package app.yunxia.feature.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.AppException
import app.yunxia.core.data.BucketRepository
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ShareMode { Signed, Public }

data class ShareUiState(
    val fileName: String,
    val bucketName: String,
    val publicAvailable: Boolean = false,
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
)

class ShareLinkViewModel(
    private val bucket: BucketRef,
    private val key: String,
    private val objects: ObjectRepository,
    settings: SettingsRepository,
    buckets: BucketRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state: MutableStateFlow<ShareUiState>
    val state: StateFlow<ShareUiState>

    private data class Options(
        val mode: ShareMode, val expiry: Long, val format: LinkFormat, val domain: String?, val nonce: Int,
    )

    private val options: MutableStateFlow<Options>

    init {
        val s = settings.settings.value
        val max = objects.maxShareExpirySeconds()
        val expiry = initialExpiry(s.defaultShareExpiry.seconds, max)
        val acl = buckets.buckets.value.firstOrNull { it.ref.name == bucket.name }?.acl
        val public = acl == Acl.PublicRead || acl == Acl.PublicReadWrite
        _state = MutableStateFlow(
            ShareUiState(
                fileName = key.substringAfterLast('/'), bucketName = bucket.name,
                publicAvailable = public, maxExpirySeconds = max, expirySeconds = expiry,
                format = s.defaultLinkFormat, customDomain = s.customDomain,
                useCustomDomain = s.customDomain != null, now = clock(),
            ),
        )
        state = _state
        options = MutableStateFlow(Options(ShareMode.Signed, expiry, s.defaultLinkFormat, s.customDomain, 0))
        viewModelScope.launch {
            // The bucket list may still be loading when the screen opens.
            buckets.buckets.collect { list ->
                val a = list.firstOrNull { it.ref.name == bucket.name }?.acl
                val isPublic = a == Acl.PublicRead || a == Acl.PublicReadWrite
                _state.update { it.copy(publicAvailable = isPublic, mode = if (isPublic) it.mode else ShareMode.Signed) }
            }
        }
        viewModelScope.launch {
            options.collectLatest { generate(it) }
        }
    }

    private suspend fun generate(o: Options) {
        _state.update { it.copy(loading = true, error = null) }
        try {
            val link = objects.shareLink(
                bucket, key,
                ShareRequest(if (o.mode == ShareMode.Public) null else o.expiry, o.format, o.domain),
            )
            _state.update { it.copy(link = link, loading = false, now = clock(), maxExpirySeconds = link.maxExpirySeconds) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val err = (e as? AppException)?.error
                ?: UiError(ErrorKind.Unknown, "生成链接失败", e.message ?: "请重试", retryable = true)
            _state.update { it.copy(link = null, loading = false, error = err) }
        }
    }

    fun setMode(mode: ShareMode) {
        if (mode == ShareMode.Public && !_state.value.publicAvailable) return
        _state.update { it.copy(mode = mode) }
        options.update { it.copy(mode = mode) }
    }

    fun setExpiry(seconds: Long, custom: Boolean) {
        if (!isExpiryAllowed(seconds, _state.value.maxExpirySeconds)) return
        _state.update { it.copy(expirySeconds = seconds, customExpiry = custom) }
        options.update { it.copy(expiry = seconds) }
    }

    fun setFormat(format: LinkFormat) {
        _state.update { it.copy(format = format) }
        options.update { it.copy(format = format) }
    }

    fun setUseCustomDomain(use: Boolean) {
        val domain = _state.value.customDomain
        _state.update { it.copy(useCustomDomain = use && domain != null) }
        options.update { it.copy(domain = if (use) domain else null) }
    }

    fun retry() = options.update { it.copy(nonce = it.nonce + 1) }
}
