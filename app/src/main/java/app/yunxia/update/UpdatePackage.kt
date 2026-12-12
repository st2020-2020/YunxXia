package app.yunxia.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException

internal data class PackageIdentity(
    val name: String,
    val version: String?,
    val code: Long,
    val signers: Set<String>,
    val minSdk: Int,
)

internal fun validatePackage(
    installed: PackageIdentity,
    apk: PackageIdentity,
    expected: String,
    sdk: Int,
) {
    when {
        apk.name != installed.name -> throw UpdateFailure("安装包不属于云匣，已停止更新")
        apk.version != expected || apk.code <= installed.code -> throw UpdateFailure("安装包版本不符，请重新检查更新")
        apk.minSdk > sdk -> throw UpdateFailure("当前 Android 版本不支持此更新")
        installed.signers.isEmpty() || apk.signers != installed.signers ->
            throw UpdateFailure("签名与已安装的云匣不一致，已停止更新")
    }
}

@Suppress("DEPRECATION")
private fun PackageInfo.identity(): PackageIdentity {
    val signers = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    return PackageIdentity(
        packageName, versionName, PackageInfoCompat.getLongVersionCode(this),
        signers?.map { it.toCharsString() }?.toSet().orEmpty(), applicationInfo?.minSdkVersion ?: Int.MAX_VALUE,
    )
}

/** A partial download never lives in a FileProvider root. Re-read even a previously verified APK before handoff. */
internal class UpdatePackage(private val context: Context) {
    private val root = File(context.cacheDir, "app-updates")
    private val partial = File(root, "download.part")
    private val ready = File(root, "ready")
    val apk = File(ready, "yunxia.apk")

    fun clear() {
        partial.delete()
        apk.delete()
    }

    fun stagingFile(size: Long): File {
        clear()
        if (!ready.isDirectory && !ready.mkdirs()) throw UpdateFailure("无法创建下载目录")
        val storage = context.getSystemService(StorageManager::class.java)
        val available = try {
            storage.getAllocatableBytes(storage.getUuidForPath(root))
        } catch (_: IOException) {
            StatFs(root.path).availableBytes
        }
        // Leave enough room for Android to stage its own copy of the package.
        if (available < size * 2) {
            throw UpdateFailure("存储空间不足，请清理后重试")
        }
        return partial
    }

    fun publish(release: Release) {
        verifyIdentity(partial, release)
        if (!partial.renameTo(apk)) throw UpdateFailure("无法保存安装包，请重新下载")
    }

    fun verify(record: UpdateRecord) {
        val release = checkNotNull(record.release)
        if (!apk.isFile || apk.length() != release.size ||
            apk.inputStream().use { copyAndHash(it, null, release.size) } != record.verifiedHash
        ) throw UpdateFailure("安装包已失效，请重新下载")
        verifyIdentity(apk, release)
    }

    @Suppress("DEPRECATION")
    private fun verifyIdentity(file: File, release: Release) {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES
        val pm = context.packageManager
        val installed = pm.getPackageInfo(context.packageName, flags).identity()
        val candidate = pm.getPackageArchiveInfo(file.path, flags)?.identity()
            ?: throw UpdateFailure("无法识别安装包，请重新下载")
        validatePackage(installed, candidate, release.version, Build.VERSION.SDK_INT)
    }

    fun installIntent(): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
