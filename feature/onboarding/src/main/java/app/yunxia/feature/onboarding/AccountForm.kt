package app.yunxia.feature.onboarding

import app.yunxia.core.data.AccountInput
import app.yunxia.core.data.CredentialType
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode

/** How long from now an STS token is assumed to stay valid, chosen by the user (optional). */
enum class StsExpiryChoice(val label: String, val millis: Long?) {
    Unknown("不填", null),
    OneHour("1 小时后", 3_600_000L),
    SixHours("6 小时后", 6 * 3_600_000L),
    TwelveHours("12 小时后", 12 * 3_600_000L),
}

/** Regions offered in the manual-bucket picker (display names come from `regionDisplayName`). */
val ManualRegionIds: List<String> = listOf(
    "cn-hangzhou", "cn-shanghai", "cn-nanjing", "cn-fuzhou", "cn-qingdao", "cn-beijing",
    "cn-zhangjiakou", "cn-huhehaote", "cn-wulanchabu", "cn-shenzhen", "cn-heyuan", "cn-guangzhou",
    "cn-chengdu", "cn-hongkong", "ap-southeast-1", "ap-southeast-3", "ap-southeast-5",
    "ap-northeast-1", "ap-south-1", "us-west-1", "us-east-1", "eu-central-1", "eu-west-1", "me-east-1",
)

/** Everything the user can type on the add-account screen. Pure data so it can be unit-tested. */
data class AccountForm(
    val type: CredentialType = CredentialType.AccessKey,
    val name: String = "",
    val accessKeyId: String = "",
    val accessKeySecret: String = "",
    val securityToken: String = "",
    val expiry: StsExpiryChoice = StsExpiryChoice.Unknown,
    val manualOnly: Boolean = false,
    val bucketName: String = "",
    /** Empty string means auto-detect via GetBucketLocation / endpoint hint. */
    val bucketRegion: String = "",
    val accelerate: Boolean = false,
) {
    /** Two forms with the same fingerprint would produce the same connection test (the name is irrelevant). */
    fun fingerprint(): AccountForm = copy(name = "")

    override fun toString() = "AccountForm(type=$type, manualOnly=$manualOnly, credentials=redacted)"
}

data class FormErrors(
    val accessKeyId: String? = null,
    val accessKeySecret: String? = null,
    val securityToken: String? = null,
    val bucketName: String? = null,
) {
    val credentialsValid: Boolean get() = accessKeyId == null && accessKeySecret == null && securityToken == null
    val isEmpty: Boolean get() = credentialsValid && bucketName == null
}

private val BucketNameRegex = Regex("^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$")

fun isValidBucketName(name: String): Boolean = BucketNameRegex.matches(name)

/**
 * Validates [form]. When [editing], blank secrets mean "keep the stored value", so AccessKey ID, Secret and
 * Security Token may all stay blank — but changing the key pair requires both halves.
 */
fun validate(form: AccountForm, editing: Boolean, storedType: CredentialType? = form.type): FormErrors {
    val id = form.accessKeyId.trim()
    val secret = form.accessKeySecret
    var idError: String? = null
    var secretError: String? = null
    var tokenError: String? = null
    var bucketError: String? = null

    if (editing && storedType == form.type) {
        if (form.type == CredentialType.Sts && (id.isNotEmpty() || secret.isNotEmpty()) && form.securityToken.isBlank()) {
            tokenError = "更新临时密钥时请同时填写 Security Token"
        }
        if (id.isEmpty() && secret.isNotEmpty()) idError = "修改密钥时请同时填写 AccessKey ID"
        if (id.isNotEmpty() && secret.isEmpty()) secretError = "修改密钥时请同时填写 AccessKey Secret"
    } else {
        if (id.isEmpty()) idError = "请填写 AccessKey ID"
        if (secret.isEmpty()) secretError = "请填写 AccessKey Secret"
        if (form.type == CredentialType.Sts && form.securityToken.isBlank()) tokenError = "请填写 Security Token"
    }
    if (idError == null && id.any { it.isWhitespace() }) idError = "AccessKey ID 不能包含空格"
    if (secretError == null && secret.any { it.isWhitespace() }) secretError = "AccessKey Secret 不能包含空格或换行"

    if (form.manualOnly) {
        val bucket = form.bucketName.trim()
        bucketError = when {
            bucket.isEmpty() -> "请填写 Bucket 名称"
            !isValidBucketName(bucket) -> "请填写 3 至 63 位小写字母、数字或短横线，首尾需为字母或数字。"
            else -> null
        }
    }
    return FormErrors(idError, secretError, tokenError, bucketError)
}

/**
 * Builds the repository input. [extraBuckets] are manual buckets of an edited account beyond the one shown in
 * the form; [existingExpiryMillis] is kept when the STS expiry field is left on 不填 while editing.
 */
fun buildInput(
    form: AccountForm,
    nowMillis: Long,
    extraBuckets: List<BucketRef> = emptyList(),
    existingExpiryMillis: Long? = null,
): AccountInput {
    val sts = form.type == CredentialType.Sts
    val keptExpiry = existingExpiryMillis.takeIf { form.securityToken.isBlank() }
    val buckets = if (form.manualOnly) {
        listOf(BucketRef(form.bucketName.trim(), form.bucketRegion)) + extraBuckets
    } else {
        null
    }
    return AccountInput(
        name = form.name.trim(),
        accessKeyId = form.accessKeyId.trim(),
        accessKeySecret = form.accessKeySecret,
        securityToken = if (sts) form.securityToken.trim() else null,
        stsExpiresAtMillis = if (sts) form.expiry.millis?.let { nowMillis + it } ?: keptExpiry else null,
        manualBuckets = buckets,
        endpointMode = if (form.accelerate) EndpointMode.Accelerate else EndpointMode.Public,
    )
}
