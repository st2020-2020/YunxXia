package app.yunxia.core.data.internal.bucket

import app.yunxia.core.data.BucketRepository
import app.yunxia.core.data.BucketSummary
import app.yunxia.core.data.Favorite
import app.yunxia.core.data.Location
import app.yunxia.core.data.UiError
import app.yunxia.core.data.internal.account.AccountRepositoryImpl
import app.yunxia.core.data.internal.account.Session
import app.yunxia.core.data.internal.error.ErrorContext
import app.yunxia.core.data.internal.error.ErrorMapper
import app.yunxia.core.data.internal.store.AppJson
import app.yunxia.core.data.internal.store.BucketSummaryDto
import app.yunxia.core.data.internal.store.FavoriteDto
import app.yunxia.core.data.internal.store.PrefsStore
import app.yunxia.core.data.internal.store.toDto
import app.yunxia.core.data.withFileFavorite
import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import app.yunxia.core.oss.OssGateway
import app.yunxia.core.oss.StorageClass
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

/** Bucket ACLs per account, shared by the bucket list, file details, share links and upload links. */
internal class AclCache {
    private val map = ConcurrentHashMap<String, Acl>()
    private fun k(accountId: String, bucket: String) = "$accountId|$bucket"

    fun put(accountId: String, bucket: String, acl: Acl?) {
        if (acl == null) map.remove(k(accountId, bucket)) else map[k(accountId, bucket)] = acl
    }

