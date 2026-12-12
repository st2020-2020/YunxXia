package app.yunxia.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** SVG path for a circle (addPathNodes has no <circle>). */
private fun circ(cx: Number, cy: Number, r: Number): String {
    val x = cx.toFloat(); val y = cy.toFloat(); val rr = r.toFloat()
    return "M${x - rr} ${y}a$rr $rr 0 1 0 ${2 * rr} 0a$rr $rr 0 1 0 ${-2 * rr} 0z"
}

/** SVG path for a rounded rectangle. */
private fun rr(x: Number, y: Number, w: Number, h: Number, r: Number): String {
    val x0 = x.toFloat(); val y0 = y.toFloat(); val w0 = w.toFloat(); val h0 = h.toFloat(); val r0 = r.toFloat()
    val iw = w0 - 2 * r0; val ih = h0 - 2 * r0
    return "M${x0 + r0} ${y0}h${iw}a$r0 $r0 0 0 1 $r0 ${r0}v${ih}a$r0 $r0 0 0 1 ${-r0} ${r0}h${-iw}" +
        "a$r0 $r0 0 0 1 ${-r0} ${-r0}v${-ih}a$r0 $r0 0 0 1 $r0 ${-r0}z"
}

private const val FOLDER = "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"
private const val DOC = "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"

/**
 * Thin stroke icons on a 24-unit grid (1.8 stroke), matching the design canvas.
 * Build new ones with [strokeIcon] / [fillIcon]. Tint comes from Icon's tint.
 */
