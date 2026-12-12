package app.yunxia.update

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class GitHubTest {
    @get:Rule val temp = TemporaryFolder()
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val release = Release("0.5.0-beta", 3, hash, true, "说明")
    private val requests = mutableListOf<Request>()

    private fun source(handler: (Request) -> Response.Builder) = GitHub(
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests.add(request)
            handler(request).request(request).protocol(Protocol.HTTP_1_1).message("test").build()
        }.build(),
    )

    private fun response(body: String) = Response.Builder().code(200).body(body.toResponseBody())
    private fun redirect(to: String) = response("").code(302).header("Location", to)

    @Test fun readsReleaseListAndDownloadsFromGitHubWithNoCredentials() = runBlocking {
        val source = source { req ->
            when (req.url.toString()) {
                RELEASES_API -> response("""[
                    {"tag_name":"v0.5.0-beta","prerelease":true,"draft":false,"body":"说明","assets":[
                        {"state":"uploaded","name":"${release.apkName}","size":3,"digest":"sha256:$hash"},
                        {"state":"uploaded","name":"${release.apkName}.sha256","size":90}
                    ]}
                ]""")
                release.apkUrl + ".sha256" -> response("$hash  ${release.apkName}\n")
                release.apkUrl -> redirect("https://release-assets.githubusercontent.com/abc")
                "https://release-assets.githubusercontent.com/abc" -> response("abc")
                else -> error("Unexpected URL")
            }
        }
        val latest = source.latest("0.4.5-beta")
        assertEquals(release, latest)
        val dest = temp.newFile()
        val progress = mutableListOf<Long>()
        assertEquals(hash, source.download(checkNotNull(latest), dest, progress::add))
        assertEquals("abc", dest.readText())
        assertEquals(listOf(3L), progress)
        assertEquals(4, requests.size)
        assertTrue(requests.all { it.header("Authorization") == null && it.header("Cookie") == null })
    }

    @Test fun doesNotFollowUntrustedRedirectsOrRedirectTheApi() {
        val bad = listOf(
            "https://github.com.evil.example/a", "http://github.com/a",
            "https://github.com:444/a", "https://wrong@github.com/download",
        )
        bad.forEach {
            assertFalse(trustedAsset(it.toHttpUrl()))
            requests.clear()
            assertThrows(UpdateFailure::class.java) {
                runBlocking { source { _ -> redirect(it) }.download(release, temp.newFile()) {} }
            }
            assertEquals(1, requests.size)
        }
        requests.clear()
        assertThrows(UpdateFailure::class.java) {
            runBlocking { source { redirect(release.apkUrl) }.latest("0.4.5-beta") }
        }
        assertEquals(1, requests.size)
    }

    @Test fun boundedHeadersPayloadAndRedirectLoop() {
        assertThrows(UpdateFailure::class.java) {
            runBlocking { source { response("x".repeat(513)) }.download(release, temp.newFile()) {} }
        }
        assertEquals(1, requests.size)
        requests.clear()
        assertThrows(UpdateFailure::class.java) {
            runBlocking { source { redirect(release.apkUrl) }.download(release, temp.newFile()) {} }
        }
        assertEquals(5, requests.size)
        assertThrows(UpdateFailure::class.java) {
            runBlocking { source { response("x".repeat(2 * 1024 * 1024 + 1)) }.latest("0.4.5-beta") }
        }
    }

    @Test fun badChecksumStopsBeforeApkOrWhenContentsHaveChanged() {
        assertThrows(UpdateFailure::class.java) {
            runBlocking { source { response("$hash  unrelated.apk") }.download(release, temp.newFile()) {} }
        }
        assertEquals(1, requests.size)
        assertThrows(UpdateFailure::class.java) {
            runBlocking { source { response("xyz") }.download(release.copy(checksumFile = false), temp.newFile()) {} }
        }
        assertEquals(2, requests.size)
    }

    @Test fun abortsShortOrOversizedBodiesAndStreamsProgress() {
        for (size in listOf(2L, 4L)) {
            assertThrows(UpdateFailure::class.java) { copyAndHash("abc".byteInputStream(), null, size) }
        }
        val data = ByteArray(420_001) { it.toByte() }
        val target = ByteArrayOutputStream()
        val updates = mutableListOf<Long>()
        val result = copyAndHash(data.inputStream(), target, data.size.toLong(), updates::add)
        assertArrayEquals(data, target.toByteArray())
        assertEquals(copyAndHash(data.inputStream(), null, data.size.toLong()), result)
        assertEquals(420_001L, updates.last())
        assertTrue(updates.size in 2..5 && updates.zipWithNext().all { (a, b) -> a < b })
    }
}
