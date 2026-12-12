package app.yunxia.update

import android.os.Build
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.fake.FakeDataGraph
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.feature.onboarding.WelcomeScreen
import app.yunxia.feature.settings.SettingsScreen
import app.yunxia.feature.settings.SettingsShortcuts
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class UpdateScreenTest {
    @get:Rule val compose = createComposeRule()
    private val initial = UpdateRecord("0.4.4-beta")
    private val release = Release("0.4.5-beta", 123456L, "1".repeat(64), true, "- 支持应用内更新")
    private var state by mutableStateOf(UpdateState(initial))
    private val events = mutableListOf<String>()

    private fun launch() {
        compose.setContent {
            YunxiaTheme {
                UpdateContent(
                    state,
                    onBack = { events += "back" },
                    onCheck = { events += "check" },
                    onDownload = { events += "download" },
                    onCancel = { events += "cancel" },
                    onInstall = { events += "install" },
                    onMode = { state = state.copy(record = state.record.copy(mode = it)) },
                    onViewRelease = { events += "releases" },
                )
            }
        }
    }

    private fun tap(label: String) = compose.onNodeWithText(label).performScrollTo().performClick()

    @Test fun checkDownloadCancelRetryAndInstallAreDistinctActions() {
        launch()
        tap("检查更新")
        state = UpdateState(initial, phase = UpdatePhase.Checking)
        compose.onNodeWithText("检查更新").assertDoesNotExist()
        val found = initial.checked(release, 12345L)
        state = UpdateState(found)
        compose.onNodeWithText("安装更新").assertDoesNotExist()
        tap("立即下载")
        state = UpdateState(found, UpdatePhase.Downloading, received = 12345)
        tap("取消下载")
        state = UpdateState(found, error = "校验失败，请重新下载")
        tap("立即下载")
        state = UpdateState(found, UpdatePhase.Verifying)
        compose.onNodeWithText("安装更新").assertDoesNotExist()
        state = UpdateState(found.copy(verifiedHash = release.digest))
        tap("安装更新")
        compose.onNodeWithContentDescription("重新检查更新").performClick()
        tap("在 GitHub 查看版本记录")
        compose.onNodeWithContentDescription("返回").performClick()
        assertEquals(listOf("check", "download", "cancel", "download", "install", "check", "releases", "back"), events)
    }

    @Test fun onlyExplicitChoicesEnableDownloadsAndAutomaticInstalls() {
        launch()
        compose.onNodeWithText("自动检查更新").performScrollTo().assertIsOn()
        compose.onNodeWithText("自动下载").performScrollTo().assertIsOff()
        compose.onNodeWithText("自动安装").assertDoesNotExist()
        tap("自动下载")
        assertEquals(UpdateMode.Download, state.record.mode)
        if (Build.VERSION.SDK_INT >= 31) {
            compose.onNodeWithText("自动安装").performScrollTo().assertIsOff()
            tap("自动安装")
            assertEquals(UpdateMode.Install, state.record.mode)
        } else {
            compose.onNodeWithText("自动安装").assertDoesNotExist()
        }
        tap("自动检查更新")
        compose.onNodeWithText("自动下载").assertDoesNotExist()
        assertEquals(UpdateMode.Manual, state.record.mode)
        tap("检查更新")
        tap("自动检查更新")
        compose.onNodeWithText("自动下载").performScrollTo().assertIsOff()
        assertEquals(UpdateMode.Notify, state.record.mode)
        assertEquals(listOf("check"), events)
    }

    @Test fun signedOutUsersCanCheckWithoutOpeningAccountSetup() {
        compose.setContent {
            YunxiaTheme {
                WelcomeScreen({ events += "account" }, { events += "update" }, null)
            }
        }
        compose.onNodeWithText("应用更新").assertIsDisplayed().performClick()
        assertEquals(listOf("update"), events)
    }

    @Test fun settingsOpensTheSameScreenFromAboutAndTheNewVersionShortcut() {
        val data = FakeDataGraph()
        compose.setContent {
            CompositionLocalProvider(LocalDataGraph provides data) {
                YunxiaTheme {
                    SettingsScreen({}, SettingsShortcuts(updateHint = "有新版本", onAppUpdate = { events += "update" }))
                }
            }
        }
        compose.onNodeWithText("有新版本").performClick()
        tap("应用更新")
        assertEquals(listOf("update", "update"), events)
    }
}
