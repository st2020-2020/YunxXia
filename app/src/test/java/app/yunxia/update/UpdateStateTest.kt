package app.yunxia.update

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateStateTest {
    private val current = "1.2.0-beta"
    private val hash = "1".repeat(64)
    private val next = Release("1.3.0-beta", 1200, hash, true, "更新内容")
    private val initial = UpdateRecord(current)
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    @Test fun defaultChecksDailyAndNeverDownloadsWithoutOptIn() {
        assertTrue(initial.due(now))
        val checked = initial.checked(next, now)
        assertFalse(checked.autoDownload)
        assertFalse(checked.autoInstall)
        assertFalse(checked.due(now + day - 1))
        assertTrue(checked.due(now + day))
        assertTrue(checked.due(now - day))
        assertFalse(checked.copy(mode = UpdateMode.Manual).due(now + day))
    }

    @Test fun skippingOrCancellingDoesNotRestartTheSameUpdate() {
        val cancelled = initial.copy(mode = UpdateMode.Download, release = next, paused = true, announced = true)
        val same = cancelled.checked(next.copy(notes = "说明调整"), now)
        assertFalse(same.autoDownload)
        assertTrue(same.announced)
        val fresh = same.checked(next.copy(version = "1.4.0-beta"), now + day)
        assertTrue(fresh.autoDownload)
        assertFalse(fresh.announced)
    }

    @Test fun automaticInstallRequiresAnExplicitChoiceAndVerifiedArtifact() {
        val optIn = initial.copy(mode = UpdateMode.Install, release = next)
        assertTrue(optIn.autoDownload)
        assertFalse(optIn.autoInstall)
        val ready = optIn.copy(verifiedHash = hash)
        assertTrue(ready.autoInstall)
        assertFalse(ready.autoDownload)
        assertFalse(ready.copy(mode = UpdateMode.Download).autoInstall)
        assertFalse(ready.copy(attemptedInstall = true).autoInstall)
        assertFalse(ready.copy(paused = true).autoInstall)
        assertFalse(ready.checked(next.copy(digest = "a".repeat(64)), now).autoInstall)
        assertFalse(ready.checked(null, now).ready)
    }

    @Test fun restartCacheEvictionAndPackageReplacementKeepOnlyValidState() {
        val saved = initial.copy(mode = UpdateMode.Install, release = next, checkedAt = now, verifiedHash = hash)
        val decoded = Json.decodeFromString<UpdateRecord>(Json.encodeToString(saved))
        assertEquals(saved, decoded.restored(current, filePresent = true))
        assertFalse(decoded.restored(current, filePresent = false).ready)
        assertEquals(UpdateRecord(next.version, UpdateMode.Install), decoded.restored(next.version, filePresent = true))
    }

    @Test fun validatesPackageVersionSdkAndEntireSigningSet() {
        val installed = PackageIdentity("app.yunxia", current, 9, setOf("a", "b"), 26)
        val apk = installed.copy(version = next.version, code = 10)
        validatePackage(installed, apk, next.version, 26)
        for (bad in listOf(
            apk.copy(name = "app.other"), apk.copy(code = 9), apk.copy(code = 8), apk.copy(minSdk = 35),
            apk.copy(version = null), apk.copy(version = "1.4.0-beta"), apk.copy(signers = emptySet()),
            apk.copy(signers = setOf("a")), apk.copy(signers = setOf("a", "c")),
        )) assertThrows(UpdateFailure::class.java) { validatePackage(installed, bad, next.version, 26) }
        assertThrows(UpdateFailure::class.java) {
            validatePackage(installed.copy(signers = emptySet()), apk.copy(signers = emptySet()), next.version, 35)
        }
    }
}
