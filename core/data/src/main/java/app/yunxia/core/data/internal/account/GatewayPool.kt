package app.yunxia.core.data.internal.account

import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.internal.error.appError
import app.yunxia.core.oss.OssGateway
import java.io.Closeable

/**
 * Owns the [OssGateway]s. The current account's gateway lives until the account is switched,
 * updated or removed; background transfers lease a gateway (possibly of a non-current account)
 * and it is closed once nobody uses it any more.
 */
internal class GatewayPool(private val factory: (AccountRecord) -> OssGateway) {

    private class Entry(val record: AccountRecord, val gateway: OssGateway) {
        var leases = 0
        var retired = false
    }

    private val active = HashMap<String, Entry>()
    private var records: Map<String, AccountRecord> = emptyMap()
    private var currentId: String? = null

    class Lease internal constructor(val gateway: OssGateway, private val onClose: () -> Unit) : Closeable {
        private var closed = false
        override fun close() {
            if (!closed) { closed = true; onClose() }
        }
    }

    /** Called whenever the account list or the current account changes. */
    @Synchronized
    fun sync(newRecords: List<AccountRecord>, newCurrentId: String?) {
        records = newRecords.associateBy { it.id }
        currentId = newCurrentId
        for ((id, entry) in active.toList()) {
            val rec = records[id]
            val stale = rec == null || rec.generation != entry.record.generation
            if (stale || id != currentId) {
                if (stale) retire(id, entry) else if (entry.leases == 0) retire(id, entry)
            }
        }
    }

    /** Gateway of the current account, or null when there is no account. */
    @Synchronized
    fun currentOrNull(): Pair<AccountRecord, OssGateway>? {
        val id = currentId ?: return null
        val entry = entryFor(id) ?: return null
        return entry.record to entry.gateway
    }

    fun current(): Pair<AccountRecord, OssGateway> = currentOrNull()
        ?: throw appError(ErrorKind.InvalidCredentials, "还没有添加账号", "请先添加一个阿里云账号。")

    @Synchronized
    fun acquire(accountId: String): Lease {
        val entry = entryFor(accountId)
            ?: throw appError(ErrorKind.InvalidCredentials, "账号已被删除", "这个任务所属的账号已经删除，无法继续。请重新添加账号后再操作。")
        entry.leases++
        return Lease(entry.gateway) { release(accountId, entry) }
    }

    @Synchronized
    private fun release(accountId: String, entry: Entry) {
        entry.leases--
        if (entry.leases <= 0) {
            if (entry.retired) closeQuietly(entry)
            else if (accountId != currentId) retire(accountId, entry)
        }
    }

    private fun entryFor(id: String): Entry? {
        active[id]?.let { return it }
        val rec = records[id] ?: return null
        return Entry(rec, factory(rec)).also { active[id] = it }
    }

    private fun retire(id: String, entry: Entry) {
        if (active[id] === entry) active.remove(id)
        entry.retired = true
        if (entry.leases <= 0) closeQuietly(entry)
    }

    private fun closeQuietly(entry: Entry) {
        runCatching { entry.gateway.close() }
    }
}
