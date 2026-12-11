package app.yunxia.core.data.internal

import app.yunxia.core.data.AppSettings
import app.yunxia.core.data.NamingRule
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.random.Random

internal const val MB = 1024L * 1024L
internal const val GB = 1024L * MB

internal object SharePolicy {
    const val MAX_PRESIGN_SECONDS = 604_800L

    /** 7 days, or the remaining STS lifetime when shorter (never negative). */
    fun maxExpirySeconds(stsRemainingMillis: Long?): Long =
        if (stsRemainingMillis == null) MAX_PRESIGN_SECONDS
        else minOf(MAX_PRESIGN_SECONDS, (stsRemainingMillis / 1000).coerceAtLeast(0))

    /** Clamps a requested expiry into 1..max. */
    fun cap(requestedSeconds: Long, maxSeconds: Long): Long = requestedSeconds.coerceAtMost(maxSeconds).coerceAtLeast(1)
}

internal object DownloadPolicy {
    fun shouldConfirm(bytes: Long, settings: AppSettings, metered: Boolean): Boolean =
        bytes >= settings.downloadConfirmMb * MB || (metered && bytes >= settings.wifiOnlyThresholdMb * MB)

    fun needsWifi(bytes: Long, settings: AppSettings): Boolean =
        settings.bigDownloadWifiOnly && bytes > settings.wifiOnlyThresholdMb * MB
}

internal object UploadNaming {
    private val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"

    /** "IMG_2041.heic" → ("IMG_2041", ".heic"); ".env" → (".env", ""); "README" → ("README", ""). */
    fun split(name: String): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0 || dot == name.length - 1) name to "" else name.substring(0, dot) to name.substring(dot)
    }

    fun targetName(
        original: String,
        rule: NamingRule,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        random: Random = Random.Default,
    ): String {
        val clean = sanitize(original)
        val ext = split(clean).second
        return when (rule) {
            NamingRule.Keep -> clean
            NamingRule.Timestamp -> timestamp.format(Instant.ofEpochMilli(nowMillis).atZone(zone)) + ext
            NamingRule.Random -> (1..8).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("") + ext
        }
    }

    /** n = 0 → name; n ≥ 1 → "name (n).ext". */
    fun conflictName(name: String, n: Int): String {
        if (n <= 0) return name
        val (base, ext) = split(name)
        return "$base ($n)$ext"
    }

    /** Replaces the extension, e.g. after compressing to WebP. */
    fun withExtension(name: String, ext: String): String = split(name).first + ext

    /** Object names must not contain "/" (would create folders) or control characters. */
    fun sanitize(name: String): String {
        val cleaned = name.trim().replace('/', '_').replace('\\', '_').filter { it >= ' ' }
        return cleaned.ifEmpty { "未命名" }
    }
}
