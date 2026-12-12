package app.yunxia.core.data.internal.transfer

import app.yunxia.core.data.AppException
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.TransferDirection
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.UiError
import app.yunxia.core.data.internal.transfer.db.TransferEntity
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.DeleteResult
import app.yunxia.core.oss.ListPage
import app.yunxia.core.oss.ObjectEntry
import app.yunxia.core.oss.ObjectMeta
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import app.yunxia.core.oss.OssGateway
import app.yunxia.core.oss.ProgressListener
import app.yunxia.core.oss.StorageClass
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.Proxy

class CopyOperationTest {
    @get:Rule val directory = TemporaryFolder()
    private val bucket = BucketRef("photos", "cn-shanghai")
    private val gateway = TestGateway()
    private var payload = CopyPayload(listOf(CopySpecDto("old/a", "new/a")), deleteSource = true)

    /** Every attempt uses a new executor, just like a restarted worker. */
    private fun attempt() = runBlocking {
        CopyOperation(gateway, bucket, directory.root).execute(
            payload, ProgressSink(0, 0),
            prepareCleanup = { payload = payload.copy(readyToDelete = true) },
            checkRunning = { check(payload.readyToDelete) },
        )
    }

    @Test fun identicalPreexistingTargetDoesNotProveOwnership() {
        gateway.add("old/a")
        gateway.add("new/a")
        repeat(2) {
            val error = assertThrows(AppException::class.java) { attempt() }
            assertEquals(ErrorKind.AlreadyExists, error.error.kind)
        }
        assertFalse(payload.readyToDelete)
        assertTrue(gateway.deleteAttempts.isEmpty())
        assertTrue(gateway.objects.containsKey("old/a"))
    }

    @Test fun cleanupOnlyRetryAfterAccessDenied() {
        gateway.add("old/a")
        gateway.denied = "old/a"
        val error = assertThrows(AppException::class.java) { attempt() }
        assertEquals(ErrorKind.AccessDenied, error.error.kind)
        assertTrue(error.error.message.contains("oss:DeleteObject"))
        assertTrue(payload.readyToDelete)
        assertEquals(setOf("old/a", "new/a"), gateway.objects.keys)
        gateway.denied = null
        attempt()
        assertEquals(listOf("old/a"), gateway.copied)
        assertEquals(setOf("new/a"), gateway.objects.keys)
    }

    @Test fun changedSourceAndTargetAreProtectedEvenWhenBytesMatch() {
        gateway.add("old/a")
        gateway.denied = "old/a"
        assertThrows(AppException::class.java) { attempt() }
        gateway.denied = null
        for (key in listOf("old/a", "new/a")) {
            val original = gateway.objects.getValue(key)
            gateway.objects[key] = original.copy(lastModifiedMillis = 12_000)
            assertThrows(AppException::class.java) { attempt() }
            gateway.objects[key] = original.copy(eTag = "replacement", crc64 = "099")
            assertThrows(AppException::class.java) { attempt() }
            gateway.objects[key] = original
        }
        gateway.objects.remove("new/a")
        assertThrows(AppException::class.java) { attempt() }
        assertEquals(listOf("old/a"), gateway.deleteAttempts)
        assertTrue(gateway.objects.containsKey("old/a"))
    }

    @Test fun interruptedFolderCopyNeverIncludesNewFilesOrRemovesRecreatedSources() {
        payload = CopyPayload(listOf(CopySpecDto("old/", "new/")), deleteSource = true)
        gateway.add("old/a")
        gateway.add("old/b")
        gateway.copyFailure = "old/b"
        assertThrows(AppException::class.java) { attempt() }
        assertFalse(payload.readyToDelete)
        assertTrue(gateway.deleteAttempts.isEmpty())
        gateway.add("old/c")
        gateway.copyFailure = null
        gateway.denied = "old/b"
        assertThrows(AppException::class.java) { attempt() }
        assertTrue(payload.readyToDelete)
        assertFalse(gateway.objects.containsKey("old/a"))
        gateway.add("old/a")
        gateway.denied = null
        attempt()
        assertEquals(1, gateway.listCalls)
        assertEquals(listOf("old/a", "old/b"), gateway.copied)
        assertEquals(listOf("old/a", "old/b", "old/b"), gateway.deleteAttempts)
        assertEquals(setOf("old/a", "old/c", "new/a", "new/b"), gateway.objects.keys)
    }

    @Test fun missingReceiptsFailClosed() {
        gateway.add("old/a")
        gateway.denied = "old/a"
        assertThrows(AppException::class.java) { attempt() }
        assertTrue(directory.root.resolve("receipts").deleteRecursively())
        gateway.denied = null
        assertThrows(AppException::class.java) { attempt() }
        assertEquals(listOf("old/a"), gateway.copied)
        assertEquals(listOf("old/a"), gateway.deleteAttempts)
    }

    @Test fun lostDeleteResponseResumesWithoutDeletingAgain() {
        gateway.add("old/a")
        gateway.lostResponse = true
        val failure = assertThrows(AppException::class.java) { attempt() }
        assertEquals(ErrorKind.Network, failure.error.kind)
        attempt()
        assertEquals(setOf("new/a"), gateway.objects.keys)
        assertEquals(listOf("old/a"), gateway.deleteAttempts)
        assertEquals(listOf("old/a"), gateway.copied)
    }

