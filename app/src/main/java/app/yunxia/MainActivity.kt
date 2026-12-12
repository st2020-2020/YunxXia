package app.yunxia

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.yunxia.core.data.LocalDataGraph
import app.yunxia.core.data.ThemeMode
import app.yunxia.core.data.UploadItem
import app.yunxia.core.data.dataGraph
import app.yunxia.core.designsystem.AppChrome
import app.yunxia.core.designsystem.LocalAppChrome
import app.yunxia.core.designsystem.theme.YunxiaTheme
import app.yunxia.navigation.YunxiaRoot
import app.yunxia.ui.LockScreen

/** FragmentActivity because BiometricPrompt needs one. */
class MainActivity : FragmentActivity() {

    private var sharedItems by mutableStateOf<List<UploadItem>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) sharedItems = readShareIntent(intent)

        val graph = dataGraph
        setContent {
            val settings by graph.settings.settings.collectAsStateWithLifecycle()
            val locked by graph.appLock.locked.collectAsStateWithLifecycle()
            val dark = when (settings.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            LaunchedEffect(dark) {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            val chrome = remember { AppChrome() }
            YunxiaTheme(darkTheme = dark, dynamicColor = settings.dynamicColor) {
                CompositionLocalProvider(
                    LocalDataGraph provides graph,
                    LocalAppChrome provides chrome,
                ) {
                    Surface {
                        Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                            if (locked) {
                                LockScreen(onUnlock = ::showBiometricPrompt)
                            } else {
                                YunxiaRoot(
                                    sharedItems = sharedItems,
                                    onSharedItemsConsumed = { sharedItems = emptyList() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val items = readShareIntent(intent)
        if (items.isNotEmpty()) sharedItems = items
    }

    private fun showBiometricPrompt() {
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    dataGraph.appLock.unlock()
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁云匣")
            .setSubtitle("验证身份后继续")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    /** Files shared from other apps ("分享 → 云匣"). */
    private fun readShareIntent(intent: Intent?): List<UploadItem> {
        if (intent == null) return emptyList()
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.streamExtra())
            Intent.ACTION_SEND_MULTIPLE -> intent.streamListExtra()
            else -> emptyList()
        }
        return uris.mapNotNull { uri -> describe(uri, intent.type) }
    }

    private fun describe(uri: Uri, fallbackType: String?): UploadItem? = runCatching {
        var name = uri.lastPathSegment ?: "file"
        var size = -1L
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        UploadItem(uri.toString(), name, size, contentResolver.getType(uri) ?: fallbackType)
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun Intent.streamExtra(): Uri? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun Intent.streamListExtra(): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()
}
