package uwu.vyto4ka.vyttery.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Uniform 24dp viewport vector icon set with consistent 1.9dp rounded stroke geometry
 * (07-ui-unslop Pass 3: single style, single stroke weight, zero emoji substitutes).
 */
object VytteryIcons {

    private const val STROKE = 1.9f

    val History: ImageVector by lazy {
        strokeIcon("History") {
            // Circular clock arc + hands
            moveTo(3.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 6.0f, 18.0f)
            moveTo(3.5f, 7.5f)
            lineTo(3.5f, 12f)
            lineTo(8.0f, 12f)
            moveTo(12f, 7.5f)
            lineTo(12f, 12f)
            lineTo(15.2f, 13.8f)
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            // Clean horizontal sliders (instrument-style settings icon)
            moveTo(4f, 7f)
            lineTo(10f, 7f)
            moveTo(14f, 7f)
            lineTo(20f, 7f)
            moveTo(12f, 5f)
            arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 12f, 9f)
            arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 12f, 5f)

            moveTo(4f, 17f)
            lineTo(8f, 17f)
            moveTo(12f, 17f)
            lineTo(20f, 17f)
            moveTo(10f, 15f)
            arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 10f, 19f)
            arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 10f, 15f)
        }
    }

    val Reset: ImageVector by lazy {
        strokeIcon("Reset") {
            moveTo(19.5f, 12f)
            arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 17.3f, 6.7f)
            moveTo(19.5f, 4.5f)
            lineTo(19.5f, 8.5f)
            lineTo(15.5f, 8.5f)
        }
    }

    val ArrowBack: ImageVector by lazy {
        strokeIcon("ArrowBack") {
            moveTo(19f, 12f)
            lineTo(5f, 12f)
            moveTo(11f, 6f)
            lineTo(5f, 12f)
            lineTo(11f, 18f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            moveTo(9.5f, 6.5f)
            lineTo(15f, 12f)
            lineTo(9.5f, 17.5f)
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            moveTo(5f, 12.5f)
            lineTo(9.5f, 17f)
            lineTo(19f, 7.5f)
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("Copy") {
            moveTo(9f, 9f)
            lineTo(18f, 9f)
            lineTo(18f, 19f)
            lineTo(9f, 19f)
            close()
            moveTo(15f, 9f)
            lineTo(15f, 5f)
            lineTo(6f, 5f)
            lineTo(6f, 15f)
            lineTo(9f, 15f)
        }
    }

    val Bolt: ImageVector by lazy {
        strokeIcon("Bolt") {
            moveTo(13f, 3.5f)
            lineTo(6.5f, 13f)
            lineTo(12f, 13f)
            lineTo(11f, 20.5f)
            lineTo(17.5f, 11f)
            lineTo(12f, 11f)
            close()
        }
    }

    val Screen: ImageVector by lazy {
        strokeIcon("Screen") {
            moveTo(7.5f, 3.5f)
            lineTo(16.5f, 3.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 18f, 5f)
            lineTo(18f, 19f)
            arcTo(1.5f, 1.5f, 0f, false, true, 16.5f, 20.5f)
            lineTo(7.5f, 20.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 6f, 19f)
            lineTo(6f, 5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 7.5f, 3.5f)
            moveTo(10.5f, 17.5f)
            lineTo(13.5f, 17.5f)
        }
    }

    val Cellular: ImageVector by lazy {
        strokeIcon("Cellular") {
            moveTo(5f, 19f)
            lineTo(5f, 15f)
            moveTo(9.6f, 19f)
            lineTo(9.6f, 11.5f)
            moveTo(14.3f, 19f)
            lineTo(14.3f, 8f)
            moveTo(19f, 19f)
            lineTo(19f, 4.5f)
        }
    }

    val Wifi: ImageVector by lazy {
        strokeIcon("Wifi") {
            moveTo(3.5f, 9f)
            quadTo(12f, 2.5f, 20.5f, 9f)
            moveTo(6.8f, 12.8f)
            quadTo(12f, 8.3f, 17.2f, 12.8f)
            moveTo(10.2f, 16.5f)
            quadTo(12f, 15.0f, 13.8f, 16.5f)
            moveTo(12f, 19.2f)
            lineTo(12.01f, 19.2f)
        }
    }

    val Cpu: ImageVector by lazy {
        strokeIcon("Cpu") {
            moveTo(7.5f, 7.5f)
            lineTo(16.5f, 7.5f)
            lineTo(16.5f, 16.5f)
            lineTo(7.5f, 16.5f)
            close()
            moveTo(9.5f, 4.5f); lineTo(9.5f, 7.5f)
            moveTo(14.5f, 4.5f); lineTo(14.5f, 7.5f)
            moveTo(9.5f, 16.5f); lineTo(9.5f, 19.5f)
            moveTo(14.5f, 16.5f); lineTo(14.5f, 19.5f)
            moveTo(4.5f, 9.5f); lineTo(7.5f, 9.5f)
            moveTo(4.5f, 14.5f); lineTo(7.5f, 14.5f)
            moveTo(16.5f, 9.5f); lineTo(19.5f, 9.5f)
            moveTo(16.5f, 14.5f); lineTo(19.5f, 14.5f)
        }
    }

    val DeepSleep: ImageVector by lazy {
        strokeIcon("DeepSleep") {
            moveTo(15.5f, 4.2f)
            arcTo(7.8f, 7.8f, 0f, isMoreThanHalf = true, isPositiveArc = false, 19.8f, 15.5f)
            arcTo(6.2f, 6.2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 15.5f, 4.2f)
        }
    }

    val Bluetooth: ImageVector by lazy {
        strokeIcon("Bluetooth") {
            moveTo(7.5f, 8f)
            lineTo(16.5f, 16f)
            lineTo(12f, 20f)
            lineTo(12f, 4f)
            lineTo(16.5f, 8f)
            lineTo(7.5f, 16f)
        }
    }

    val AppCube: ImageVector by lazy {
        strokeIcon("AppCube") {
            moveTo(6.5f, 6.5f)
            lineTo(17.5f, 6.5f)
            lineTo(17.5f, 17.5f)
            lineTo(6.5f, 17.5f)
            close()
            moveTo(12f, 6.5f)
            lineTo(12f, 17.5f)
            moveTo(6.5f, 12f)
            lineTo(17.5f, 12f)
        }
    }

    private inline fun strokeIcon(
        name: String,
        crossinline builder: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = builder
            )
        }.build()
    }
}
