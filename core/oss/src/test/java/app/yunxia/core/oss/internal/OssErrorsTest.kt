package app.yunxia.core.oss.internal

import app.yunxia.core.oss.OssErrorKind
import com.alibaba.sdk.android.oss.ClientException
import com.alibaba.sdk.android.oss.ServiceException
import com.alibaba.sdk.android.oss.exception.InconsistentException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class OssErrorsTest {

    @Test
    fun serviceCodes() {
        val cases = mapOf(
            "AccessDenied" to OssErrorKind.AccessDenied,
            "InvalidAccessKeyId" to OssErrorKind.InvalidAccessKey,
            "SignatureDoesNotMatch" to OssErrorKind.SignatureMismatch,
            "SecurityTokenExpired" to OssErrorKind.TokenExpired,
            "InvalidSecurityToken" to OssErrorKind.TokenExpired,
            "NoSuchBucket" to OssErrorKind.NoSuchBucket,
            "NoSuchKey" to OssErrorKind.NoSuchKey,
            "FileAlreadyExists" to OssErrorKind.ObjectAlreadyExists,
            "RequestTimeTooSkewed" to OssErrorKind.ClockSkew,
            "InvalidObjectState" to OssErrorKind.ArchiveNotRestored,
            "InternalError" to OssErrorKind.Unknown,
        )
        for ((code, kind) in cases) assertEquals(code, kind, OssErrors.kindFor(code, 400))
        assertEquals(OssErrorKind.Server, OssErrors.kindFor("InternalError", 500))
        assertEquals(OssErrorKind.Server, OssErrors.kindFor(null, 503))
    }

    @Test
    fun headWithoutBodyMapsByStatus() {
        assertEquals(OssErrorKind.NoSuchKey, OssErrors.kindFor(null, 404, hasKey = true))
        assertEquals(OssErrorKind.NoSuchBucket, OssErrors.kindFor(null, 404, hasKey = false))
        assertEquals(OssErrorKind.AccessDenied, OssErrors.kindFor(null, 403))
        assertEquals(OssErrorKind.Unknown, OssErrors.kindFor(null, 400))
    }

    @Test
    fun serviceException_fieldsAndDeniedActionFallback() {
        val raw = "<?xml version=\"1.0\"?><Error><Code>AccessDenied</Code><Message>You have no right to access this object.</Message>" +
            "<RequestId>5C3D9175B6FC201293AD****</RequestId></Error>"
        val se = ServiceException(403, "You have no right to access this object.", "AccessDenied", "5C3D9175B6FC201293AD****", "host", raw, "0003-00000001")
        val e = OssErrors.from(se, OssActions.PUT_OBJECT)
        assertEquals(OssErrorKind.AccessDenied, e.kind)
        assertEquals("AccessDenied", e.code)
        assertEquals("5C3D9175B6FC201293AD****", e.requestId)
        assertEquals(403, e.httpStatus)
        assertEquals("oss:PutObject", e.deniedAction)
        assertFalse(e.retryable)
    }

    @Test
    fun deniedActionTakenFromMessageWhenPresent() {
        val e = OssErrors.service(
            "AccessDenied", "You are not authorized to do this action. You should be authorized by RAM. Action: oss:ListObjects",
            "rid", 403, null, OssActions.GET_OBJECT,
        )
        assertEquals("oss:ListObjects", e.deniedAction)
        val other = OssErrors.service("NoSuchKey", "gone", "rid", 404, null, OssActions.GET_OBJECT)
        assertNull(other.deniedAction)
    }

    @Test
    fun headServiceExceptionWithoutCode() {
        val se = ServiceException(404, null, null, "rid-1", null, null)
        val e = OssErrors.from(se, OssActions.GET_OBJECT)
        assertEquals(OssErrorKind.NoSuchKey, e.kind)
        assertEquals("HTTP 404", e.code)
        assertEquals("rid-1", e.requestId)
    }

    @Test
    fun serverErrorIsRetryable() {
        val e = OssErrors.from(ServiceException(502, "Bad Gateway", "", "r", null, null), null)
        assertEquals(OssErrorKind.Server, e.kind)
        assertTrue(e.retryable)
    }

    @Test
    fun clientExceptions() {
        assertEquals(OssErrorKind.Cancelled, OssErrors.from(ClientException("Task is cancelled!", null, true), null).kind)
        assertEquals(OssErrorKind.Timeout, OssErrors.from(ClientException("t", SocketTimeoutException("timeout")), null).kind)
        assertEquals(OssErrorKind.Network, OssErrors.from(ClientException("dns", UnknownHostException("oss")), null).kind)
        assertEquals(OssErrorKind.Network, OssErrors.from(ClientException("tls", SSLHandshakeException("x")), null).kind)
        assertEquals(OssErrorKind.Network, OssErrors.from(ClientException("io", IOException("reset")), null).kind)
        assertEquals(OssErrorKind.Cancelled, OssErrors.from(IOException("Canceled"), null).kind)
        assertEquals(OssErrorKind.Unknown, OssErrors.from(ClientException("odd", IllegalStateException("x")), null).kind)
        val crc = OssErrors.from(ClientException("crc", InconsistentException(1L, 2L, "rid")), null)
        assertEquals(OssErrorKind.Network, crc.kind)
        assertEquals("InconsistentCRC", crc.code)
    }

    @Test
    fun sdkFailureUnwrapsAndCarriesSkewTime() {
        val raw = "<Error><Code>RequestTimeTooSkewed</Code><Message>The difference between the request time and the current time is too large.</Message>" +
            "<RequestTime>2024-12-03T03:00:00.000Z</RequestTime><ServerTime>2024-12-03T03:44:20.000Z</ServerTime></Error>"
        val se = ServiceException(403, "skew", "RequestTimeTooSkewed", "r", null, raw)
        val failure = SdkFailure(se)
        assertEquals(1_733_197_460_000L, skewServerTime(failure))
        assertEquals(OssErrorKind.ClockSkew, mapSdkFailure(failure, null).kind)
        assertNull(skewServerTime(SdkFailure(ServiceException(403, "x", "AccessDenied", "r", null, raw))))
    }

    @Test
    fun endpointHintFromWrongRegionError() {
        val body = "<Error><Code>AccessDenied</Code><Message>The bucket you are attempting to access must be addressed using the specified endpoint. " +
            "Please send all future requests to this endpoint.</Message><Bucket>b</Bucket><Endpoint>oss-cn-beijing.aliyuncs.com</Endpoint></Error>"
        assertEquals("cn-beijing", OssErrors.endpointRegionHint(body))
        val e = OssErrors.service("AccessDenied", "wrong endpoint", "rid", 403, body, OssActions.LIST_OBJECTS)
        assertEquals("cn-beijing", e.endpointRegionHint)
        assertNull(e.deniedAction)
        assertNull(OssErrors.endpointRegionHint("<Error><Code>AccessDenied</Code></Error>"))
        assertNull(OssErrors.endpointRegionHint(null))
    }
}
