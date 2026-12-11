package app.yunxia.core.oss

enum class OssErrorKind {
    /** No connection, DNS failure, connection reset. Retrying later can work. */
    Network,
    Timeout,
    /** AccessDenied: the RAM policy does not allow this action. Retrying cannot work. */
    AccessDenied,
    /** InvalidAccessKeyId */
    InvalidAccessKey,
    /** SignatureDoesNotMatch: usually a wrong AccessKey Secret. */
    SignatureMismatch,
    /** STS SecurityTokenExpired / InvalidSecurityToken */
    TokenExpired,
    NoSuchBucket,
    NoSuchKey,
    /** FileAlreadyExists, returned when x-oss-forbid-overwrite is set. */
    ObjectAlreadyExists,
    /** RequestTimeTooSkewed: device clock is off by more than 15 minutes. */
    ClockSkew,
    /** InvalidObjectState: archive object that has not been restored. */
    ArchiveNotRestored,
    Cancelled,
    /** 5xx from OSS. */
    Server,
    Unknown,
}

class OssException(
    val kind: OssErrorKind,
    /** OSS error code, e.g. "AccessDenied". */
    val code: String? = null,
    message: String? = null,
    val requestId: String? = null,
    val httpStatus: Int? = null,
    /** Action that was denied, if OSS said so (e.g. "oss:PutObject"), for building a suggested RAM policy. */
    val deniedAction: String? = null,
    cause: Throwable? = null,
    /** Region hinted by OSS <Endpoint> when a bucket was addressed through the wrong region (e.g. "cn-shanghai"). */
    val endpointRegionHint: String? = null,
) : Exception(message ?: code ?: kind.name, cause) {
    val retryable: Boolean
        get() = kind == OssErrorKind.Network || kind == OssErrorKind.Timeout ||
            kind == OssErrorKind.Server || kind == OssErrorKind.ClockSkew
}
