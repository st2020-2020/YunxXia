package app.yunxia.feature.upload

import androidx.core.content.FileProvider
import app.yunxia.core.data.BucketSummary
import app.yunxia.core.data.Location
import app.yunxia.core.data.NamingRule
import app.yunxia.core.data.VisitHistory
import app.yunxia.core.designsystem.component.FileTileKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Own subclass so the manifest entry never collides with another module's FileProvider declaration. */
class UploadFileProvider : FileProvider()

/** Shown in the naming preview before any file is chosen. */
internal const val SAMPLE_FILE_NAME = "IMG_2041.heic"

/** Largest number of incoming files listed one by one; the rest are summarised as 「还有 N 个文件」. */
internal const val MAX_LISTED_FILES = 5

private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)

/**
 * What [original] would be called after upload under [rule]. The random token is only a stand-in for the
 * preview (the upload engine draws a fresh one per file).
 */
internal fun previewName(
    original: String,
    rule: NamingRule,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    randomToken: String = "k3x9q2m7",
): String {
    val dot = original.lastIndexOf('.')
    val ext = if (dot > 0 && dot < original.length - 1) original.substring(dot) else ""
    return when (rule) {
        NamingRule.Keep -> original
        NamingRule.Timestamp -> STAMP.format(Instant.ofEpochMilli(nowMillis).atZone(zone)) + ext
        NamingRule.Random -> randomToken + ext
    }
}

/** The one-line preview 「IMG_2041.heic → 20261210-143052.heic」, or 「IMG_2041.heic（保持原名）」. */
internal fun namingPreviewLine(original: String, rule: NamingRule, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    if (rule == NamingRule.Keep) "$original（保持原名）" else "$original → ${previewName(original, rule, nowMillis, zone)}"

/** Null when [raw] is usable as a folder name, otherwise the Chinese reason. */
internal fun validateFolderName(raw: String): String? {
    val name = raw.trim()
    return when {
        name.isEmpty() -> "请输入文件夹名称"
        '/' in name || '\\' in name -> "名称里不能包含 / 或 \\"
        name == "." || name == ".." -> "这个名称不能使用"
        name.toByteArray(Charsets.UTF_8).size > 255 -> "名称太长，请控制在 255 字节以内"
        else -> null
    }
}

internal fun tileKindFor(mimeType: String?, name: String): FileTileKind {
    val mime = mimeType.orEmpty().lowercase()
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        mime.startsWith("image/") -> FileTileKind.Image
        mime.startsWith("video/") -> FileTileKind.Video
        mime.startsWith("audio/") -> FileTileKind.Audio
        mime == "application/pdf" || ext == "pdf" -> FileTileKind.Pdf
        ext == "xlsx" || mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> FileTileKind.Spreadsheet
        mime.startsWith("text/") || ext in setOf("txt", "md", "json", "xml", "csv", "log", "kt", "java", "js", "py") -> FileTileKind.Text
        mime.contains("zip") || mime.contains("compressed") || mime.contains("tar") ||
            ext in setOf("zip", "rar", "7z", "tar", "gz") -> FileTileKind.Archive
        else -> FileTileKind.Other
    }
}

/** Share sheets prefer the last confirmed upload, but never fall back to a revoked space. */
fun defaultUploadDestination(
    spaces: List<BucketSummary>,
    visits: VisitHistory,
    shared: Boolean,
): Location? {
    if (shared) {
        visits.lastUpload?.let { target -> if (spaces.any { it.ref == target.bucket }) return target }
    }
    val ref = spaces.firstOrNull { it.ref == visits.selectedSpace }?.ref ?: spaces.firstOrNull()?.ref ?: return null
    return visits.lastLocation(ref)
}
