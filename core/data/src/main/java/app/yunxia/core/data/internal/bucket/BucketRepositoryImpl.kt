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
import app.yunxia.core.data.internal.error.mapErrors
import app.yunxia.core.data.internal.store.AppJson
import app.yunxia.core.data.internal.store.BucketSummaryDto
import app.yunxia.core.data.internal.store.FavoriteDto
import app.yunxia.core.data.internal.store.PrefsStore
import app.yunxia.core.data.internal.store.toDto
import app.yunxia.core.data.withFileFavorite
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import app.yunxia.core.oss.StorageClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

internal class BucketRepositoryImpl(
    private val accounts: AccountRepositoryImpl,
    private val store: PrefsStore,
    private val cacheDir: File,
    private val scope: CoroutineScope,
) : BucketRepository {

    private val _buckets = MutableStateFlow<List<BucketSummary>>(emptyList())
    private val _loading = MutableStateFlow(accounts.session.value != null)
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

    private var owner = accounts.session.value
    private var restored = false

    init {
        accounts.onSessionChanging = { next ->
            synchronized(this) {
                owner = next
                restored = false
                _error.value = null
                _buckets.value = emptyList()
                _favorites.value = emptyList()
                _loading.value = next != null
            }
        }
        scope.launch {
            accounts.session.collectLatest { session -> if (session != null) refresh() }
        }
    }

    private suspend fun restore(session: Session) {
        if (synchronized(this) { restored || owner != session }) return
        val cached = withContext(Dispatchers.IO) { readCache(session.accountId) }
        // Edits to manually configured spaces should take effect even when the device is offline.
        val allowed = session.account.manualBuckets
        val spaces = allowed?.map { ref ->
            cached.firstOrNull { it.ref == ref } ?: BucketSummary(ref, StorageClass.Standard, null, null)
        } ?: cached
        favMutex.withLock {
            val fav = decodeFavorites(store.read()[PrefsStore.favoritesKey(session.accountId)])
            publish(session) {
                _buckets.value = spaces
                _favorites.value = fav
                restored = true
            }
        }
    }

    private inline fun publish(session: Session, update: () -> Unit) = synchronized(this) {
        if (owner == session) update()
    }

    override suspend fun spacesForUpload(accountId: String): List<BucketSummary> = withContext(Dispatchers.IO) {
        val manual = accounts.accounts.value.firstOrNull { it.id == accountId }?.manualBuckets
        if (manual != null) return@withContext manual.map { BucketSummary(it, StorageClass.Standard, null, null) }
        mapErrors(ErrorContext(action = "oss:ListBuckets")) {
            accounts.pool.acquire(accountId).use { lease ->
                lease.gateway.listBuckets().map { BucketSummary(it.ref, it.storageClass, null, null) }
            }
        }
    }

    override suspend fun refresh() {
        refreshMutex.withLock {
            val session = accounts.session.value ?: return
            publish(session) { _loading.value = true }
            try {
                restore(session)
                // Off the caller's (main) thread: the first call creates the account's gateway (OkHttp/TLS setup,
                // Keystore decryption), which is disk and CPU work.
                withContext(Dispatchers.Default) { doRefresh(session) }
                publish(session) { _error.value = null }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                publish(session) {
                    _error.value = ErrorMapper.map(t, ErrorContext(action = "oss:ListBuckets"))
                }
            } finally {
                publish(session) { _loading.value = false }
            }
        }
    }

    private suspend fun doRefresh(session: Session) {
        val (record, gw) = accounts.pool.current()
        if (record != session.record) return
        val previous = _buckets.value.associateBy { it.ref.name }
        val manual = record.manualBuckets?.map { it.toModel() }
        val base = if (manual != null) {
            manual.map { ref -> BucketSummary(ref, StorageClass.Standard, previous[ref.name]?.acl, previous[ref.name]?.stat) }
        } else {
            gw.listBuckets().map { info ->
                BucketSummary(info.ref, info.storageClass, previous[info.name]?.acl, previous[info.name]?.stat)
            }
        }.sortedWith(compareBy({ it.ref.region }, { it.ref.name }))
        publish(session) { _buckets.value = base }
        if (accounts.session.value != session) return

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
        publish(session) { _buckets.value = enriched }
        if (accounts.session.value != session) return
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
        val session = accounts.session.value ?: return
        val key = PrefsStore.favoritesKey(session.accountId)
        favMutex.withLock {
            var next: List<Favorite>? = null
            store.edit { prefs ->
                if (synchronized(this) { owner != session }) return@edit
                val updated = transform(decodeFavorites(prefs[key]))
                prefs[key] = AppJson.encodeToString(favSerializer, updated.map { it.toDto() })
                next = updated
            }
            next?.let { publish(session) { _favorites.value = it } }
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
        withContext(Dispatchers.IO) { cacheFile(accountId).delete() }
        store.edit { it.remove(PrefsStore.favoritesKey(accountId)) }
    }
}
