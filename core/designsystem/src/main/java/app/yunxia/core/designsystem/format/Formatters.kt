package app.yunxia.core.designsystem.format

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val BYTE_UNITS = arrayOf("B", "KB", "MB", "GB", "TB", "PB")

private fun trimmed(v: Double, decimals: Int): String {
    val s = String.format(Locale.US, "%.${decimals}f", v)
    return if (decimals > 0 && s.endsWith(".0")) s.dropLast(2) else s
}

/** 1024-based size: "4 KB", "1.8 MB", "248 MB", "1.2 GB". One decimal under 100, none above. */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "${maxOf(bytes, 0)} B"
    var v = bytes.toDouble()
    var unit = 0
    while (v >= 1024 && unit < BYTE_UNITS.lastIndex) { v /= 1024; unit++ }
    var text = if (v >= 100) trimmed(v, 0) else trimmed(v, 1)
    if (text.toDouble() >= 1024 && unit < BYTE_UNITS.lastIndex) { v /= 1024; unit++; text = trimmed(v, 1) }
    return "$text ${BYTE_UNITS[unit]}"
}

private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val MD_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.US)
private val FULL_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

/** 今天 21:14 / 12-08 21:14 (this year) / 2025-12-31 (older). */
fun formatShortDate(
    epochMillis: Long,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val t = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val n = Instant.ofEpochMilli(now).atZone(zone)
    return when {
        t.toLocalDate() == n.toLocalDate() -> "今天 ${TIME_FMT.format(t)}"
        t.year == n.year -> MD_FMT.format(t)
        else -> FULL_FMT.format(t)
    }
}

/** "1.2 MB/s". */
fun formatSpeed(bytesPerSecond: Long): String = "${formatBytes(bytesPerSecond)}/s"

/** 还剩 3 秒 / 还剩约 9 分钟 / 还剩约 2 小时 / 还剩约 3 天. */
fun formatEta(seconds: Long): String {
    val s = maxOf(seconds, 0)
    return when {
        s < 60 -> "还剩 $s 秒"
        s < 3600 -> "还剩约 ${(s + 30) / 60} 分钟"
        s < 86400 -> "还剩约 ${(s + 1800) / 3600} 小时"
        else -> "还剩约 ${(s + 43200) / 86400} 天"
    }
}

/** Grouped below 50,000 ("12,904"), else "8.4 万", "210 万", "1.2 亿". */
fun formatCount(n: Long): String {
    if (n < 50_000) return String.format(Locale.US, "%,d", n)
    if (n < 100_000_000) {
        val w = n / 10_000.0
        return "${if (w >= 100) trimmed(w, 0) else trimmed(w, 1)} 万"
    }
    val y = n / 100_000_000.0
    return "${if (y >= 100) trimmed(y, 0) else trimmed(y, 1)} 亿"
}

private val REGIONS = mapOf(
    "cn-hangzhou" to "华东1（杭州）",
    "cn-shanghai" to "华东2（上海）",
    "cn-nanjing" to "华东5（南京）",
    "cn-fuzhou" to "华东6（福州）",
    "cn-qingdao" to "华北1（青岛）",
    "cn-beijing" to "华北2（北京）",
    "cn-zhangjiakou" to "华北3（张家口）",
    "cn-huhehaote" to "华北5（呼和浩特）",
    "cn-wulanchabu" to "华北6（乌兰察布）",
    "cn-shenzhen" to "华南1（深圳）",
    "cn-heyuan" to "华南2（河源）",
    "cn-guangzhou" to "华南3（广州）",
    "cn-chengdu" to "西南1（成都）",
    "cn-wuhan-lr" to "华中1（武汉）",
    "cn-hongkong" to "中国（香港）",
    "ap-southeast-1" to "新加坡",
    "ap-southeast-2" to "澳大利亚（悉尼）",
    "ap-southeast-3" to "马来西亚（吉隆坡）",
    "ap-southeast-5" to "印度尼西亚（雅加达）",
    "ap-southeast-6" to "菲律宾（马尼拉）",
    "ap-southeast-7" to "泰国（曼谷）",
    "ap-northeast-1" to "日本（东京）",
    "ap-northeast-2" to "韩国（首尔）",
    "ap-south-1" to "印度（孟买）",
    "us-west-1" to "美国（硅谷）",
    "us-east-1" to "美国（弗吉尼亚）",
    "eu-central-1" to "德国（法兰克福）",
    "eu-west-1" to "英国（伦敦）",
    "me-east-1" to "阿联酋（迪拜）",
    "me-central-1" to "沙特（利雅得）",
)

/** Chinese display name of an Aliyun region id; unknown ids are returned unchanged. */
fun regionDisplayName(regionId: String): String = REGIONS[regionId] ?: regionId
