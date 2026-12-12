package app.yunxia.feature.onboarding

import app.yunxia.core.data.CredentialType
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountFormTest {
    private val ak = AccountForm(accessKeyId = "LTAI5tabc", accessKeySecret = "s3cret")

    @Test fun validAccessKeyHasNoErrors() = assertTrue(validate(ak, editing = false).isEmpty)

    @Test fun emptyFieldsReportInlineMessages() {
        val e = validate(AccountForm(), editing = false)
        assertEquals("请填写 AccessKey ID", e.accessKeyId)
        assertEquals("请填写 AccessKey Secret", e.accessKeySecret)
        assertNull(e.securityToken)
    }

    @Test fun stsRequiresToken() {
        val f = ak.copy(type = CredentialType.Sts)
        assertNotNull(validate(f, false).securityToken)
        assertTrue(validate(f.copy(securityToken = "tok"), false).isEmpty)
    }

    @Test fun whitespaceInKeysIsRejected() {
        assertNotNull(validate(ak.copy(accessKeyId = "LTAI 5t"), false).accessKeyId)
        assertNotNull(validate(ak.copy(accessKeySecret = "a\nb"), false).accessKeySecret)
    }

    @Test fun editingAllowsBlankSecrets() {
        assertTrue(validate(AccountForm(type = CredentialType.Sts), editing = true).isEmpty)
    }

    @Test fun editingChangingKeyNeedsBothHalves() {
        assertNotNull(validate(AccountForm(accessKeyId = "LTAI5t"), true).accessKeySecret)
        assertNotNull(validate(AccountForm(accessKeySecret = "x"), true).accessKeyId)
    }

    @Test fun bucketNameRules() {
        assertTrue(isValidBucketName("my-bucket-01"))
        assertFalse(isValidBucketName("ab"))
        assertFalse(isValidBucketName("My-Bucket"))
        assertFalse(isValidBucketName("-bucket"))
        assertFalse(isValidBucketName("bucket-"))
        assertFalse(isValidBucketName("a".repeat(64)))
        assertTrue(isValidBucketName("a".repeat(63)))
    }

    @Test fun manualBucketIsValidatedOnlyWhenEnabled() {
        assertTrue(validate(ak.copy(bucketName = "!!"), false).isEmpty)
        assertEquals("请填写 Bucket 名称", validate(ak.copy(manualOnly = true), false).bucketName)
        assertNotNull(validate(ak.copy(manualOnly = true, bucketName = "Bad_Name"), false).bucketName)
    }

    @Test fun fingerprintIgnoresName() {
        assertEquals(ak.copy(name = "a").fingerprint(), ak.copy(name = "b").fingerprint())
        assertTrue(ak.fingerprint() != ak.copy(accessKeySecret = "other").fingerprint())
    }

    @Test fun buildInputForAccessKeyDropsStsFields() {
        val input = buildInput(ak.copy(name = " 博客 ", securityToken = "ignored"), nowMillis = 1_000)
        assertEquals("博客", input.name)
        assertNull(input.securityToken)
        assertNull(input.stsExpiresAtMillis)
        assertNull(input.manualBuckets)
        assertEquals(EndpointMode.Public, input.endpointMode)
    }

    @Test fun buildInputForStsComputesExpiryAndManualBucket() {
        val f = ak.copy(
            type = CredentialType.Sts, securityToken = " tok ", expiry = StsExpiryChoice.OneHour,
            manualOnly = true, bucketName = "photos", bucketRegion = "cn-beijing", accelerate = true,
        )
        val input = buildInput(f, nowMillis = 1_000, extraBuckets = listOf(BucketRef("b2", "cn-shanghai")))
        assertEquals("tok", input.securityToken)
        assertEquals(3_601_000L, input.stsExpiresAtMillis)
        assertEquals(listOf(BucketRef("photos", "cn-beijing"), BucketRef("b2", "cn-shanghai")), input.manualBuckets)
        assertEquals(EndpointMode.Accelerate, input.endpointMode)
    }

    @Test fun buildInputKeepsExistingExpiryWhenUnset() {
        val f = AccountForm(type = CredentialType.Sts)
        assertEquals(42L, buildInput(f, 0, existingExpiryMillis = 42L).stsExpiresAtMillis)
    }

    @Test fun manualBucketDefaultsToAutoDetectRegion() {
        val f = ak.copy(manualOnly = true, bucketName = "my-bucket")
        assertEquals("", f.bucketRegion)
        assertEquals(listOf(BucketRef("my-bucket", "")), buildInput(f, nowMillis = 0L).manualBuckets)
    }

    @Test fun newTokenDoesNotInheritAnExpiredReminder() {
        val f = AccountForm(type = CredentialType.Sts, securityToken = "replacement")
        assertNull(buildInput(f, 10_000, existingExpiryMillis = 42L).stsExpiresAtMillis)
        assertNotNull(validate(f.copy(securityToken = "", accessKeyId = "new", accessKeySecret = "new"), true).securityToken)
    }
}