    /** Known ACL, or fetched once; null when not permitted / unknown. */
    suspend fun aclOf(accountId: String, gateway: OssGateway, bucket: BucketRef): Acl? {
        map[k(accountId, bucket.name)]?.let { return it }
        return try {
            gateway.getBucketAcl(bucket).also { put(accountId, bucket.name, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        }
    }

    fun forget(accountId: String) {
        map.keys.removeAll { it.startsWith("$accountId|") }
    }
}

internal fun Acl?.isPublic() = this == Acl.PublicRead || this == Acl.PublicReadWrite

internal class BucketRepositoryImpl(
    private val accounts: AccountRepositoryImpl,
    private val store: PrefsStore,
    private val cacheDir: File,
    private val aclCache: AclCache,
    private val scope: CoroutineScope,
) : BucketRepository {

    private val _buckets = MutableStateFlow<List<BucketSummary>>(emptyList())
    private val _loading = MutableStateFlow(false)
    private val _error = MutableStateFlow<UiError?>(null)
    private val _favorites = MutableStateFlow<List<Favorite>>(emptyList())
    private val refreshMutex = Mutex()
    private val favMutex = Mutex()
    private val listSerializer = ListSerializer(BucketSummaryDto.serializer())
    private val favSerializer = ListSerializer(FavoriteDto.serializer())

    override val buckets: StateFlow<List<BucketSummary>> = _buckets.asStateFlow()
    override val loading: StateFlow<Boolean> = _loading.asStateFlow()
    override val error: StateFlow<UiError?> = _error.asStateFlow()
    override val favorites: StateFlow<List<Favorite>> = _favorites.asStateFlow()

    init {
        accounts.session.value?.let { s ->
            _buckets.value = readCache(s.accountId)
            _favorites.value = decodeFavorites(store.initial[PrefsStore.favoritesKey(s.accountId)])
        }
        scope.launch {
            var lastId: String? = null
            accounts.session.collect { s ->
                if (s?.accountId != lastId) {
                    lastId = s?.accountId
                    _error.value = null
                    _buckets.value = if (s == null) emptyList() else readCache(s.accountId)
                    _favorites.value = if (s == null) emptyList()
                    else decodeFavorites(store.read()[PrefsStore.favoritesKey(s.accountId)])
                }
                if (s != null) launch { refresh() }
            }
        }
    }

    override suspend fun refresh() {
        refreshMutex.withLock {
            val session = accounts.session.value ?: run { _buckets.value = emptyList(); return }
            _loading.value = true
            try {
                // Off the caller's (main) thread: the first call creates the account's gateway (OkHttp/TLS setup,
                // Keystore decryption), which is disk and CPU work.
                withContext(Dispatchers.Default) { doRefresh(session) }
                if (accounts.session.value?.accountId == session.accountId) _error.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (accounts.session.value?.accountId == session.accountId) {
                    _error.value = ErrorMapper.map(t, ErrorContext(action = "oss:ListBuckets"))
                }
            } finally {
                _loading.value = false
            }
        }
    }

    private suspend fun doRefresh(session: Session) {
        val (record, gw) = accounts.pool.current()
        if (record.id != session.accountId) return
        val previous = _buckets.value.associateBy { it.ref.name }
        val manual = record.manualBuckets?.map { it.toModel() }
        val base = if (manual != null) {
            manual.map { ref -> BucketSummary(ref, StorageClass.Standard, previous[ref.name]?.acl, previous[ref.name]?.stat) }
        } else {
            gw.listBuckets().map { info ->
                BucketSummary(info.ref, info.storageClass, previous[info.name]?.acl, previous[info.name]?.stat)
            }
        }.sortedWith(compareBy({ it.ref.region }, { it.ref.name }))
        if (!isCurrent(session)) return
        _buckets.value = base

        val gate = Semaphore(4)
        val enriched = coroutineScope {
            base.map { b ->
                async {
                    gate.withPermit {
                        val acl = optional(b.acl) { gw.getBucketAcl(b.ref) }
                        val stat = optional(b.stat) { gw.getBucketStat(b.ref) }
                        b.copy(acl = acl, stat = stat)
                    }
                }
            }.awaitAll()
        }
        enriched.forEach { aclCache.put(session.accountId, it.ref.name, it.acl) }
        if (!isCurrent(session)) return
        _buckets.value = enriched
        writeCache(session.accountId, enriched)
    }

    /** AccessDenied → null; other failures keep the previously known value. */
    private suspend fun <T> optional(previous: T?, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: OssException) {
        if (e.kind == OssErrorKind.AccessDenied) null else previous
    } catch (t: Throwable) {
        previous
    }

    private fun isCurrent(s: Session) = accounts.session.value?.accountId == s.accountId

    // ---------- favorites ----------

    override suspend fun addFavorite(location: Location, label: String) {
        editFavorites { list -> list.filterNot { it.fileKey == null && it.location == location } + Favorite(location, label.ifBlank { location.displayName }) }
    }

    override suspend fun setFileFavorite(bucket: BucketRef, key: String, enabled: Boolean) {
        editFavorites { it.withFileFavorite(bucket, key, enabled) }
    }

    override suspend fun removeFavorite(location: Location) {
        editFavorites { list -> list.filterNot { it.fileKey == null && it.location == location } }
    }

    private suspend fun editFavorites(transform: (List<Favorite>) -> List<Favorite>) {
        val accountId = accounts.session.value?.accountId ?: return
        favMutex.withLock {
            val next = transform(_favorites.value)
            _favorites.value = next
            val json = AppJson.encodeToString(favSerializer, next.map { it.toDto() })
            store.edit { it[PrefsStore.favoritesKey(accountId)] = json }
        }
    }

    private fun decodeFavorites(json: String?): List<Favorite> = json?.let {
        runCatching { AppJson.decodeFromString(favSerializer, it).map { f -> f.toModel() } }.getOrNull()
    } ?: emptyList()

    // ---------- disk cache ----------

    private fun cacheFile(accountId: String) = File(cacheDir, "buckets_$accountId.json")

    private fun readCache(accountId: String): List<BucketSummary> = runCatching {
        val f = cacheFile(accountId)
        if (!f.exists()) emptyList()
        else AppJson.decodeFromString(listSerializer, f.readText()).map { it.toModel() }
            .onEach { aclCache.put(accountId, it.ref.name, it.acl) }
    }.getOrDefault(emptyList())

    private suspend fun writeCache(accountId: String, list: List<BucketSummary>) = withContext(Dispatchers.IO) {
        runCatching {
            cacheDir.mkdirs()
            val tmp = File(cacheDir, "buckets_$accountId.tmp")
            tmp.writeText(AppJson.encodeToString(listSerializer, list.map { it.toDto() }))
            tmp.renameTo(cacheFile(accountId))
        }
    }

    /** Called when an account is removed. */
    suspend fun forget(accountId: String) {
        aclCache.forget(accountId)
        withContext(Dispatchers.IO) { cacheFile(accountId).delete() }
        store.edit { it.remove(PrefsStore.favoritesKey(accountId)) }
    }
}
