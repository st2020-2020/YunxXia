package app.yunxia.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private val digest = "a".repeat(64)
    private val installed = "0.4.5-beta"

    private fun json(
        version: String,
        draft: Boolean = false,
        pre: Boolean = "-beta" in version,
        name: String = "yunxia-$version.apk",
        size: Long = 1024,
        checksum: Boolean = true,
        hash: String? = "sha256:$digest",
    ): String {
        val digestField = hash?.let { ""","digest":"$it"""" }.orEmpty()
        val sidecar = if (checksum) """,{"name":"$name.sha256","state":"uploaded","size":88}""" else ""
        return """{
            "tag_name":"v$version","prerelease":$pre,"draft":$draft,"body":"  修复了问题  ","unexpected":42,
            "assets":[{"name":"$name","state":"uploaded","size":$size$digestField,
            "browser_download_url":"https://other.example/file.apk"}$sidecar]
        }"""
    }

    private fun latest(vararg releases: String) =
        latestRelease(releases.joinToString(prefix = "[", postfix = "]"), installed)

    @Test fun comparesComponentsNumericallyAndRanksFinalAfterPrereleases() {
        val ordered = listOf("0.4.5-beta", "0.4.5-beta.2", "0.4.5-beta.10", "0.4.5", "0.4.10", "0.11.1", "1.0.0")
        val versions = ordered.map { checkNotNull(AppVersion.parse(it)) }
        assertEquals(versions, versions.reversed().sorted())
        assertEquals("0.4.5", latest(json("0.4.5"))?.version)
    }

    @Test fun rejectsMalformedAndOversizedVersions() {
        for (v in listOf("v0.4.5", "0.4", "1.00.0", "0.4.5-rc", "1.2.3/other", "4.3.2-beta.", "0.99999999999.1")) {
            assertNull(v, AppVersion.parse(v))
        }
    }

    @Test fun betaFindsHighestPublishedVersionRegardlessOfListingOrder() {
        val release = checkNotNull(latest(json("0.5.0-beta"), json("0.10.1-beta"), json("3.0.0", draft = true),
            json("0.6.2"), json(installed)))
        assertEquals("0.10.1-beta", release.version)
        assertEquals("修复了问题", release.notes)
        assertEquals("https://github.com/st2020-2020/YunXia/releases/download/v0.10.1-beta/yunxia-0.10.1-beta.apk",
            release.apkUrl)
    }

    @Test fun stableInstallationsDoNotOptIntoBeta() {
        assertNull(latestRelease("[${json("2.0.0-beta")},${json("1.0.0", pre = true)}]", "0.4.5"))
        assertEquals("1.0.1", latestRelease("[${json("1.0.1")}]", "1.0.0")?.version)
    }

    @Test fun repeatedOlderDraftOrUnknownTagsAreNotUpdates() {
        assertNull(latest(json(installed), json("0.3.0"), json("9.0.0", draft = true), json("1.0.1-rc")))
        assertNull(latestRelease("[]", installed))
    }

    @Test fun skipsPartialUploadsAndUnrelatedAssetsWithoutAcceptingUnguardedFiles() {
        val fallback = json("0.4.6-beta")
        for (invalid in listOf(
            json("0.6.0", name = "debug.apk"),
            json("0.6.0", size = 0),
            json("0.6.0", size = Long.MAX_VALUE),
            json("0.6.0", hash = "sha256:abc"),
            json("0.6.0", hash = null, checksum = false),
            json("0.6.0").replace("uploaded", "starter"),
        )) {
            assertThrows(UpdateFailure::class.java) { latest(invalid) }
            assertEquals("0.4.6-beta", latest(invalid, fallback)?.version)
        }
    }

    @Test fun acceptsEitherHashSourceAndCrossChecksBothWhenPublished() {
        val sideOnly = checkNotNull(latest(json("0.4.6-beta", hash = null)))
        val file = "$digest  ${sideOnly.apkName}\n"
        assertEquals(digest, sideOnly.expectedHash(file))
        assertEquals(digest, latest(json("0.4.6-beta", checksum = false))?.expectedHash(null))
        val both = checkNotNull(latest(json("0.4.6-beta")))
        assertEquals(digest, both.expectedHash(file))
        for (bad in listOf(null, "invalid", file.replace("apk", "zip"), "b".repeat(64) + "  " + both.apkName,
            file + file, file.replace("  ", "  ../"))) {
            assertThrows(UpdateFailure::class.java) { both.expectedHash(bad) }
        }
    }

    @Test fun invalidApiResultsNeverMasqueradeAsUpToDate() {
        for (bad in listOf("not json", """{"message":"rate limit"}""", """[{"draft":true}]""")) {
            assertThrows(UpdateFailure::class.java) { latestRelease(bad, installed) }
        }
        assertThrows(UpdateFailure::class.java) { latestRelease("[]", "dev") }
        assertTrue(githubFailure(429).message.orEmpty().contains("限制"))
    }
}
