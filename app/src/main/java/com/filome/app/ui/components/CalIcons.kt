package com.filome.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Minimal Cal.com-style monochrome 24dp vector icons (zero extra APK icon-pack dependencies).
 */
object CalIcons {
    private fun strokeIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
        }.build()

    private fun fillIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathBuilder = block,
            )
        }.build()

    val Folder: ImageVector by lazy {
        strokeIcon("Folder") {
            moveTo(3f, 7f)
            curveTo(3f, 5.9f, 3.9f, 5f, 5f, 5f)
            lineTo(9.5f, 5f)
            lineTo(11.5f, 7f)
            lineTo(19f, 7f)
            curveTo(20.1f, 7f, 21f, 7.9f, 21f, 9f)
            lineTo(21f, 17f)
            curveTo(21f, 18.1f, 20.1f, 19f, 19f, 19f)
            lineTo(5f, 19f)
            curveTo(3.9f, 19f, 3f, 18.1f, 3f, 17f)
            close()
        }
    }

    val Video: ImageVector by lazy {
        strokeIcon("Video") {
            moveTo(4f, 6f)
            lineTo(20f, 6f)
            curveTo(20.55f, 6f, 21f, 6.45f, 21f, 7f)
            lineTo(21f, 17f)
            curveTo(21f, 17.55f, 20.55f, 18f, 20f, 18f)
            lineTo(4f, 18f)
            curveTo(3.45f, 18f, 3f, 17.55f, 3f, 17f)
            lineTo(3f, 7f)
            curveTo(3f, 6.45f, 3.45f, 6f, 4f, 6f)
            close()
            moveTo(10f, 9.5f)
            lineTo(15f, 12f)
            lineTo(10f, 14.5f)
            close()
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("History") {
            moveTo(3f, 12f)
            arcTo(9f, 9f, 0f, true, false, 6f, 5.3f)
            lineTo(3f, 8f)
            moveTo(3f, 3f)
            lineTo(3f, 8f)
            lineTo(8f, 8f)
            moveTo(12f, 7f)
            lineTo(12f, 12f)
            lineTo(15f, 14f)
        }
    }

    val Server: ImageVector by lazy {
        strokeIcon("Server") {
            moveTo(5f, 12.55f)
            arcTo(11f, 11f, 0f, false, true, 19f, 12.55f)
            moveTo(8.53f, 16.11f)
            arcTo(6f, 6f, 0f, false, true, 15.47f, 16.11f)
            moveTo(12f, 19.5f)
            lineTo(12.01f, 19.5f)
            moveTo(2f, 8.82f)
            arcTo(15f, 15f, 0f, false, true, 22f, 8.82f)
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            moveTo(11f, 4f)
            arcTo(7f, 7f, 0f, true, false, 11f, 18f)
            arcTo(7f, 7f, 0f, true, false, 11f, 4f)
            moveTo(20f, 20f)
            lineTo(16.2f, 16.2f)
        }
    }

    val Sliders: ImageVector by lazy {
        strokeIcon("Sliders") {
            moveTo(4f, 7f)
            lineTo(20f, 7f)
            moveTo(4f, 17f)
            lineTo(20f, 17f)
            moveTo(9f, 4f)
            lineTo(9f, 10f)
            moveTo(15f, 14f)
            lineTo(15f, 20f)
        }
    }

    val Back: ImageVector by lazy {
        strokeIcon("Back") {
            moveTo(15f, 18f)
            lineTo(9f, 12f)
            lineTo(15f, 6f)
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            moveTo(18f, 6f)
            lineTo(6f, 18f)
            moveTo(6f, 6f)
            lineTo(18f, 18f)
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            moveTo(5f, 13f)
            lineTo(9f, 17f)
            lineTo(19f, 7f)
        }
    }

    val MoreVert: ImageVector by lazy {
        fillIcon("MoreVert") {
            moveTo(12f, 5f)
            arcTo(1.5f, 1.5f, 0f, true, false, 12f, 8f)
            arcTo(1.5f, 1.5f, 0f, true, false, 12f, 5f)
            moveTo(12f, 10.5f)
            arcTo(1.5f, 1.5f, 0f, true, false, 12f, 13.5f)
            arcTo(1.5f, 1.5f, 0f, true, false, 12f, 10.5f)
            moveTo(12f, 16f)
            arcTo(1.5f, 1.5f, 0f, true, false, 12f, 19f)
            arcTo(1.5f, 1.5f, 0f, true, false, 12f, 16f)
        }
    }

    val Play: ImageVector by lazy {
        fillIcon("Play") {
            moveTo(7f, 5f)
            lineTo(19f, 12f)
            lineTo(7f, 19f)
            close()
        }
    }

    val Pause: ImageVector by lazy {
        fillIcon("Pause") {
            moveTo(6.5f, 5f)
            lineTo(10f, 5f)
            lineTo(10f, 19f)
            lineTo(6.5f, 19f)
            close()
            moveTo(14f, 5f)
            lineTo(17.5f, 5f)
            lineTo(17.5f, 19f)
            lineTo(14f, 19f)
            close()
        }
    }

    val Prev: ImageVector by lazy {
        strokeIcon("Prev") {
            moveTo(6f, 5f)
            lineTo(6f, 19f)
            moveTo(18f, 6f)
            lineTo(10f, 12f)
            lineTo(18f, 18f)
            close()
        }
    }

    val Next: ImageVector by lazy {
        strokeIcon("Next") {
            moveTo(18f, 5f)
            lineTo(18f, 19f)
            moveTo(6f, 6f)
            lineTo(14f, 12f)
            lineTo(6f, 18f)
            close()
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            moveTo(5f, 11f)
            lineTo(19f, 11f)
            lineTo(19f, 20f)
            lineTo(5f, 20f)
            close()
            moveTo(8f, 11f)
            lineTo(8f, 7.5f)
            arcTo(4f, 4f, 0f, false, true, 16f, 7.5f)
            lineTo(16f, 11f)
        }
    }

    val Unlock: ImageVector by lazy {
        strokeIcon("Unlock") {
            moveTo(5f, 11f)
            lineTo(19f, 11f)
            lineTo(19f, 20f)
            lineTo(5f, 20f)
            close()
            moveTo(8f, 11f)
            lineTo(8f, 7.5f)
            arcTo(4f, 4f, 0f, false, true, 15.6f, 6f)
        }
    }

    val Subtitles: ImageVector by lazy {
        strokeIcon("Subtitles") {
            moveTo(3f, 6f)
            lineTo(21f, 6f)
            lineTo(21f, 18f)
            lineTo(3f, 18f)
            close()
            moveTo(7f, 12.5f)
            lineTo(11f, 12.5f)
            moveTo(13.5f, 12.5f)
            lineTo(17f, 12.5f)
            moveTo(7f, 15.5f)
            lineTo(13.5f, 15.5f)
        }
    }

    val AudioTrack: ImageVector by lazy {
        strokeIcon("AudioTrack") {
            moveTo(9f, 18f)
            lineTo(9f, 6f)
            lineTo(20f, 4f)
            lineTo(20f, 16f)
            moveTo(9f, 18f)
            arcTo(2.5f, 2.5f, 0f, true, true, 4f, 18f)
            arcTo(2.5f, 2.5f, 0f, true, true, 9f, 18f)
            moveTo(20f, 16f)
            arcTo(2.5f, 2.5f, 0f, true, true, 15f, 16f)
            arcTo(2.5f, 2.5f, 0f, true, true, 20f, 16f)
        }
    }

    val ListView: ImageVector by lazy {
        strokeIcon("ListView") {
            moveTo(8f, 6f)
            lineTo(20f, 6f)
            moveTo(8f, 12f)
            lineTo(20f, 12f)
            moveTo(8f, 18f)
            lineTo(20f, 18f)
            moveTo(4f, 6f)
            lineTo(4.01f, 6f)
            moveTo(4f, 12f)
            lineTo(4.01f, 12f)
            moveTo(4f, 18f)
            lineTo(4.01f, 18f)
        }
    }

    val GridView: ImageVector by lazy {
        strokeIcon("GridView") {
            moveTo(4f, 4f)
            lineTo(10f, 4f)
            lineTo(10f, 10f)
            lineTo(4f, 10f)
            close()
            moveTo(14f, 4f)
            lineTo(20f, 4f)
            lineTo(20f, 10f)
            lineTo(14f, 10f)
            close()
            moveTo(4f, 14f)
            lineTo(10f, 14f)
            lineTo(10f, 20f)
            lineTo(4f, 20f)
            close()
            moveTo(14f, 14f)
            lineTo(20f, 14f)
            lineTo(20f, 20f)
            lineTo(14f, 20f)
            close()
        }
    }

    val Sun: ImageVector by lazy {
        strokeIcon("Sun") {
            moveTo(12f, 8f)
            arcTo(4f, 4f, 0f, true, false, 12f, 16f)
            arcTo(4f, 4f, 0f, true, false, 12f, 8f)
            moveTo(12f, 2f)
            lineTo(12f, 4f)
            moveTo(12f, 20f)
            lineTo(12f, 22f)
            moveTo(2f, 12f)
            lineTo(4f, 12f)
            moveTo(20f, 12f)
            lineTo(22f, 12f)
        }
    }

    val Moon: ImageVector by lazy {
        strokeIcon("Moon") {
            moveTo(20f, 14.5f)
            arcTo(8.5f, 8.5f, 0f, true, true, 9.5f, 4f)
            arcTo(6.5f, 6.5f, 0f, false, false, 20f, 14.5f)
            close()
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("Plus") {
            moveTo(12f, 5f)
            lineTo(12f, 19f)
            moveTo(5f, 12f)
            lineTo(19f, 12f)
        }
    }

    val Aspect: ImageVector by lazy {
        strokeIcon("Aspect") {
            moveTo(3f, 6f)
            lineTo(21f, 6f)
            lineTo(21f, 18f)
            lineTo(3f, 18f)
            close()
            moveTo(7f, 10f)
            lineTo(9.5f, 10f)
            lineTo(9.5f, 12.5f)
            moveTo(17f, 14f)
            lineTo(14.5f, 14f)
            lineTo(14.5f, 11.5f)
        }
    }

    val Rotate: ImageVector by lazy {
        strokeIcon("Rotate") {
            moveTo(20f, 12f)
            arcTo(8f, 8f, 0f, true, true, 17.5f, 6.2f)
            moveTo(20f, 4f)
            lineTo(20f, 9f)
            lineTo(15f, 9f)
        }
    }

    val Timer: ImageVector by lazy {
        strokeIcon("Timer") {
            moveTo(12f, 5f)
            arcTo(8f, 8f, 0f, true, false, 12f, 21f)
            arcTo(8f, 8f, 0f, true, false, 12f, 5f)
            moveTo(12f, 9f)
            lineTo(12f, 13f)
            lineTo(15f, 15f)
            moveTo(9f, 2f)
            lineTo(15f, 2f)
        }
    }

    val Volume: ImageVector by lazy {
        strokeIcon("Volume") {
            moveTo(11f, 5f)
            lineTo(6f, 9f)
            lineTo(3f, 9f)
            lineTo(3f, 15f)
            lineTo(6f, 15f)
            lineTo(11f, 19f)
            close()
            moveTo(15.5f, 8.5f)
            arcTo(5f, 5f, 0f, false, true, 15.5f, 15.5f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            moveTo(9f, 6f)
            lineTo(15f, 12f)
            lineTo(9f, 18f)
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            moveTo(12f, 8.5f)
            arcTo(3.5f, 3.5f, 0f, true, false, 12f, 15.5f)
            arcTo(3.5f, 3.5f, 0f, true, false, 12f, 8.5f)
            moveTo(12f, 2.5f)
            lineTo(12f, 5f)
            moveTo(12f, 19f)
            lineTo(12f, 21.5f)
            moveTo(4.93f, 4.93f)
            lineTo(6.7f, 6.7f)
            moveTo(17.3f, 17.3f)
            lineTo(19.07f, 19.07f)
            moveTo(2.5f, 12f)
            lineTo(5f, 12f)
            moveTo(19f, 12f)
            lineTo(21.5f, 12f)
            moveTo(4.93f, 19.07f)
            lineTo(6.7f, 17.3f)
            moveTo(17.3f, 6.7f)
            lineTo(19.07f, 4.93f)
        }
    }
}
