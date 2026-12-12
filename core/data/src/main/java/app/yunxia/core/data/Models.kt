package app.yunxia.core.data

import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.BucketStat
import app.yunxia.core.oss.EndpointMode
import app.yunxia.core.oss.StorageClass

// ---------- Accounts ----------

enum class CredentialType { AccessKey, Sts }

data class Account(
    val id: String,
    val name: String,
    val type: CredentialType,
    /** e.g. "LTAI5t••••Kp3" — never the full id in UI. */
    val accessKeyIdMasked: String,
    /** Non-null when the account was set up with manually entered buckets (no ListBuckets permission). */
    val manualBuckets: List<BucketRef>?,
    val endpointMode: EndpointMode,
    /** STS only: epoch millis. */
    val stsExpiresAtMillis: Long?,
    /** 0..5, picks the avatar colour. */
    val colorIndex: Int,
    val createdAtMillis: Long,
)

data class AccountInput(
    val name: String,
    val accessKeyId: String,
    val accessKeySecret: String,
    val securityToken: String? = null,
    /** Epoch millis; optional for STS when the user knows it. */
    val stsExpiresAtMillis: Long? = null,
    val manualBuckets: List<BucketRef>? = null,
    val endpointMode: EndpointMode = EndpointMode.Public,
)

data class ConnectionTestResult(
    val ok: Boolean,
    val bucketCount: Int = 0,
    val regionCount: Int = 0,
    val canListBuckets: Boolean = false,
    val canReadObjects: Boolean = false,
    /** Device clock minus server clock, seconds (absolute value shown to the user). */
    val clockSkewSeconds: Long = 0,
    val error: UiError? = null,
)

// ---------- Buckets & files ----------

data class BucketSummary(
    val ref: BucketRef,
    val storageClass: StorageClass,
    /** Null while unknown or not permitted. */
    val acl: Acl?,
    val stat: BucketStat?,
)

/** A place in a bucket. [prefix] is "" for the root, otherwise ends with "/". */
data class Location(val bucket: BucketRef, val prefix: String = "") {
    /** Last path segment, or the bucket name at the root. */
    val displayName: String
        get() = if (prefix.isEmpty()) bucket.name else prefix.trimEnd('/').substringAfterLast('/')

    /** Breadcrumb segments: bucket root first, this location last. */
    val crumbs: List<Location>
        get() {
            val parts = prefix.trimEnd('/').split('/').filter { it.isNotEmpty() }
            val out = mutableListOf(Location(bucket, ""))
            var acc = ""
            for (p in parts) { acc += "$p/"; out += Location(bucket, acc) }
            return out
        }

    val parent: Location?
        get() = if (prefix.isEmpty()) null else crumbs.dropLast(1).last()

    fun child(folderName: String) = Location(bucket, prefix + folderName.trim('/') + "/")

    /** oss://bucket/prefix */
    val ossPath: String get() = "oss://${bucket.name}/$prefix"
}

/** For files [location] is the parent. Old folder shortcuts have no object key. */
data class Favorite(val location: Location, val label: String, val fileKey: String? = null)

internal fun List<Favorite>.withFileFavorite(bucket: BucketRef, key: String, enabled: Boolean): List<Favorite> {
    val others = filterNot { it.location.bucket == bucket && it.fileKey == key }
    if (!enabled) return others
    val parent = Location(bucket, key.take(key.lastIndexOf('/') + 1))
    return others + Favorite(parent, key.substringAfterLast('/'), key)
}

enum class FileKind { Folder, Image, Video, Audio, Pdf, Text, Archive, Other }

sealed interface FileItem {
    val name: String

    data class Folder(override val name: String, val location: Location) : FileItem

    data class File(
        override val name: String,
        val bucket: BucketRef,
        val key: String,
        val size: Long,
        val lastModifiedMillis: Long?,
        val eTag: String?,
        val storageClass: StorageClass,
        val kind: FileKind,
    ) : FileItem
}

data class FilePage(val items: List<FileItem>, val nextToken: String?)

enum class SortField { Name, Modified, Size }
data class SortOrder(val field: SortField = SortField.Name, val ascending: Boolean = true)

