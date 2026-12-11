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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
    val waitingForWifi: List<TransferTask> get() = running.filter { it.status == TransferStatus.WaitingForWifi }

    /** True when every task in the running tab is paused, so the header offers 全部继续. */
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

    fun pause(id: String) = run { transfers.pause(id) }
    fun resume(id: String) = run { transfers.resume(id) }
    fun retry(id: String) = run { transfers.retry(id) }

    /**
     * 立即下载: the contract has no "ignore Wi-Fi" switch, so this resumes the task and then reports honestly
     * whether it actually started or is still waiting for Wi-Fi.
     */
    fun downloadNow(ids: List<String>) {
        run {
            ids.forEach { transfers.resume(it) }
            delay(800)
            val now = transfers.tasks.first().filter { it.id in ids }
            _messages.send(
                if (now.any { it.status == TransferStatus.WaitingForWifi }) "已排队，将在 Wi-Fi 下继续" else "已开始下载",
            )
        }
    }

    /** Swipe on a finished or failed row: drop the record. */
    fun remove(id: String) {
        removed.value = removed.value + id
        run {
            transfers.cancel(id)
            _messages.send("已移除 1 条记录")
        }
    }

    fun clearFinished() {
        run {
            transfers.clearFinished()
            _messages.send("已清空记录")
        }
    }

    fun showMessage(text: String) {
        _messages.trySend(text)
    }
}
