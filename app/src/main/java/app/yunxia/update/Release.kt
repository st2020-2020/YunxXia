package app.yunxia.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

internal const val REPOSITORY = "st2020-2020/YunXia"
internal const val RELEASES_URL = "https://github.com/$REPOSITORY/releases"
internal const val RELEASES_API = "https://api.github.com/repos/$REPOSITORY/releases?per_page=50"
private const val MAX_APK_SIZE = 256L * 1024 * 1024
private val sha256 = Regex("[0-9a-fA-F]{64}")
private val versionFormat = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(-beta(?:\.(0|[1-9]\d*))?)?""")

/** A stable release supersedes its betas. Stable installations never move to the beta channel. */
internal data class AppVersion(val major: Int, val minor: Int, val patch: Int, val beta: Int?) :
    Comparable<AppVersion> {
    override fun compareTo(other: AppVersion) = compareValuesBy(
        this, other, { it.major }, { it.minor }, { it.patch }, { it.beta == null }, { it.beta },
    )

    companion object {
        fun parse(text: String): AppVersion? {
            val parts = versionFormat.matchEntire(text)?.groupValues ?: return null
            return AppVersion(
                parts[1].toIntOrNull() ?: return null,
                parts[2].toIntOrNull() ?: return null,
                parts[3].toIntOrNull() ?: return null,
                if (parts[4].isEmpty()) null else parts[5].ifEmpty { "0" }.toIntOrNull() ?: return null,
            )
        }
    }
}

@Serializable
internal data class Release(
    val version: String,
    val size: Long,
    val digest: String?,
    val checksumFile: Boolean,
    val notes: String,
) {
    init {
        require(AppVersion.parse(version) != null && size in 1..MAX_APK_SIZE)
        require(digest?.matches(sha256) ?: checksumFile)
    }

    val apkName get() = "yunxia-$version.apk"
    val apkUrl get() = "$RELEASES_URL/download/v$version/$apkName"
    val pageUrl get() = "$RELEASES_URL/tag/v$version"

    fun sameFile(other: Release?) = other != null && version == other.version &&
        size == other.size && digest == other.digest && checksumFile == other.checksumFile

    fun expectedHash(checksum: String?): String {
        if (!checksumFile) return checkNotNull(digest)
        val fields = checksum?.trim()?.split(Regex("""[ \t]+"""), limit = 2)
        if (fields == null || fields.size != 2 || fields[1] != apkName || !fields[0].matches(sha256) ||
            (digest != null && !digest.equals(fields[0], ignoreCase = true))
        ) throw UpdateFailure("安装包校验信息不一致，请稍后重试")
        return fields[0].lowercase()
    }
}

internal class UpdateFailure(message: String) : IOException(message)

@Serializable
private data class GitHubRelease(
    val tag_name: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val body: String? = null,
    val assets: List<Asset>,
) {
    @Serializable
    data class Asset(val name: String, val state: String, val size: Long, val digest: String? = null)

    fun newerThan(installed: AppVersion): AppVersion? {
        if (draft || !tag_name.startsWith('v')) return null
        val name = tag_name.drop(1)
        val version = AppVersion.parse(name) ?: return null
        if (version <= installed || (installed.beta == null && (prerelease || version.beta != null))) return null
        return version
    }

    fun packageInfo(): Release? {
        val name = tag_name.drop(1)
        val apk = assets.singleOrNull { it.name == "yunxia-$name.apk" && it.state == "uploaded" } ?: return null
        if (apk.size !in 1..MAX_APK_SIZE) return null
        val hasChecksum = assets.any {
            it.name == "${apk.name}.sha256" && it.state == "uploaded" && it.size in 1..512
        }
        val hash = apk.digest?.removePrefix("sha256:")?.lowercase()
        if (hash == null && !hasChecksum) return null
        if (hash != null && (!hash.matches(sha256) || !apk.digest.startsWith("sha256:"))) return null
        // Construct the asset URL from a validated tag and the fixed repository, never from release prose.
        return Release(name, apk.size, hash, hasChecksum, body.orEmpty().trim().take(4000))
    }
}

private val githubJson = Json { ignoreUnknownKeys = true }

internal fun latestRelease(response: String, current: String): Release? {
    val installed = AppVersion.parse(current) ?: throw UpdateFailure("无法识别当前版本")
    val releases = try {
        githubJson.decodeFromString<List<GitHubRelease>>(response)
    } catch (_: SerializationException) {
        throw UpdateFailure("无法读取 GitHub 版本信息，请稍后重试")
    }
    val candidates = releases.mapNotNull { item -> item.newerThan(installed)?.let { it to item } }
    if (candidates.isEmpty()) return null
    return candidates.sortedByDescending { it.first }.firstNotNullOfOrNull { it.second.packageInfo() }
        ?: throw UpdateFailure("新版本的安装包或校验信息尚未就绪，请稍后再试")
}
