package app.yunxia.feature.preview

import androidx.compose.runtime.Composable
import app.yunxia.core.data.Location
import app.yunxia.core.oss.BucketRef

/**
 * Full-screen preview of one object: images (zoom, swipe between images of the same folder,
 * thumbnail first then "view original"), video/audio (Media3), text, PDF, XLSX.
 */
@Composable
fun PreviewScreen(
    bucket: BucketRef,
    key: String,
    onBack: () -> Unit,
    onShareLink: (bucket: BucketRef, key: String) -> Unit,
    onShowLocation: (Location) -> Unit = {},
) {
    PreviewHost(bucket, key, onBack, onShareLink, onShowLocation)
}
