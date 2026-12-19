package com.shahsara.segaclub

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

internal const val KeyTilt = -11f

internal data class ConsoleLayout(
    val pad: Float, val key: Float, val gridWidth: Float, val gridHeight: Float,
    val inset: Float, val bottom: Float
) {
    val left get() = pad + 12f
    val right get() = gridWidth + inset + 5f
}

// Dimensions are in dp, after system bars and the cutout have been removed.
internal fun consoleLayout(width: Float, height: Float, console: RetroConsole): ConsoleLayout {
    val pad = minOf(width * .17f, height - 108f).coerceIn(112f, 148f)
    val key = minOf(width * .066f, height * .16f).coerceIn(48f, 62f)
    val inset = (width * .023f).coerceIn(14f, 26f)
    val bottom = (height * .044f).coerceIn(8f, 22f)
    val angle = Math.toRadians(-KeyTilt.toDouble())
    val w = 3 * key + 12
    val h = 2 * key + 6
    // Include all four rotated corners and round outwards for fractional densities.
    val gridWidth = when (console) {
        RetroConsole.SEGA -> ceil(w * cos(angle) + h * sin(angle)).toFloat() + 2
        RetroConsole.NES -> 117f
        else -> 122f
    }
    val gridHeight = ceil(h * cos(angle) + w * sin(angle)).toFloat() + 2
    return ConsoleLayout(pad, key, gridWidth, gridHeight, inset, bottom)
}
