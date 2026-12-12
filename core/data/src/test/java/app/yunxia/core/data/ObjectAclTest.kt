package app.yunxia.core.data

import app.yunxia.core.data.internal.bucket.isPublic
import app.yunxia.core.data.internal.bucket.resolveObjectAcl
import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectAclTest {
    @Test fun explicitFileAclAlwaysWins() = runTest {
        for (acl in listOf(Acl.Private, Acl.PublicRead, Acl.PublicReadWrite)) {
            var bucketRead = false
            val actual = resolveObjectAcl({ acl }) {
                bucketRead = true
                if (acl == Acl.Private) Acl.PublicRead else Acl.Private
            }
            assertEquals(acl, actual)
            assertFalse(bucketRead)
            assertEquals(acl != Acl.Private, actual.isPublic())
        }
    }

    @Test fun inheritedAclUsesCurrentBucketAndNeverAssumesPrivate() = runTest {
        assertTrue(resolveObjectAcl({ Acl.Default }, { Acl.PublicRead }).isPublic())
        assertEquals(Acl.Private, resolveObjectAcl({ Acl.Default }, { Acl.Private }))
        assertNull(resolveObjectAcl({ Acl.Default }, { Acl.Default }))
        assertNull(resolveObjectAcl({ Acl.Default }, { Acl.Unknown }))
        assertNull(resolveObjectAcl({ Acl.Default }, { throw OssException(OssErrorKind.AccessDenied) }))
    }

    @Test fun unverifiedObjectIsNotReplacedByPublicBucket() = runTest {
        assertNull(resolveObjectAcl({ Acl.Unknown }, { Acl.PublicRead }))
        assertNull(resolveObjectAcl({ throw OssException(OssErrorKind.AccessDenied) }, { Acl.PublicRead }))
        assertNull(resolveObjectAcl({ throw OssException(OssErrorKind.Network) }, { Acl.PublicRead }))
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsRespected() = runTest {
        resolveObjectAcl({ Acl.Default }, { throw CancellationException() })
    }
}
