package app.yunxia.update

import kotlinx.serialization.Serializable
import java.util.concurrent.TimeUnit

/** Each more permissive mode includes the previous one. Only Notify is enabled on first launch. */
internal enum class UpdateMode { Manual, Notify, Download, Install }
internal enum class UpdatePhase { Idle, Checking, Downloading, Verifying, Installing }

@Serializable
internal data class UpdateRecord(
    val current: String,
    val mode: UpdateMode = UpdateMode.Notify,
    val checkedAt: Long = 0,
    val release: Release? = null,
    val verifiedHash: String? = null,
    val paused: Boolean = false,
    val attemptedInstall: Boolean = false,
    val announced: Boolean = false,
) {
    val ready get() = release != null && verifiedHash != null
    val autoDownload get() = mode >= UpdateMode.Download && release != null && !paused && !ready
    val autoInstall get() = mode == UpdateMode.Install && ready && !paused && !attemptedInstall

    fun due(now: Long) = mode != UpdateMode.Manual &&
        (checkedAt == 0L || now < checkedAt || now - checkedAt >= TimeUnit.DAYS.toMillis(1))

    fun checked(result: Release?, now: Long): UpdateRecord =
        if (result != null && result.sameFile(release)) copy(release = result, checkedAt = now)
        else UpdateRecord(current, mode, now, result)

    fun restored(version: String, filePresent: Boolean): UpdateRecord = when {
        version != current -> UpdateRecord(version, mode)
        ready && !filePresent -> copy(verifiedHash = null, attemptedInstall = false)
        else -> this
    }
}

internal data class UpdateState(
    val record: UpdateRecord,
    val phase: UpdatePhase = UpdatePhase.Idle,
    val received: Long = 0,
    val error: String? = null,
) {
    val busy get() = phase != UpdatePhase.Idle
    val hint get() = when {
        record.ready -> "待安装"
        phase == UpdatePhase.Downloading -> "下载中"
        record.release != null -> "有新版本"
        else -> null
    }
}