data class FileDetails(
    val file: FileItem.File,
    val contentType: String?,
    val crc64: String?,
    val userMeta: Map<String, String>,
    /** ACL inherited from the bucket when the object has none of its own. */
    val effectiveAcl: Acl?,
    /** Unsigned URL when the bucket is public-read, else null. */
    val publicUrl: String?,
    /** Image width x height when known (via image/info), else null. */
    val imageSize: Pair<Int, Int>?,
)

data class DeleteEstimate(val objectCount: Long, val totalBytes: Long, val versioningEnabled: Boolean?)

enum class ShareExpiry(val seconds: Long) { OneHour(3_600), OneDay(86_400), SevenDays(604_800) }

enum class LinkFormat { Url, Markdown, Html }

data class ShareRequest(
    val expirySeconds: Long?,          // null → public URL (only for public-read buckets)
    val format: LinkFormat,
    val customDomain: String? = null,
)

data class ShareLink(
    val url: String,
    /** url wrapped in the requested format. */
    val formatted: String,
    /** Epoch millis; null when it never expires. */
    val expiresAtMillis: Long?,
    /** Max seconds allowed for this account (7 days, or STS remaining time). */
    val maxExpirySeconds: Long,
)

// ---------- Transfers ----------

enum class TransferDirection { Upload, Download, Delete, Copy }

enum class TransferStatus { Queued, Running, Paused, WaitingForWifi, Failed, Completed, Cancelled }

data class TransferTask(
    val id: String,
    val direction: TransferDirection,
    val displayName: String,
    val bucket: BucketRef,
    /** Object key for single-object tasks, prefix for folder tasks. */
    val key: String,
    /** content:// or file:// for uploads; saved MediaStore Uri for finished downloads. */
    val localUri: String?,
    val totalBytes: Long,
    val doneBytes: Long,
    val bytesPerSecond: Long,
    val partsDone: Int?,
    val partsTotal: Int?,
    val status: TransferStatus,
    val error: UiError?,
    /** Formatted link copied to the clipboard after upload, if any. */
    val copiedLink: String?,
    val createdAtMillis: Long,
    val finishedAtMillis: Long?,
)

data class UploadItem(val uri: String, val displayName: String, val size: Long, val mimeType: String?)

enum class NamingRule { Keep, Timestamp, Random }
enum class ConflictPolicy { AutoRename, Overwrite, Skip }

data class UploadOptions(
    val naming: NamingRule = NamingRule.Keep,
    val conflict: ConflictPolicy = ConflictPolicy.AutoRename,
    val storageClass: StorageClass = StorageClass.Standard,
    val compressImages: Boolean = false,
    /** Null: don't copy a link after upload. */
    val copyLinkFormat: LinkFormat? = LinkFormat.Markdown,
)

// ---------- Settings ----------

enum class ThemeMode { System, Light, Dark }

data class AppSettings(
    val biometricLock: Boolean = false,
    val autoLockMinutes: Int = 1,
    val bigDownloadWifiOnly: Boolean = true,
    val wifiOnlyThresholdMb: Int = 200,
    val concurrentTransfers: Int = 3,
    val showThumbnails: Boolean = true,
    val downloadConfirmMb: Int = 500,
    val defaultShareExpiry: ShareExpiry = ShareExpiry.OneDay,
    val defaultLinkFormat: LinkFormat = LinkFormat.Url,
    val customDomain: String? = null,
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    val uploadOptions: UploadOptions = UploadOptions(),
    val lastUploadLocation: Location? = null,
    val sortOrder: SortOrder = SortOrder(),
    val gridColumns: Int = 3,
)

// ---------- Errors ----------

enum class ErrorKind {
    Network, AccessDenied, InvalidCredentials, CredentialsExpired, NotFound,
    ClockSkew, AlreadyExists, ArchiveNotRestored, Cancelled, Server, Unknown,
}

/** What the UI shows: what happened (title), why (message + code), and whether retry can help. */
data class UiError(
    val kind: ErrorKind,
    val title: String,
    val message: String,
    val code: String? = null,
    val requestId: String? = null,
    val retryable: Boolean = false,
    /** For AccessDenied: a ready-to-copy RAM policy JSON granting the missing action. */
    val suggestedPolicy: String? = null,
)