object YunxiaIcons {
    val Bucket: ImageVector by lazy {
        strokeIcon("Bucket", "M3 9.2 5.7 4.6A2 2 0 0 1 7.4 3.6h9.2a2 2 0 0 1 1.7 1L21 9.2M3 9.2h18v8.2a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 17.4zM9.5 13h5")
    }
    val Plus: ImageVector by lazy { strokeIcon("Plus", "M4 12h16M12 4v16") }
    val Transfer: ImageVector by lazy { strokeIcon("Transfer", "M7 20V4m-4.5 4.6L7 4l4.4 4.6M17 4v16m-4.4-4.6L17 20l4.5-4.6") }
    val Settings: ImageVector by lazy {
        strokeIcon("Settings", circ(12, 12, 3.25), "M10.3 2.2h3.4l.65 2.3 2.3 1.3L19 5.3l1.8 3.2-1.7 1.8v3.4l1.7 1.8-1.8 3.2-2.35-.5-2.3 1.3-.65 2.3h-3.4l-.65-2.3-2.3-1.3-2.35.5-1.8-3.2 1.7-1.8v-3.4L3.2 8.5 5 5.3l2.35.5 2.3-1.3z")
    }
    val Back: ImageVector by lazy { strokeIcon("Back", "M15 4l-8 8 8 8") }
    val Close: ImageVector by lazy { strokeIcon("Close", "M6 6l12 12M18 6L6 18") }
    val Search: ImageVector by lazy { strokeIcon("Search", circ(11, 11, 6.5), "M16 16l4.5 4.5") }
    val More: ImageVector by lazy { fillIcon("More", circ(4.5, 12, 1.7), circ(12, 12, 1.7), circ(19.5, 12, 1.7)) }
    val Folder: ImageVector by lazy { strokeIcon("Folder", FOLDER) }
    val FolderPlus: ImageVector by lazy { strokeIcon("FolderPlus", FOLDER, "M12 10.5v5M9.5 13h5") }
    val FolderMove: ImageVector by lazy { strokeIcon("FolderMove", FOLDER, "M8 13h8M13 10l3 3-3 3") }
    val Image: ImageVector by lazy { strokeIcon("Image", rr(3, 4, 18, 16, 2), circ(9, 10, 1.5), "M3 16l5-5 4 4 3-3 6 6") }
    val Video: ImageVector by lazy { strokeIcon("Video", rr(3, 5, 18, 14, 3), "M10 9.5v5l4.5-2.5z") }
    val Audio: ImageVector by lazy { strokeIcon("Audio", "M9 18V5l11-2v13", circ(6, 18, 3), circ(17, 16, 3)) }
    val Doc: ImageVector by lazy { strokeIcon("Doc", DOC, "M14 3v5h5", "M9 13h6M9 17h6") }
    val Pdf: ImageVector by lazy { strokeIcon("Pdf", DOC, "M14 3v5h5", "M9 17v-4h1.5a1.25 1.25 0 0 1 0 2.5H9", "M14 13v4") }
    val Spreadsheet: ImageVector by lazy {
        strokeIcon("Spreadsheet", rr(3, 4, 18, 16, 2), "M3 9h18M3 14.5h18M10 9v11")
    }
    val Code: ImageVector by lazy { strokeIcon("Code", "M8 7l-5 5 5 5M16 7l5 5-5 5M13.5 5l-3 14") }
    val Archive: ImageVector by lazy { strokeIcon("Archive", "M3 4h18v4H3z", "M4.5 8v11a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2V8", "M10 12h4") }
    val File: ImageVector by lazy { strokeIcon("File", DOC, "M14 3v5h5") }
    val Upload: ImageVector by lazy { strokeIcon("Upload", "M12 16V4M7 9l5-5 5 5M5 20h14") }
    val Download: ImageVector by lazy { strokeIcon("Download", "M12 4v12M7 11l5 5 5-5M5 20h14") }
    val Link: ImageVector by lazy { strokeIcon("Link", "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1") }
    val Share: ImageVector by lazy {
        strokeIcon("Share", circ(6, 12, 2.5), circ(18, 6, 2.5), circ(18, 18, 2.5), "M8.2 10.8l7.6-3.6M8.2 13.2l7.6 3.6")
    }
    val Copy: ImageVector by lazy { strokeIcon("Copy", rr(9, 9, 11, 11, 2), "M5 15V5a2 2 0 0 1 2-2h8") }
    val Trash: ImageVector by lazy { strokeIcon("Trash", "M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3") }
    val Edit: ImageVector by lazy { strokeIcon("Edit", "M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16z", "M13.5 6.5l4 4") }
    val Check: ImageVector by lazy { strokeIcon("Check", "M5 12.5l4.5 4.5L19 7") }
    val CheckCircle: ImageVector by lazy { strokeIcon("CheckCircle", circ(12, 12, 9), "M8 12.5l3 3 5-6") }
    val ChevronRight: ImageVector by lazy { strokeIcon("ChevronRight", "M9 6l6 6-6 6") }
    val ChevronDown: ImageVector by lazy { strokeIcon("ChevronDown", "M6 9l6 6 6-6") }
    val Sort: ImageVector by lazy { strokeIcon("Sort", "M3 6h12M3 12h9M3 18h6M18 4v16m-3.4-3.6L18 20l3.4-3.6") }
    val Grid: ImageVector by lazy { strokeIcon("Grid", rr(4, 4, 6, 6, 1.5), rr(14, 4, 6, 6, 1.5), rr(4, 14, 6, 6, 1.5), rr(14, 14, 6, 6, 1.5)) }
    val List: ImageVector by lazy { strokeIcon("List", "M9 6h11M9 12h11M9 18h11M4.5 6h.01M4.5 12h.01M4.5 18h.01") }
    val Filter: ImageVector by lazy { strokeIcon("Filter", "M3 5h18l-7 8v6l-4 2v-8z") }
    val Camera: ImageVector by lazy {
        strokeIcon("Camera", "M4 8a2 2 0 0 1 2-2h2l1.5-2h5L16 6h2a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z", circ(12, 13, 3.5))
    }
    val Photo: ImageVector by lazy { strokeIcon("Photo", rr(3, 3, 18, 18, 4), circ(8.5, 8.5, 1.5), "M21 15l-4.5-4.5L6 21") }
    val Shield: ImageVector by lazy { strokeIcon("Shield", "M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6z") }
    val Key: ImageVector by lazy { strokeIcon("Key", circ(8, 15, 4), "M10.8 12.2L20 3M16 7l3 3") }
    val Eye: ImageVector by lazy { strokeIcon("Eye", "M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z", circ(12, 12, 3)) }
    val EyeOff: ImageVector by lazy {
        strokeIcon(
            "EyeOff", "M3 3l18 18",
            "M10.6 6.1A9.7 9.7 0 0 1 12 6c6.4 0 10 6 10 6a17 17 0 0 1-3.2 3.9M6.6 7.6C3.9 9.4 2 12 2 12s3.6 6 10 6c1.6 0 3-.4 4.3-.9",
            "M9.9 9.9a3 3 0 0 0 4.2 4.2",
        )
    }
    val Paste: ImageVector by lazy {
        strokeIcon("Paste", "M9 3h6v3H9z", "M15 4.5h2a2 2 0 0 1 2 2V19a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6.5a2 2 0 0 1 2-2h2", "M9 13h6M9 17h4")
    }
    val Info: ImageVector by lazy { strokeIcon("Info", circ(12, 12, 9), "M12 11v5M12 8h.01") }
    val Warning: ImageVector by lazy { strokeIcon("Warning", "M12 3.5L2.5 20h19z", "M12 10v4.5M12 17.5h.01") }
    val Lock: ImageVector by lazy { strokeIcon("Lock", rr(5, 11, 14, 10, 2), "M8 11V8a4 4 0 0 1 8 0v3", "M12 15v2") }
    val Fingerprint: ImageVector by lazy {
        strokeIcon(
            "Fingerprint",
            "M12 11a2 2 0 0 0-2 2c0 2.5-.3 4.5-1 6.5M12 11a2 2 0 0 1 2 2c0 1.5 0 3-.5 4.5",
            "M7 16c.6-1.6 1-2.9 1-4a4 4 0 0 1 8 0c0 1 0 2-.2 3",
            "M4.5 12a7.5 7.5 0 0 1 15 0c0 1.5-.1 2.5-.3 3.5",
            "M7 4.6A8 8 0 0 1 12 3",
        )
    }
    val Wifi: ImageVector by lazy { strokeIcon("Wifi", "M2.5 9a14 14 0 0 1 19 0M5.5 12.5a9.5 9.5 0 0 1 13 0M8.8 16a5 5 0 0 1 6.4 0M12 19.5h.01") }
    val Pause: ImageVector by lazy { strokeIcon("Pause", "M8 5v14M16 5v14") }
    val Play: ImageVector by lazy { strokeIcon("Play", "M7 4.5v15l12-7.5z") }
    val Refresh: ImageVector by lazy { strokeIcon("Refresh", "M20 12a8 8 0 1 1-2.5-5.8M20 4v5h-5") }
    val Clock: ImageVector by lazy { strokeIcon("Clock", circ(12, 12, 9), "M12 7v5l3 2") }
    val Globe: ImageVector by lazy {
        strokeIcon("Globe", circ(12, 12, 9), "M3 12h18M12 3c2.5 2.5 3.8 5.5 3.8 9s-1.3 6.5-3.8 9c-2.5-2.5-3.8-5.5-3.8-9S9.5 5.5 12 3z")
    }
    val Star: ImageVector by lazy { strokeIcon("Star", "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 17l-5.2 2.7 1-5.9L3.5 9.7l5.9-.8z") }
    val Pin: ImageVector by lazy { strokeIcon("Pin", "M9 3h6l-1 6 3 3v2H7v-2l3-3z", "M12 14v7") }
    val Qr: ImageVector by lazy {
        strokeIcon("Qr", rr(4, 4, 6, 6, 1), rr(14, 4, 6, 6, 1), rr(4, 14, 6, 6, 1), "M14 14h3v3M20 14v.01M14 20h.01M17 20h3v-3")
    }
    val ExternalLink: ImageVector by lazy {
        strokeIcon("ExternalLink", "M14 4h6v6M20 4l-9 9", "M18 14v4a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4")
    }
    val UserPlus: ImageVector by lazy { strokeIcon("UserPlus", circ(9, 8, 4), "M2.5 20a6.5 6.5 0 0 1 13 0M19 8v6M16 11h6") }
    val SelectAll: ImageVector by lazy { strokeIcon("SelectAll", rr(8, 8, 13, 13, 2), "M3 15V6a3 3 0 0 1 3-3h9", "M11.5 14.5l2 2 3.5-4") }
    val Snowflake: ImageVector by lazy {
        strokeIcon("Snowflake", "M12 2v20M3.3 7l17.4 10M3.3 17L20.7 7M9.5 3.5L12 6l2.5-2.5M9.5 20.5L12 18l2.5 2.5")
    }
}

private fun builder(name: String) = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
)

/** One ImageVector from one or more SVG path strings, stroked (no fill). */
fun strokeIcon(name: String, vararg paths: String, strokeWidth: Float = 1.8f): ImageVector {
    val builder = builder(name)
    for (d in paths) {
        builder.addPath(
            pathData = addPathNodes(d),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

/** One ImageVector from SVG path strings, filled solid (for dots and glyphs). */
fun fillIcon(name: String, vararg paths: String): ImageVector {
    val builder = builder(name)
    for (d in paths) builder.addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black))
    return builder.build()
}
