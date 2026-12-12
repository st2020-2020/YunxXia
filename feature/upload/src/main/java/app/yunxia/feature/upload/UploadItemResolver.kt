package app.yunxia.feature.upload

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import app.yunxia.core.data.UploadItem
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Turns picked content Uris into [UploadItem]s (display name, size, mime). Blocking: call off the main thread. */
object UploadItemResolver {

    fun resolve(context: Context, uri: Uri, takePersistableRead: Boolean = false): UploadItem {
        val resolver = context.contentResolver
        if (takePersistableRead) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Provider does not offer persistable grants; the transient grant still covers this session.
            }
        }
        var name: String? = null
        var size = -1L
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0 && !c.isNull(n)) name = c.getString(n)
                    if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                }
            }
        } catch (_: Exception) {
            // Fall through to the defaults below.
        }
        if (size < 0) size = lengthOf(resolver, uri)
        val displayName = name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "文件"
        return UploadItem(uri.toString(), displayName, size, mimeOf(resolver, uri, displayName))
    }

    private fun lengthOf(resolver: ContentResolver, uri: Uri): Long = try {
        resolver.openAssetFileDescriptor(uri, "r")?.use { it.length.coerceAtLeast(0) } ?: 0L
    } catch (_: Exception) {
        0L
    }

    private fun mimeOf(resolver: ContentResolver, uri: Uri, name: String): String? {
        runCatching { resolver.getType(uri) }.getOrNull()?.let { return it }
        val ext = name.substringAfterLast('.', "").lowercase()
        return if (ext.isEmpty()) null else MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    }

    /** Creates the empty cache file the camera app writes into and its FileProvider Uri. */
    fun newCameraTarget(context: Context): Pair<File, Uri> {
        val dir = File(context.cacheDir, "upload_camera").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "IMG_$stamp.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.yunxia.fileprovider", file)
        return file to uri
    }

    /** Upload item for a finished camera capture. */
    fun cameraItem(file: File, uri: Uri): UploadItem = UploadItem(uri.toString(), file.name, file.length(), "image/jpeg")
}
