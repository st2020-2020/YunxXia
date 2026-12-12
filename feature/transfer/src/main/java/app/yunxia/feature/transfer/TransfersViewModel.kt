package app.yunxia.feature.transfer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.AppException
import app.yunxia.core.data.SettingsRepository
import app.yunxia.core.data.TransferRepository
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.TransferTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TransfersUiState(
    val loaded: Boolean = false,
    val running: List<TransferTask> = emptyList(),
    val finished: List<TransferTask> = emptyList(),
    val failed: List<TransferTask> = emptyList(),
    val wifiThresholdMb: Int = 200,
) {
    internal val groups = groupTransfers(running + finished + failed)
    val waitingForWifi: List<TransferTask> get() = running.filter { it.status == TransferStatus.WaitingForWifi }

    /** True when every task in the active section is paused, so the header offers 全部继续. */
    val allPaused: Boolean get() = running.isNotEmpty() && running.all { it.status == TransferStatus.Paused }
}

class TransfersViewModel(
    private val transfers: TransferRepository,
    settings: SettingsRepository,
) : ViewModel() {

    /** Rows swiped away; hidden immediately even if the repository keeps the record for a moment. */
    private val removed = MutableStateFlow<Set<String>>(emptySet())

    val uiState: StateFlow<TransfersUiState> = combine(
        transfers.tasks, settings.settings, removed,
    ) { tasks, s, gone ->
        val b = partitionTasks(tasks.filter { it.id !in gone })
        TransfersUiState(true, b.running, b.finished, b.failed, s.wifiOnlyThresholdMb)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransfersUiState())

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** One-shot snackbar messages. */
    val messages: Flow<String> = _messages.receiveAsFlow()

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AppException) {
                _messages.send("${e.error.title}：${e.error.message}")
            } catch (e: Exception) {
                _messages.send("操作没有成功，请稍后重试")
            }
        }
    }

    fun togglePauseAll() {
        val resume = uiState.value.allPaused
        run { if (resume) transfers.resumeAll() else transfers.pauseAll() }
    }

    internal fun toggle(group: TransferGroup) = run {
        group.active.forEach {
            if (group.paused) transfers.resume(it.id) else if (it.status != TransferStatus.Paused) transfers.pause(it.id)
        }
    }

    fun retry(id: String) = run { transfers.retry(id) }

    internal fun retryFailed(group: TransferGroup) = run {
        val failed = group.failed.filterNot { it.pendingSourceDelete }
        failed.forEach { transfers.retry(it.id) }
        if (failed.isNotEmpty()) _messages.send(if (group.batch) "已重新排队 ${failed.size} 个失败项" else "已重新排队")
    }

    fun retrySourceDelete(id: String) = run {
        transfers.retrySourceDelete(id)
        _messages.send("已加入删除队列，不会重新复制")
    }

    fun keepBoth(id: String) = run {
        transfers.keepBoth(id)
        _messages.send("任务已结束，未继续删除原文件")
    }

    fun downloadNow(ids: List<String>) = run {
        ids.forEach { transfers.resume(it) }
        _messages.send("已允许使用移动网络下载")
    }

    internal fun remove(group: TransferGroup) {
        if (group.partial || group.active.isNotEmpty()) return
        val ids = group.tasks.map { it.id }
        removed.value = removed.value + ids
        run {
            try {
                ids.forEach { transfers.cancel(it) }
                _messages.send("已移除 1 条记录")
            } finally {
                removed.value = removed.value - ids.toSet()
            }
        }
    }

    fun clearFinished() {
        run {
            transfers.clearFinished()
            _messages.send("已清空已完成记录")
        }
    }

    fun showMessage(text: String) {
        _messages.trySend(text)
    }
}
