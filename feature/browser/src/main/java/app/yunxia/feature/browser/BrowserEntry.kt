package app.yunxia.feature.browser

import androidx.compose.runtime.Composable
import app.yunxia.core.data.Location
import app.yunxia.core.oss.BucketRef

/** Home tab: search bar with account switcher, favourite locations, buckets grouped by region. */
@Composable
fun BucketsScreen(
    onOpenLocation: (Location) -> Unit,
    onAddAccount: () -> Unit,
    onManageAccounts: () -> Unit,
) {
    BucketsRoute(onOpenLocation, onAddAccount, onManageAccounts)
}

/**
 * One folder: breadcrumbs, type filter chips, sort, list/grid, multi-select, detail sheet,
 * rename / move / delete dialogs and the upload FAB.
 */
@Composable
fun BrowserScreen(
    location: Location,
    onNavigate: (Location) -> Unit,
    onBack: () -> Unit,
    onOpenPreview: (bucket: BucketRef, key: String) -> Unit,
    onShareLink: (bucket: BucketRef, key: String) -> Unit,
    onUpload: (Location) -> Unit,
) {
    BrowserRoute(location, onNavigate, onBack, onOpenPreview, onShareLink, onUpload)
}

/**
 * Full-screen dialog to pick a folder (bucket list → folders, breadcrumbs, 新建文件夹, 「选择此文件夹」).
 * Used by 移动到 / 复制到 inside the browser and by the upload sheet's 更改.
 */
@Composable
fun FolderPickerDialog(
    title: String,
    initial: Location?,
    onPick: (Location) -> Unit,
    onDismiss: () -> Unit,
) {
    FolderPickerRoute(title, initial, onPick, onDismiss)
}

/** Signed / public link with expiry, format, domain, QR code, copy and share. */
@Composable
fun ShareLinkScreen(
    bucket: BucketRef,
    key: String,
    onBack: () -> Unit,
) {
    ShareLinkRoute(bucket, key, onBack)
}
