package app.yunxia.core.data.internal.account

import android.content.Context
import app.yunxia.core.data.Account
import app.yunxia.core.data.AccountInput
import app.yunxia.core.data.AccountRepository
import app.yunxia.core.data.AppException
import app.yunxia.core.data.ConnectionTestResult
import app.yunxia.core.data.CredentialType
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.UiError
import app.yunxia.core.data.internal.error.ErrorContext
import app.yunxia.core.data.internal.error.ErrorMapper
import app.yunxia.core.data.internal.error.appError
import app.yunxia.core.data.internal.error.mapErrors
import app.yunxia.core.data.internal.store.AppJson
import app.yunxia.core.data.internal.store.BucketRefDto
import app.yunxia.core.data.internal.store.PrefsStore
import app.yunxia.core.data.internal.store.toDto
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode
import app.yunxia.core.oss.OssClientOptions
import app.yunxia.core.oss.OssCredentials
import app.yunxia.core.oss.OssCredentialsProvider
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import app.yunxia.core.oss.OssGateway
import app.yunxia.core.oss.OssGateways
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.abs

@Serializable
internal data class AccountRecord(
    val id: String,
    val name: String,
    val type: CredentialType,
    val accessKeyIdMasked: String,
    val manualBuckets: List<BucketRefDto>? = null,
    val endpointMode: EndpointMode = EndpointMode.Public,
    val stsExpiresAtMillis: Long? = null,
    val colorIndex: Int = 0,
    val createdAtMillis: Long = 0,
    /** [SecretVault] ciphertext of [SecretPayload]. */
    val secrets: String,
    /** Bumped on every credential/config change so gateways get recreated. */
    val generation: Long = 0,
) {
    fun toModel() = Account(
        id, name, type, accessKeyIdMasked, manualBuckets?.map { it.toModel() }, endpointMode,
        stsExpiresAtMillis, colorIndex, createdAtMillis,
    )
}

@Serializable
internal data class AccountsDoc(val accounts: List<AccountRecord> = emptyList(), val currentId: String? = null)

@Serializable
internal data class SecretPayload(val accessKeyId: String, val accessKeySecret: String, val securityToken: String? = null)

/** The current account with the generation of its credentials, for collaborators that cache per account. */
internal data class Session(val record: AccountRecord) {
    val accountId get() = record.id
    val account get() = record.toModel()
}

