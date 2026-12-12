package app.yunxia.feature.onboarding

import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.format.regionDisplayName

internal data class ConnectionNotice(
    val title: String,
    val description: String,
    val confirmed: Boolean = false,
    val error: UiError? = null,
)

/** Listing spaces, listing a directory, and downloading an object are three different permissions. */
internal fun AddAccountUiState.connectionNotice(): ConnectionNotice? {
    saveError?.let { return ConnectionNotice("保存失败", it.message, error = it) }
    val result = testResult ?: return null
    if (!result.ok) {
        val error = result.error
        val (title, detail) = when {
            canSwitchToManualBucket -> "无法列出全部空间" to "已保留填写的凭证。改为指定空间，填写你有权访问的空间名即可继续。"
            canDetectRegion -> "空间所在地域不匹配" to
                ("此空间位于" + regionDisplayName(result.regionHint.orEmpty()) + "，可自动检测后重试。")
            error?.kind == ErrorKind.CredentialsExpired ->
                "临时凭证已过期" to "更新 AccessKey 和 Security Token 后可继续测试。"
            error?.kind == ErrorKind.NotFound -> "未找到此空间" to "请检查空间名称和所在地域。"
            error?.kind == ErrorKind.Network -> "网络连接失败" to "已保留填写的内容，请检查网络后重试。"
            error == null || error.kind == ErrorKind.Unknown -> "连接失败" to "请检查网络、空间名称和访问凭证后重试。"
            else -> error.title to error.message
        }
        return ConnectionNotice(title, detail, error = error)
    }
    val bucket = result.testedBucket
    val region = bucket?.region?.let { regionDisplayName(it) + " · " }.orEmpty()
    val found = "找到 " + result.bucketCount + " 个空间"
    return when {
        result.canListBuckets && result.bucketCount == 0 ->
            ConnectionNotice("未发现空间", "已验证列出空间的权限，此账号下暂无可列出的空间。")
        !result.canReadObjects -> {
            val subject = when {
                bucket != null -> "「" + bucket.name + "」"
                result.bucketCount > 1 -> "部分空间"
                else -> "指定空间"
            }
            ConnectionNotice(
                if (result.canListBuckets) found else "文件列表访问受限",
                "无法列出" + subject + "的文件。可保存账号使用已获授权的功能，或补充权限后重新测试。",
                error = result.listError,
            )
        }
        result.canListBuckets -> ConnectionNotice(
            found, if (bucket == null) "已验证一个空间的文件列表读取权限。"
            else "已验证「" + bucket.name + "」的文件列表读取权限。", confirmed = true,
        )
        else -> ConnectionNotice(
            if (result.bucketCount > 1) "可以访问 " + result.bucketCount + " 个空间"
            else "可以访问 " + (bucket?.name ?: form.bucketName.trim()),
            region + "已验证文件列表读取权限。", confirmed = true,
        )
    }
}
