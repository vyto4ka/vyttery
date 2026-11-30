package uwu.vyto4ka.vyttery.widget

import android.util.SizeF

enum class WidgetLayoutTier {
    TILE_1X1,
    NARROW_1X2,
    COMPACT_2X1,
    WIDE_BAR_4X1,
    SQUARE_2X2,
    MEDIUM_4X2,
    LARGE_4X3
}

/**
 * Maps exact Android 12+ `SizeF(widthDp, heightDp)` dimensions from Pixel Launcher,
 * Oppo ColorOS, OneUI, and AOSP launchers to dedicated responsive layouts (1×1 through 4×3).
 */
object WidgetSizeClassifier {

    fun classify(sizeDp: SizeF): WidgetLayoutTier =
        classify(widthDp = sizeDp.width, heightDp = sizeDp.height)

    fun classify(widthDp: Float, heightDp: Float): WidgetLayoutTier {
        val w = widthDp.coerceAtLeast(40f)
        val h = heightDp.coerceAtLeast(40f)

        // Single-column width (~56..112dp on 4x5 and 5x6 grids)
        if (w < 114f) {
            return if (h < 114f) {
                WidgetLayoutTier.TILE_1X1
            } else {
                WidgetLayoutTier.NARROW_1X2
            }
        }

        // Single-row height (~56..115dp)
        if (h < 118f) {
            return if (w < 228f) {
                WidgetLayoutTier.COMPACT_2X1
            } else {
                WidgetLayoutTier.WIDE_BAR_4X1
            }
        }

        // Multi-row layouts: 2 columns vs 3–4 columns, 2 rows vs 3+ rows
        if (w < 232f) {
            return WidgetLayoutTier.SQUARE_2X2
        }

        return if (h < 222f) {
            WidgetLayoutTier.MEDIUM_4X2
        } else {
            WidgetLayoutTier.LARGE_4X3
        }
    }
}
