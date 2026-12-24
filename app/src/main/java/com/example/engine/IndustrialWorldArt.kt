package com.example.engine

/** Original compact pixel masks in the existing atlas; no external textures. */
object IndustrialGlyphs {
    const val PLAYER = '\uE000'
    const val VISOR = '\uE001'
    const val HOSTILE = '\uE002'
    const val TERMINAL = '\uE003'
    const val LOCKER = '\uE004'
    const val SWITCH = '\uE005'
    const val BEACON = '\uE006'
    const val VENDOR = '\uE007'
    const val GATE = '\uE008'
    const val SHADOW = '\uE009'
}

/** Solid shapes share the existing batched glyph pipeline (transparent space + opaque background). */
internal class IndustrialWorldArt(
    private val buffer: AsciiCharacterBuffer,
    private val gx: Float,
    private val gy: Float,
    private val light: Float,
    private val tintR: Float,
    private val tintG: Float,
    private val tintB: Float
) {
    private fun red(rgb: Int) = ((rgb shr 16) and 255) / 255f
    private fun green(rgb: Int) = ((rgb shr 8) and 255) / 255f
    private fun blue(rgb: Int) = (rgb and 255) / 255f

    fun face(x0: Float, y0: Float, x1: Float, y1: Float,
             x2: Float, y2: Float, x3: Float, y3: Float, rgb: Int, alpha: Float = 1f) {
        buffer.pushQuad(x0, y0, x1, y1, x2, y2, x3, y3, 0f, ' ',
            0f, 0f, 0f, 0f, red(rgb), green(rgb), blue(rgb), alpha,
            lightIntensity = light, tintR = tintR, tintG = tintG, tintB = tintB,
            gridX = gx, gridY = gy)
    }

    fun diamond(x: Float, y: Float, hw: Float, hh: Float, rgb: Int, alpha: Float = 1f) =
        face(x, y - hh, x + hw, y, x, y + hh, x - hw, y, rgb, alpha)

    fun rect(x: Float, y: Float, hw: Float, hh: Float, rgb: Int, alpha: Float = 1f) =
        face(x - hw, y - hh, x + hw, y - hh, x + hw, y + hh, x - hw, y + hh, rgb, alpha)

    fun wall(x: Float, y: Float, hw: Float, hh: Float, height: Float, selected: Boolean) {
        val top = y - height
        face(x - hw, top, x, top + hh, x, y + hh, x - hw, y, 0x4A5961)
        face(x, top + hh, x + hw, top, x + hw, y, x, y + hh, 0x29343D)
        diamond(x, top, hw, hh, if (selected) 0xE4BB60 else 0x475A63)
        diamond(x, top, hw * 0.93f, hh * 0.86f, 0x7B8990)
    }

    fun glyph(x: Float, y: Float, hw: Float, hh: Float, char: Char, rgb: Int,
              alpha: Float = 1f, emissive: Boolean = false) {
        buffer.pushCharCell(cx = x, cy = y, halfW = hw, halfH = hh, z = 0f,
            char = char, fgR = red(rgb), fgG = green(rgb), fgB = blue(rgb), fgA = alpha,
            lightIntensity = if (emissive) light.coerceAtLeast(1.15f) else light,
            tintR = tintR, tintG = tintG, tintB = tintB, gridX = gx, gridY = gy)
    }
}