internal class AccountRepositoryImpl(
    private val context: Context,
    private val store: PrefsStore,
    private val vault: SecretVault,
) : AccountRepository {

    private val mutex = Mutex()
    private var doc: AccountsDoc = decode(store.initial[PrefsStore.ACCOUNTS])

    val pool = GatewayPool { record -> createGateway(record) }

    private val _accounts = MutableStateFlow(doc.accounts.map { it.toModel() })
    private val _current = MutableStateFlow(doc.currentRecord()?.toModel())
    private val _session = MutableStateFlow(doc.currentRecord()?.let { Session(it) })

    override val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()
    override val current: StateFlow<Account?> = _current.asStateFlow()
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** Invoked after an account was removed (cache cleanup in other repositories). */
    var onRemoved: (String) -> Unit = {}
    /** Invalidate the previous account's visible data before exposing a new current account. */
    var onSessionChanging: (Session?) -> Unit = {}

    init {
        pool.sync(doc.accounts, doc.currentId)
    }

    fun record(id: String): AccountRecord? = doc.accounts.firstOrNull { it.id == id }

    // ---------- AccountRepository ----------

    override suspend fun testConnection(input: AccountInput): ConnectionTestResult {
        val creds = input.credentials()
        if (creds.accessKeyId.isEmpty() || creds.accessKeySecret.isEmpty()) {
            return ConnectionTestResult(
                ok = false,
                error = UiError(ErrorKind.InvalidCredentials, "请填写 AccessKey", "AccessKey ID 和 AccessKey Secret 都不能为空。"),
            )
        }
        val manual = input.manualBuckets?.map { BucketRef(it.name.trim(), it.region.trim().removePrefix("oss-")) }
            ?.filter { it.name.isNotEmpty() }
        var gateway: OssGateway? = null
        var ctx = ErrorContext(action = "oss:ListBuckets")
        return try {
            val gw = OssGateways.create(context, { creds }, options(input.endpointMode, manual))
            gateway = gw
            val result = if (!manual.isNullOrEmpty()) {
                val refs = manual.map { ref ->
                    ctx = ErrorContext(bucket = ref.name, action = "oss:GetBucketLocation")
                    if (ref.region.isEmpty()) ref.copy(region = gw.getBucketRegion(ref.name)) else ref
                }
                var listError: UiError? = null
                for (ref in refs) {
                    ctx = ErrorContext(bucket = ref.name, action = "oss:ListObjects")
                    try {
                        gw.listObjects(ref, "", "/", null, 1)
                    } catch (e: OssException) {
                        if (e.kind != OssErrorKind.AccessDenied || e.endpointRegionHint != null) throw e
                        if (listError == null) listError = ErrorMapper.map(e, ctx)
                    }
                }
                ConnectionTestResult(
                    ok = true, bucketCount = refs.size, regionCount = refs.map { it.region }.distinct().size,
                    canListBuckets = false, canReadObjects = listError == null,
                    testedBucket = refs.singleOrNull(), listError = listError,
                )
            } else {
                val buckets = gw.listBuckets()
                val first = buckets.firstOrNull()?.ref
                var listError: UiError? = null
                if (first != null) {
                    ctx = ErrorContext(bucket = first.name, action = "oss:ListObjects")
                    try {
                        gw.listObjects(first, "", "/", null, 1)
                    } catch (e: OssException) {
                        if (e.kind != OssErrorKind.AccessDenied || e.endpointRegionHint != null) throw e
                        listError = ErrorMapper.map(e, ctx)
                    }
                }
                ConnectionTestResult(
                    ok = true, bucketCount = buckets.size, regionCount = buckets.map { it.region }.distinct().size,
                    canListBuckets = true, canReadObjects = first != null && listError == null,
                    testedBucket = first, listError = listError,
                )
            }
            result.copy(clockSkewSeconds = skewSeconds(gw))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            ConnectionTestResult(
                ok = false,
                clockSkewSeconds = gateway?.let { skewSeconds(it) } ?: 0,
                error = ErrorMapper.map(t, ctx),
                regionHint = (t as? OssException)?.endpointRegionHint,
            )
        } finally {
            gateway?.let { runCatching { it.close() } }
        }
    }

    override suspend fun testConnection(id: String, input: AccountInput): ConnectionTestResult {
        val old = record(id) ?: return testConnection(input)
        val merged = try {
            withContext(Dispatchers.Default) { mergeSecrets(old, input) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppException) {
            return ConnectionTestResult(ok = false, error = e.error)
        }
        return testConnection(
            input.copy(
                accessKeyId = merged.accessKeyId,
                accessKeySecret = merged.accessKeySecret,
                securityToken = merged.securityToken,
            ),
        )
    }

    override suspend fun add(input: AccountInput): Account = mutex.withLock {
        mapErrors(ErrorContext()) {
            val creds = input.credentials()
            if (creds.accessKeyId.isEmpty() || creds.accessKeySecret.isEmpty()) {
                throw appError(ErrorKind.InvalidCredentials, "请填写 AccessKey", "AccessKey ID 和 AccessKey Secret 都不能为空。")
            }
            val manual = resolveManualBuckets(input, creds)
            val now = System.currentTimeMillis()
            val last = doc.accounts.maxByOrNull { it.createdAtMillis }
            val record = AccountRecord(
                id = UUID.randomUUID().toString(),
                name = input.name.trim().ifEmpty { defaultName(manual) },
                type = if (creds.securityToken != null) CredentialType.Sts else CredentialType.AccessKey,
                accessKeyIdMasked = maskAccessKeyId(creds.accessKeyId),
                manualBuckets = manual?.map { it.toDto() },
                endpointMode = input.endpointMode,
                stsExpiresAtMillis = if (creds.securityToken != null) input.stsExpiresAtMillis else null,
                colorIndex = last?.let { (it.colorIndex + 1) % COLOR_COUNT } ?: 0,
                createdAtMillis = now,
                secrets = encryptSecrets(creds),
            )
            commit(doc.copy(accounts = doc.accounts + record, currentId = record.id))
            record.toModel()
        }
    }

    override suspend fun update(id: String, input: AccountInput): Account = mutex.withLock {
        mapErrors(ErrorContext()) {
            val old = record(id) ?: throw appError(ErrorKind.NotFound, "账号不存在", "这个账号可能已被删除。")
            val merged = mergeSecrets(old, input)
            val newId = merged.accessKeyId
            val newSecret = merged.accessKeySecret
            val token = merged.securityToken
            val inputToken = input.securityToken
            val keptToken = inputToken != null && inputToken.isBlank()
            val creds = OssCredentials(newId, newSecret, token)
            val manual = if (input.manualBuckets != null) resolveManualBuckets(input, creds) else null
            val updated = old.copy(
                name = input.name.trim().ifEmpty { old.name },
                type = if (token != null) CredentialType.Sts else CredentialType.AccessKey,
                accessKeyIdMasked = maskAccessKeyId(newId),
                manualBuckets = manual?.map { it.toDto() },
                endpointMode = input.endpointMode,
                stsExpiresAtMillis = when {
                    token == null -> null
                    keptToken -> input.stsExpiresAtMillis ?: old.stsExpiresAtMillis
                    else -> input.stsExpiresAtMillis
                },
                secrets = encryptSecrets(SecretPayload(newId, newSecret, token)),
                generation = old.generation + 1,
            )
            commit(doc.copy(accounts = doc.accounts.map { if (it.id == id) updated else it }))
            updated.toModel()
        }
    }

    override suspend fun remove(id: String) {
        mutex.withLock {
            if (record(id) == null) return
            val remaining = doc.accounts.filterNot { it.id == id }
            val nextCurrent = if (doc.currentId == id) remaining.firstOrNull()?.id else doc.currentId
            commit(AccountsDoc(remaining, nextCurrent))
        }
        runCatching { onRemoved(id) }
    }

    override suspend fun switchTo(id: String) {
        mutex.withLock {
            if (record(id) == null) throw appError(ErrorKind.NotFound, "账号不存在", "这个账号可能已被删除。")
            if (doc.currentId == id) return
            commit(doc.copy(currentId = id))
        }
    }

    // ---------- internals ----------

    /**
     * Secrets an edit of [old] would store: blank ID/Secret keep the stored value; securityToken
     * null → AccessKey account, blank → keep the stored token, otherwise the new token.
     */
    private fun mergeSecrets(old: AccountRecord, input: AccountInput): SecretPayload {
        val oldSecrets = decryptSecrets(old)
        val inputToken = input.securityToken
        return SecretPayload(
            accessKeyId = input.accessKeyId.trim().ifEmpty { oldSecrets.accessKeyId },
            accessKeySecret = input.accessKeySecret.trim().ifEmpty { oldSecrets.accessKeySecret },
            securityToken = when {
                inputToken == null -> null
                inputToken.isBlank() -> oldSecrets.securityToken
                else -> inputToken.trim()
            },
        )
    }

    /** STS remaining lifetime of an account, or null when it has no known expiry. */
    fun stsRemainingMillis(record: AccountRecord?, now: Long = System.currentTimeMillis()): Long? =
        record?.stsExpiresAtMillis?.takeIf { record.type == CredentialType.Sts }?.let { it - now }

    private suspend fun commit(next: AccountsDoc) {
        val json = AppJson.encodeToString(AccountsDoc.serializer(), next)
        val removed = doc.accounts.map { it.id } - next.accounts.map { it.id }.toSet()
        store.edit { prefs ->
            prefs[PrefsStore.ACCOUNTS] = json
            removed.forEach {
                prefs.remove(PrefsStore.historyKey(it))
                prefs.remove(PrefsStore.favoritesKey(it))
            }
        }
        doc = next
        pool.sync(next.accounts, next.currentId)
        val cur = next.currentRecord()
        if (_session.value?.record != cur) {
            val nextSession = cur?.let { Session(it) }
            onSessionChanging(nextSession)
            _session.value = nextSession
        }
        _accounts.value = next.accounts.map { it.toModel() }
        _current.value = cur?.toModel()
    }

    private suspend fun resolveManualBuckets(input: AccountInput, creds: OssCredentials): List<BucketRef>? {
        val manual = input.manualBuckets?.map { BucketRef(it.name.trim(), it.region.trim().removePrefix("oss-")) }
            ?.filter { it.name.isNotEmpty() }
        if (manual.isNullOrEmpty()) return null
        if (manual.all { it.region.isNotEmpty() }) return manual
        val gw = OssGateways.create(context, { creds }, options(input.endpointMode, manual))
        return try {
            manual.map { ref ->
                if (ref.region.isNotEmpty()) ref
                else mapErrors(ErrorContext(bucket = ref.name, action = "oss:GetBucketLocation")) {
                    ref.copy(region = gw.getBucketRegion(ref.name))
                }
            }
        } finally {
            runCatching { gw.close() }
        }
    }

    private fun createGateway(record: AccountRecord): OssGateway {
        val provider = object : OssCredentialsProvider {
            @Volatile private var cached: OssCredentials? = null
            override fun current(): OssCredentials = cached ?: synchronized(this) {
                cached ?: decryptSecrets(record).let {
                    OssCredentials(it.accessKeyId, it.accessKeySecret, it.securityToken, record.stsExpiresAtMillis)
                }.also { cached = it }
            }
        }
        return OssGateways.create(context, provider, options(record.endpointMode, record.manualBuckets?.map { it.toModel() }))
    }

    private fun options(mode: EndpointMode, manual: List<BucketRef>?) = OssClientOptions(
        endpointMode = mode,
        defaultRegion = manual?.firstOrNull { it.region.isNotEmpty() }?.region ?: OssClientOptions().defaultRegion,
    )

    private suspend fun encryptSecrets(creds: OssCredentials) =
        encryptSecrets(SecretPayload(creds.accessKeyId, creds.accessKeySecret, creds.securityToken))

    private suspend fun encryptSecrets(payload: SecretPayload): String = withContext(Dispatchers.Default) {
        vault.encrypt(AppJson.encodeToString(SecretPayload.serializer(), payload).encodeToByteArray())
    }

    private fun decryptSecrets(record: AccountRecord): SecretPayload = try {
        AppJson.decodeFromString(SecretPayload.serializer(), vault.decrypt(record.secrets).decodeToString())
    } catch (t: Throwable) {
        throw appError(
            ErrorKind.CredentialsExpired, "无法读取保存的密钥",
            "本机加密存储的 AccessKey 无法解密（可能是系统安全设置变化）。请在「账号管理」中重新输入 AccessKey。",
        )
    }

    private fun AccountInput.credentials() = OssCredentials(
        accessKeyId = accessKeyId.trim(),
        accessKeySecret = accessKeySecret.trim(),
        securityToken = securityToken?.trim()?.takeIf { it.isNotEmpty() },
        expiresAtMillis = stsExpiresAtMillis,
    )

    private fun defaultName(manual: List<BucketRef>?): String =
        manual?.firstOrNull()?.name ?: "阿里云账号 ${doc.accounts.size + 1}"

    private fun skewSeconds(gw: OssGateway): Long {
        // clockOffsetMillis = server - device; the UI wants device - server.
        val s = -gw.clockOffsetMillis / 1000
        return if (abs(s) < 1) 0 else s
    }

    private fun AccountsDoc.currentRecord() = accounts.firstOrNull { it.id == currentId }

    companion object {
        const val COLOR_COUNT = 6

        private fun decode(json: String?): AccountsDoc = json?.let {
            runCatching { AppJson.decodeFromString(AccountsDoc.serializer(), it) }.getOrNull()
        }?.let { d ->
            // Repair a dangling current id.
            if (d.accounts.none { it.id == d.currentId }) d.copy(currentId = d.accounts.firstOrNull()?.id) else d
        } ?: AccountsDoc()

        /** "LTAI5tAbCdEfGhKp3" → "LTAI5t••••Kp3". */
        fun maskAccessKeyId(id: String): String {
            val t = id.trim()
            return when {
                t.length >= 10 -> t.take(6) + "••••" + t.takeLast(3)
                t.length >= 4 -> t.take(2) + "••••" + t.takeLast(1)
                else -> "••••"
            }
        }
    }
}
