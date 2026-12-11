package app.yunxia.core.data

import app.yunxia.core.data.internal.error.ErrorContext
import app.yunxia.core.data.internal.error.ErrorMapper
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ErrorMapperTest {

    @Test
    fun accessDenied_buildsPolicyForDeniedAction() {
        val e = OssException(
            OssErrorKind.AccessDenied, code = "AccessDenied", requestId = "REQ1", httpStatus = 403, deniedAction = "oss:PutObject",
        )
        val ui = ErrorMapper.map(e, ErrorContext(bucket = "photos", path = "2026/12/a.jpg", action = "oss:GetObject"))
        assertEquals(ErrorKind.AccessDenied, ui.kind)
        assertEquals("没有写入这个目录的权限", ui.title)
        assertTrue(ui.message.contains("oss:PutObject"))
        assertEquals("AccessDenied", ui.code)
        assertEquals("REQ1", ui.requestId)
        assertFalse(ui.retryable)
        val expected = """
            {
              "Version": "1",
              "Statement": [
                {
                  "Effect": "Allow",
                  "Action": [
                    "oss:PutObject"
                  ],
                  "Resource": [
                    "acs:oss:*:*:photos/2026/12/*"
                  ]
                }
              ]
            }
        """.trimIndent()
        assertEquals(expected, ui.suggestedPolicy)
    }

    @Test
    fun accessDenied_fallsBackToContextAction() {
        val ui = ErrorMapper.map(
            OssException(OssErrorKind.AccessDenied, code = "AccessDenied"),
            ErrorContext(bucket = "photos", path = "docs/", action = "oss:DeleteObject"),
        )
        assertEquals("没有删除这些文件的权限", ui.title)
        assertTrue(ui.suggestedPolicy!!.contains("\"oss:DeleteObject\""))
        assertTrue(ui.suggestedPolicy!!.contains("acs:oss:*:*:photos/docs/*"))
    }

    @Test
    fun accessDenied_listBucketsUsesWildcardResource() {
        val ui = ErrorMapper.map(OssException(OssErrorKind.AccessDenied), ErrorContext(action = "oss:ListBuckets"))
        assertTrue(ui.suggestedPolicy!!.contains("\"acs:oss:*:*:*\""))
        assertTrue(ui.message.contains("高级选项"))
    }

    @Test
    fun accessDenied_wrongRegionShowsRegionMismatchWithoutPolicy() {
        val ui = ErrorMapper.map(
            OssException(OssErrorKind.AccessDenied, code = "AccessDenied", endpointRegionHint = "cn-shanghai"),
            ErrorContext(bucket = "my-bucket", action = "oss:ListObjects"),
        )
        assertEquals(ErrorKind.Unknown, ui.kind)
        assertEquals("Bucket 所在地域不匹配", ui.title)
        assertTrue(ui.message.contains("cn-shanghai"))
        assertNull(ui.suggestedPolicy)
    }

    @Test
    fun expiredToken_asksForNewCredentials() {
        val ui = ErrorMapper.map(OssException(OssErrorKind.TokenExpired, code = "SecurityTokenExpired"))
        assertEquals(ErrorKind.CredentialsExpired, ui.kind)
        assertTrue(ui.message.contains("粘贴新的"))
        assertFalse(ui.retryable)
    }

    @Test
    fun clockSkew_isRetryableAndSaysCalibrated() {
        val ui = ErrorMapper.map(OssException(OssErrorKind.ClockSkew, code = "RequestTimeTooSkewed"))
        assertEquals(ErrorKind.ClockSkew, ui.kind)
        assertTrue(ui.message.contains("已自动校准时间，请重试"))
        assertTrue(ui.retryable)
    }

    @Test
    fun credentialErrors() {
        assertEquals(ErrorKind.InvalidCredentials, ErrorMapper.map(OssException(OssErrorKind.InvalidAccessKey)).kind)
        val sig = ErrorMapper.map(OssException(OssErrorKind.SignatureMismatch, code = "SignatureDoesNotMatch"))
        assertEquals(ErrorKind.InvalidCredentials, sig.kind)
        assertTrue(sig.title.contains("Secret"))
    }

    @Test
    fun networkAndServerAreRetryable() {
        assertTrue(ErrorMapper.map(OssException(OssErrorKind.Network)).retryable)
        assertTrue(ErrorMapper.map(OssException(OssErrorKind.Server, httpStatus = 503)).message.contains("503"))
        assertEquals(ErrorKind.Network, ErrorMapper.map(UnknownHostException("x")).kind)
        assertEquals("请求超时", ErrorMapper.map(SocketTimeoutException()).title)
    }

    @Test
    fun otherKinds() {
        assertEquals(ErrorKind.NotFound, ErrorMapper.map(OssException(OssErrorKind.NoSuchKey)).kind)
        assertEquals(ErrorKind.NotFound, ErrorMapper.map(OssException(OssErrorKind.NoSuchBucket), ErrorContext(bucket = "b")).kind)
        assertEquals(ErrorKind.AlreadyExists, ErrorMapper.map(OssException(OssErrorKind.ObjectAlreadyExists)).kind)
        assertEquals(ErrorKind.ArchiveNotRestored, ErrorMapper.map(OssException(OssErrorKind.ArchiveNotRestored)).kind)
        assertEquals(ErrorKind.Cancelled, ErrorMapper.map(OssException(OssErrorKind.Cancelled)).kind)
        assertNull(ErrorMapper.map(OssException(OssErrorKind.NoSuchKey)).suggestedPolicy)
    }

    @Test
    fun localIoErrors() {
        assertEquals(ErrorKind.NotFound, ErrorMapper.map(FileNotFoundException("gone")).kind)
        val io = ErrorMapper.map(IOException("磁盘已满"))
        assertTrue(io.message.contains("磁盘已满"))
        assertTrue(io.retryable)
    }

    @Test
    fun appExceptionPassesThrough() {
        val err = UiError(ErrorKind.Unknown, "t", "m")
        assertEquals(err, ErrorMapper.map(AppException(err)))
    }

    @Test
    fun kindFromCode() {
        assertEquals(OssErrorKind.AccessDenied, ErrorMapper.kindFromCode("AccessDenied"))
        assertEquals(OssErrorKind.ObjectAlreadyExists, ErrorMapper.kindFromCode("FileAlreadyExists"))
        assertEquals(OssErrorKind.Unknown, ErrorMapper.kindFromCode("Whatever"))
    }
}
