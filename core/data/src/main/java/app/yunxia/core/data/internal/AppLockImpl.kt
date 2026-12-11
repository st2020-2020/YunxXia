package app.yunxia.core.data.internal

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.yunxia.core.data.AppLock
import app.yunxia.core.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Pure lock policy, separated from Android lifecycle plumbing for tests. */
internal class LockPolicy(initiallyLocked: Boolean) {
    private val _locked = MutableStateFlow(initiallyLocked)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()
    private var backgroundedAt: Long? = null

    fun onBackground(nowMillis: Long) { backgroundedAt = nowMillis }

    fun onForeground(nowMillis: Long, enabled: Boolean, autoLockMinutes: Int) {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (enabled && nowMillis - since >= autoLockMinutes.coerceAtLeast(0) * 60_000L) _locked.value = true
    }

    fun onLockDisabled() { _locked.value = false }
    fun unlock() { _locked.value = false }
}

internal class AppLockImpl(private val settings: SettingsRepository, scope: CoroutineScope) : AppLock {
    private val policy = LockPolicy(settings.settings.value.biometricLock)
    override val locked: StateFlow<Boolean> = policy.locked

    init {
        val observer = object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) = policy.onBackground(SystemClock.elapsedRealtime())
            override fun onStart(owner: LifecycleOwner) {
                val s = settings.settings.value
                policy.onForeground(SystemClock.elapsedRealtime(), s.biometricLock, s.autoLockMinutes)
            }
        }
        val register = { ProcessLifecycleOwner.get().lifecycle.addObserver(observer) }
        if (Looper.myLooper() == Looper.getMainLooper()) register() else Handler(Looper.getMainLooper()).post { register() }
        scope.launch {
            settings.settings.collect { if (!it.biometricLock) policy.onLockDisabled() }
        }
    }

    override fun unlock() = policy.unlock()
}
