package com.swayink.studio.core.engine

/**
 * Screen form-factor buckets derived purely from logical dp dimensions.
 */
enum class StudioLayoutMode {
    PHONE_PORTRAIT,
    PHONE_LANDSCAPE,
    TABLET
}

/**
 * Viewport padding in dp reserved around the fitted canvas for chrome bars.
 */
data class CanvasFitInsets(
    val leftDp: Float,
    val topDp: Float,
    val rightDp: Float,
    val bottomDp: Float
)

/**
 * Resolved responsive metrics consumed by UI screens, panels, dialogs, and overlays.
 */
data class StudioLayoutMetrics(
    val mode: StudioLayoutMode,
    val widthDp: Int,
    val heightDp: Int
) {
    val isPhone: Boolean get() = mode != StudioLayoutMode.TABLET
    val isCompactWidth: Boolean get() = mode == StudioLayoutMode.PHONE_PORTRAIT
    val isPhoneLandscape: Boolean get() = mode == StudioLayoutMode.PHONE_LANDSCAPE
    val isTablet: Boolean get() = mode == StudioLayoutMode.TABLET
    val isNarrowHeader: Boolean get() = widthDp < 840
    val useBottomSheetInspector: Boolean get() = mode == StudioLayoutMode.PHONE_PORTRAIT

    val radialOuterRadiusDp: Float get() = if (isPhone) 118f else 142f
    val radialInnerRadiusDp: Float get() = if (isPhone) 34f else 42f
    val radialItemOrbitDp: Float get() = if (isPhone) 78f else 94f
    val radialWheelSizeDp: Float get() = if (isPhone) 252f else 300f
}

/**
 * Pure-Kotlin window size classifier for phones (portrait/landscape) and tablets.
 */
object AdaptiveLayoutClassifier {

    fun classify(widthDp: Int, heightDp: Int): StudioLayoutMetrics {
        val safeW = widthDp.coerceAtLeast(1)
        val safeH = heightDp.coerceAtLeast(1)
        val mode = when {
            safeW < 600 && safeH >= safeW -> StudioLayoutMode.PHONE_PORTRAIT
            safeH < 500 && safeW > safeH -> StudioLayoutMode.PHONE_LANDSCAPE
            safeW < 600 -> StudioLayoutMode.PHONE_PORTRAIT
            else -> StudioLayoutMode.TABLET
        }
        return StudioLayoutMetrics(
            mode = mode,
            widthDp = safeW,
            heightDp = safeH
        )
    }

    fun computeCanvasFitPaddingDp(widthDp: Float, heightDp: Float): CanvasFitInsets {
        val metrics = classify(
            widthDp = widthDp.toInt().coerceAtLeast(1),
            heightDp = heightDp.toInt().coerceAtLeast(1)
        )
        return when (metrics.mode) {
            StudioLayoutMode.PHONE_PORTRAIT -> CanvasFitInsets(
                leftDp = 24f,
                topDp = 84f,
                rightDp = 24f,
                bottomDp = 92f
            )
            StudioLayoutMode.PHONE_LANDSCAPE -> CanvasFitInsets(
                leftDp = 56f,
                topDp = 58f,
                rightDp = 24f,
                bottomDp = 18f
            )
            StudioLayoutMode.TABLET -> CanvasFitInsets(
                leftDp = 56f,
                topDp = 64f,
                rightDp = 56f,
                bottomDp = 56f
            )
        }
    }
}
