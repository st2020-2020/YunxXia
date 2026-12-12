package app.yunxia.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private val assetHosts = setOf(
    "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
    "github-releases.githubusercontent.com",
)

internal fun trustedAsset(url: HttpUrl) = url.isHttps && url.port == 443 && url.host in assetHosts &&
    url.username.isEmpty() && url.password.isEmpty()

internal fun githubFailure(code: Int) = when (code) {
    403, 429 -> UpdateFailure("GitHub 暂时限制访问，请稍后重试")
    404, 410 -> UpdateFailure("未找到发布文件，请重新检查更新")
    else -> UpdateFailure("GitHub 暂时不可用，请稍后重试")
}

/** No OSS client, account headers, cookies or referrer. A redirect is checked before sending the next request. */
internal class GitHub(client: OkHttpClient = OkHttpClient()) {
    private val client = client.newBuilder()
        .followRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.MINUTES)
        .build()

    suspend fun latest(current: String): Release? {
        val json = fetch(RELEASES_API, api = true) { it.text(2 * 1024 * 1024) }
        return latestRelease(json, current)
    }

    suspend fun download(release: Release, target: File, progress: (Long) -> Unit): String {
        val checksum = if (release.checksumFile) fetch(release.apkUrl + ".sha256") { it.text(512) } else null
        val expected = release.expectedHash(checksum)
        fetch(release.apkUrl) { input ->
            val actual = target.outputStream().use { output ->
                copyAndHash(input, output, release.size, progress)
            }
            if (actual != expected) throw UpdateFailure("安装包校验失败，请重新下载")
        }
        return expected
    }

    private suspend fun <T> fetch(url: String, api: Boolean = false, read: (InputStream) -> T): T {
        var next = url.toHttpUrl()
        repeat(5) {
            val allowed = if (api) next.toString() == RELEASES_API else trustedAsset(next)
            if (!allowed) {
                throw UpdateFailure("下载地址不受信任，已停止更新")
            }
            val request = Request.Builder().url(next).header("User-Agent", "Yunxia-Android")
                .apply {
                    if (api) {
                        header("Accept", "application/vnd.github+json")
                        header("X-GitHub-Api-Version", "2022-11-28")
                    }
                }.build()
            val result = request.executeCancellable { response ->
                if (response.isRedirect) {
                    next = response.header("Location")?.let(next::resolve)
                        ?: throw UpdateFailure("下载地址无效，请重新检查更新")
                    null
                } else {
                    if (response.code != 200) throw githubFailure(response.code)
                    Result.success(read(response.body.byteStream()))
                }
            }
            if (result != null) return result.getOrThrow()
        }
        throw UpdateFailure("GitHub 重定向次数过多，请稍后重试")
    }

    private suspend fun <T> Request.executeCancellable(block: (Response) -> T): T = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(this@executeCancellable)
            continuation.invokeOnCancellation { call.cancel() }
            continuation.resumeWith(runCatching { call.execute().use(block) })
        }
    }
}

private fun InputStream.text(limit: Int): String {
    val result = ByteArrayOutputStream()
    val bytes = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val n = read(bytes)
        if (n == -1) break
        if (result.size() + n > limit) throw UpdateFailure("发布信息过大，已停止更新")
        result.write(bytes, 0, n)
    }
    return result.toString(Charsets.UTF_8.name())
}

/** Bound the response even without Content-Length. Check both short and overlong downloads. */
internal fun copyAndHash(
    input: InputStream,
    output: OutputStream?,
    size: Long,
    onProgress: (Long) -> Unit = {},
): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var last = 0L
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        total += count
        if (total > size) throw UpdateFailure("安装包大小不符，请重新下载")
        digest.update(buffer, 0, count)
        output?.write(buffer, 0, count)
        if (total - last >= 128 * 1024 || total == size) {
            last = total
            onProgress(total)
        }
    }
    if (total != size) throw UpdateFailure("安装包下载不完整，请重试")
    return digest.digest().toHexString()
}