    @Test fun emptyFolderMarkerAndMultipartCrcAreHandled() {
        payload = CopyPayload(listOf(CopySpecDto("old/", "new/")), deleteSource = true)
        gateway.add("old/")
        gateway.multipart = true
        attempt()
        assertEquals(setOf("new/"), gateway.objects.keys)
    }

    @Test fun copyNeverDeletesSource() {
        gateway.add("old/a")
        payload = payload.copy(deleteSource = false)
        attempt()
        attempt()
        assertEquals(setOf("old/a", "new/a"), gateway.objects.keys)
        assertEquals(listOf("old/a"), gateway.copied)
        assertTrue(gateway.deleteAttempts.isEmpty())
    }

    @Test fun legacyPayloadKeepsDirectionAndExposesOnlyTransientOfflineState() {
        val old = TransferEntity(
            "id", "account", null, "Copy", "file", "bucket", "region", "old/b", null, null,
            10, 5, 8, 0, 1, "Running", null, null,
            """{"specs":[{"sourceKey":"old/a","targetKey":"old/b"}],"deleteSource":true}""", false, 0, null,
        )
        assertEquals(TransferDirection.Rename, old.toTask().direction)
        assertFalse(old.toTask().pendingSourceDelete)
        assertEquals(listOf("old/a"), old.toTask().sourceKeys)
        assertEquals(TransferStatus.WaitingForNetwork, old.toTask(false).status)
        assertEquals(0L, old.toTask(false).bytesPerSecond)
        assertEquals(TransferStatus.Running, old.toTask(true).status)
        assertEquals(TransferStatus.Paused, old.copy(status = "Paused").toTask(false).status)
        val move = old.copy(payloadJson = old.payloadJson!!.replace("old/b", "new/b"))
        assertEquals(TransferDirection.Move, move.toTask().direction)
        assertEquals(TransferDirection.Copy, old.copy(payloadJson = old.payloadJson.replace("true", "false")).toTask().direction)
        assertNotNull(old.copy(direction = "Upload", batchId = "batch").toTask().batchId)
    }

    @Test fun onlyTransientConnectionFailuresWaitAndRetry() {
        val error = UiError(ErrorKind.Network, "网络中断", "")
        assertTrue(waitForConnection(error, online = false, attempt = 4))
        assertTrue(waitForConnection(error, online = true, attempt = 1))
        assertFalse(waitForConnection(error, online = true, attempt = 2))
        assertFalse(waitForConnection(error.copy(kind = ErrorKind.AccessDenied), online = false, attempt = 0))
    }

    @Test fun changingAccountOrRemovingItRejectsStaleUploads() {
        checkUploadAccount("A", "A")
        checkUploadAccount(null, "B")
        assertThrows(AppException::class.java) { checkUploadAccount("A", "B") }
        assertThrows(AppException::class.java) { checkUploadAccount("A", null) }
        assertTrue(overlaps("photos/", "photos/2026/a"))
        assertFalse(overlaps("photos/", "photos2/a"))
    }

    private class TestGateway : OssGateway by unsupportedGateway() {
        val objects = linkedMapOf<String, ObjectMeta>()
        val copied = mutableListOf<String>()
        val deleteAttempts = mutableListOf<String>()
        var denied: String? = null
        var copyFailure: String? = null
        var lostResponse = false
        var multipart = false
        var listCalls = 0

        fun add(key: String) {
            objects[key] = ObjectMeta(
                key, if (key.endsWith('/')) 0 else 10, null, 1000, "tag", "123",
                StorageClass.Standard, emptyMap(), null,
            )
        }

        override suspend fun headObject(bucket: BucketRef, key: String) =
            objects[key] ?: throw OssException(OssErrorKind.NoSuchKey)

        override suspend fun listObjects(
            bucket: BucketRef, prefix: String, delimiter: String?, continuationToken: String?, maxKeys: Int,
        ): ListPage {
            listCalls++
            val entries = objects.values.filter { it.key != prefix && it.key.startsWith(prefix) }.map {
                ObjectEntry(it.key, it.size, it.lastModifiedMillis, it.eTag, it.storageClass)
            }
            return ListPage(emptyList(), entries, null)
        }

        override suspend fun copyObject(
            bucket: BucketRef, sourceKey: String, targetKey: String, forbidOverwrite: Boolean, onProgress: ProgressListener?,
        ) {
            check(forbidOverwrite)
            if (targetKey in objects) throw OssException(OssErrorKind.ObjectAlreadyExists)
            if (sourceKey == copyFailure) throw OssException(OssErrorKind.Network)
            val source = objects.getValue(sourceKey)
            copied += sourceKey
            objects[targetKey] = source.copy(key = targetKey, lastModifiedMillis = 2000, eTag = if (multipart) "new-tag" else source.eTag)
        }

        override suspend fun deleteObjects(bucket: BucketRef, keys: List<String>): DeleteResult {
            val key = keys.single()
            deleteAttempts += key
            if (key == denied) return DeleteResult(emptyList(), mapOf(key to "AccessDenied"))
            objects.remove(key)
            if (lostResponse) throw OssException(OssErrorKind.Network)
            return DeleteResult(keys, emptyMap())
        }
    }

    companion object {
        /** Any unrelated network or SDK call is a test failure. */
        private fun unsupportedGateway() = Proxy.newProxyInstance(
            OssGateway::class.java.classLoader, arrayOf(OssGateway::class.java),
        ) { _, method, _ -> error("Unexpected OSS call: ${method.name}") } as OssGateway
    }
}
