package app.yunxia.feature.browser

import app.yunxia.core.designsystem.format.formatShortDate
import java.time.Instant
import java.time.ZoneId

enum class ExpiryUnit(val label: String, val seconds: Long) {
    Minutes("分钟", 60), Hours("小时", 3_600), Days("天", 86_400)
}

/** Time-limited links, shortest first. */
val PresetExpiries: List<Pair<String, Long>> = listOf(
    "15 分钟" to 900L, "1 小时" to 3_600L, "1 天" to 86_400L, "7 天" to 604_800L,
)

/** value × unit in seconds, or null for empty / non-positive input. */
fun customExpirySeconds(value: Long?, unit: ExpiryUnit): Long? =
    if (value == null || value <= 0) null else value * unit.seconds

fun isExpiryAllowed(seconds: Long, maxSeconds: Long): Boolean = seconds in 1..maxSeconds

/** The user's default expiry, lowered to the longest preset (or the cap itself) that the account allows. */
fun initialExpiry(defaultSeconds: Long, maxSeconds: Long): Long {
    if (defaultSeconds <= maxSeconds) return defaultSeconds
    if (maxSeconds < 3_600) return maxSeconds
    return PresetExpiries.map { it.second }.filter { it <= maxSeconds }.maxOrNull() ?: maxSeconds
}

fun formatDuration(seconds: Long): String = when {
    seconds <= 0 -> "已过期"
    seconds < 60 -> "$seconds 秒"
    seconds % 86_400 == 0L -> "${seconds / 86_400} 天"
    seconds % 3_600 == 0L -> "${seconds / 3_600} 小时"
    seconds >= 3_600 -> "${seconds / 3_600} 小时 ${seconds % 3_600 / 60} 分钟"
    else -> "${maxOf(seconds / 60, 1)} 分钟"
}

/** 「今天 14:30 过期」/「明天 14:30 过期」/「12-18 14:30 过期」; null → never expires. */
fun describeExpiry(expiresAtMillis: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    if (expiresAtMillis == null) return "无固定期限"
    val d = Instant.ofEpochMilli(expiresAtMillis).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val time = timeOfDay(expiresAtMillis, zone)
    return when (d) {
        today -> "今天 $time 过期"
        today.plusDays(1) -> "明天 $time 过期"
        else -> "${formatShortDate(expiresAtMillis, now, zone)} 过期"
    }
}

/** STS accounts show how long the credentials still last. */
fun stsExpiryText(expiresAtMillis: Long?, now: Long): String? {
    if (expiresAtMillis == null) return null
    val left = (expiresAtMillis - now) / 1000
    return when {
        left <= 0 -> "STS · 已过期"
        left < 3_600 -> "STS · 还剩 ${maxOf(left / 60, 1)} 分钟"
        left < 86_400 -> "STS · 还剩 ${left / 3_600} 小时"
        else -> "STS · 还剩 ${left / 86_400} 天"
    }
}

internal fun ShareUiState.scopeDescription(): String = when {
    mode == ShareMode.Public -> "公开地址没有到期时间。文件权限改变后，地址可能无法继续使用。"
    publicAvailable -> "到期后仅此签名链接失效，公开地址仍可访问。"
    acl == app.yunxia.core.oss.Acl.Private -> "持有链接的人可在到期前查看文件。"
    else -> "到期后此链接失效，其他访问方式不受影响。"
}
