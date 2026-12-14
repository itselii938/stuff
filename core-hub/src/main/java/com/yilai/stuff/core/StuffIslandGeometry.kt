package com.yilai.stuff.core

/**
 * One source of truth for the island's shape and position.
 *
 * The old code positioned the island with `Modifier.padding(top = 6.dp + offsetY)`, and Compose
 * throws `IllegalArgumentException: Padding must be non-negative` the moment that expression goes
 * under zero. The slider allowed -24, so any value below -6 crashed layout, and because the value
 * was already persisted, every launch after it crashed in the same place.
 *
 * Nothing outside this file should do island arithmetic. [resolve] is the only way to build one, it
 * rejects NaN and infinities, and it never produces a negative top padding. -6 offset means flush
 * with the top edge, which is the lowest the user can drag it.
 */
data class StuffIslandGeometry(
    val offsetY: Float,
    val widthScale: Float,
    val heightDp: Float
) {

    /** Distance from the top of the shell to the island. Never negative. */
    val topDp: Float
        get() = (BASE_TOP_DP + offsetY).coerceAtLeast(0f)

    /** Idle pill width at [widthScale]. */
    fun pillWidthDp(): Float = 86f * widthScale

    /** Text column width in the collapsed capsule. */
    fun titleWidthDp(): Float = 140f * widthScale

    /** Width of the expanded card. */
    fun cardWidthDp(): Float = 260f * widthScale

    companion object {
        /** Gap the island keeps from the very top when the offset is zero. */
        const val BASE_TOP_DP = 6f

        /** Flush with the top edge at -6, no further. */
        val OFFSET_RANGE = -BASE_TOP_DP..80f
        val WIDTH_RANGE = 0.7f..1.5f
        val HEIGHT_RANGE = 20f..60f

        val DEFAULT = StuffIslandGeometry(offsetY = 0f, widthScale = 1f, heightDp = 34f)

        fun resolve(offsetY: Float, widthScale: Float, heightDp: Float): StuffIslandGeometry =
            StuffIslandGeometry(
                offsetY = offsetY.finiteOr(DEFAULT.offsetY, OFFSET_RANGE),
                widthScale = widthScale.finiteOr(DEFAULT.widthScale, WIDTH_RANGE),
                heightDp = heightDp.finiteOr(DEFAULT.heightDp, HEIGHT_RANGE)
            )

        private fun Float.finiteOr(def: Float, range: ClosedFloatingPointRange<Float>): Float =
            if (isFinite()) coerceIn(range) else def
    }
}
