package app.yunxia.feature.settings

import app.yunxia.core.data.LinkFormat
import app.yunxia.core.data.ShareExpiry
import app.yunxia.core.data.ThemeMode

/** A choice shown in a radio dialog: stored [value] plus the label shown to the user. */
data class Option<T>(val value: T, val label: String)

val AutoLockOptions = listOf(Option(0, "立即"), Option(1, "1 分钟"), Option(5, "5 分钟"), Option(15, "15 分钟"))
val ConcurrentOptions = (1..5).map { Option(it, "$it 个") }
val WifiThresholdOptions = listOf(50, 100, 200, 500, 1024).map { Option(it, mbLabel(it)) }

/** Stored in `downloadConfirmMb` when the user picks 不提醒 (about 1 TB, never reached in practice). */
const val NeverRemindMb = 1_000_000

val DownloadConfirmOptions = listOf(
    Option(100, "100 MB"), Option(500, "500 MB"), Option(1024, "1 GB"), Option(NeverRemindMb, "不提醒"),
)
val ShareExpiryOptions = listOf(
    Option(ShareExpiry.OneHour, "1 小时"), Option(ShareExpiry.OneDay, "1 天"), Option(ShareExpiry.SevenDays, "7 天"),
)
val LinkFormatOptions = listOf(
    Option(LinkFormat.Url, "URL"), Option(LinkFormat.Markdown, "Markdown"), Option(LinkFormat.Html, "HTML"),
)
val ThemeOptions = listOf(
    Option(ThemeMode.System, "跟随系统"), Option(ThemeMode.Light, "浅色"), Option(ThemeMode.Dark, "深色"),
)

fun mbLabel(mb: Int): String = if (mb >= 1024 && mb % 1024 == 0) "${mb / 1024} GB" else "$mb MB"

/** Label of the option matching [value], falling back to [fallback] for values set by other versions. */
fun <T> List<Option<T>>.labelOf(value: T, fallback: String = value.toString()): String =
    firstOrNull { it.value == value }?.label ?: fallback

fun downloadConfirmLabel(mb: Int): String =
    if (mb >= NeverRemindMb) "不提醒" else DownloadConfirmOptions.labelOf(mb, mbLabel(mb))

/**
 * Normalises a user-typed custom domain: strips scheme, path and spaces. Returns null for blank input and
 * [DomainResult.Invalid] when the rest is not a plausible host name.
 */
sealed interface DomainResult {
    data class Valid(val domain: String?) : DomainResult
    data object Invalid : DomainResult
}

private val HostRegex = Regex("^(?=.{1,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}(:[0-9]{1,5})?$")

fun normalizeDomain(input: String): DomainResult {
    var s = input.trim().lowercase()
    if (s.isEmpty()) return DomainResult.Valid(null)
    s = s.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore('?')
    return if (HostRegex.matches(s)) DomainResult.Valid(s) else DomainResult.Invalid
}
