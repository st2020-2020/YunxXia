package app.yunxia.navigation

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.Location
import app.yunxia.core.data.UploadItem
import app.yunxia.feature.upload.UploadDestination
import app.yunxia.feature.upload.UploadItemResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** No shared URIs or credentials in saved instance state. Keep the draft across configuration changes. */
internal class UploadCoordinator : ViewModel() {
    data class Picker(val accountId: String, val initial: Location?)
    var target by mutableStateOf<UploadDestination?>(null)
    var picker by mutableStateOf<Picker?>(null)
    var files by mutableStateOf<List<UploadItem>>(emptyList())
    var session by mutableStateOf(0)
    var showTransfersFor by mutableStateOf<String?>(null)

    var pendingShare by mutableStateOf<List<UploadItem>>(emptyList())
        private set
    private var resolving: Job? = null

    fun receive(context: Context, streams: List<Uri>, mime: String?) {
        val uris = streams.filter { it.scheme == ContentResolver.SCHEME_CONTENT }.distinct()
        if (uris.isEmpty()) return
        val app = context.applicationContext
        resolving?.cancel()
        resolving = viewModelScope.launch {
            // Remote providers may block. Keep the result while the user rotates, unlocks or adds an account.
            pendingShare = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    val item = UploadItemResolver.resolve(app, uri)
                    if (item.mimeType == null) item.copy(mimeType = mime) else item
                }
            }
        }
    }

    fun acceptShare(id: String, location: Location?) {
        begin(id, location, pendingShare)
        pendingShare = emptyList()
    }

    fun begin(id: String, location: Location?, items: List<UploadItem> = emptyList()) {
        session++
        files = items
        target = location?.let { UploadDestination(id, it) }
        picker = if (location == null) Picker(id, null) else null
    }

    fun dismiss() {
        target = null
        files = emptyList()
        picker = null
    }
}
