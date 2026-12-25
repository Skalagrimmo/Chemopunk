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

/** Distinct palettes and material masks for the three existing world regions. */
internal enum class IndustrialZoneArt(
    val floor: Int, val floorAlt: Int, val seam: Int, val floorDetail: Int,
    val wallLeft: Int, val wallRight: Int, val roofEdge: Int, val roof: Int,
    val floorMask: Char, val wallMask: Char
) {
    LAB(0x475B65, 0x50636B, 0x25323A, 0x35494F,
        0x52646C, 0x303D45, 0x475B65, 0x83969B, IndustrialSprites.PLATE, IndustrialSprites.PANEL),
    SEWERS(0x455745, 0x4D604D, 0x202E26, 0x2D3E35,
        0x516453, 0x2E4339, 0x455747, 0x718776, IndustrialSprites.GRATE, IndustrialSprites.RUST),
    SURFACE(0x645B54, 0x6F645A, 0x38312E, 0x49423C,
        0x786B5B, 0x4B443D, 0x65594F, 0x9A8D7D, IndustrialSprites.CRACKED, IndustrialSprites.RUST);

    companion object {
        fun fromZoneId(zoneId: String): IndustrialZoneArt = when (zoneId) {
            "sewers" -> SEWERS
            "surface" -> SURFACE
            else -> LAB
        }
    }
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

    private fun materialFace(x0: Float, y0: Float, x1: Float, y1: Float,
                             x2: Float, y2: Float, x3: Float, y3: Float,
                             base: Int, detail: Int, mask: Char) {
        buffer.pushQuad(x0, y0, x1, y1, x2, y2, x3, y3, 0f, mask,
            red(detail), green(detail), blue(detail), 1f,
            red(base), green(base), blue(base), 1f,
            lightIntensity = light, tintR = tintR, tintG = tintG, tintB = tintB,
            gridX = gx, gridY = gy)
    }

    fun materialDiamond(x: Float, y: Float, hw: Float, hh: Float,
                        base: Int, detail: Int, mask: Char) =
        materialFace(x, y - hh, x + hw, y, x, y + hh, x - hw, y, base, detail, mask)

    fun wall(x: Float, y: Float, hw: Float, hh: Float, height: Float, selected: Boolean,
             theme: IndustrialZoneArt = IndustrialZoneArt.LAB) {
        val top = y - height
        materialFace(x - hw, top, x, top + hh, x, y + hh, x - hw, y,
            theme.wallLeft, theme.wallRight, theme.wallMask)
        materialFace(x, top + hh, x + hw, top, x + hw, y, x, y + hh,
            theme.wallRight, theme.seam, theme.wallMask)
        diamond(x, top, hw, hh, if (selected) 0xE4BB60 else theme.roofEdge)
        materialDiamond(x, top, hw * 0.93f, hh * 0.86f, theme.roof, theme.roofEdge, theme.floorMask)
    }

    fun sprite(x: Float, y: Float, hw: Float, hh: Float, char: Char) =
        glyph(x, y, hw, hh, char, 0xFFFFFF, 1f, true)

    fun glyph(x: Float, y: Float, hw: Float, hh: Float, char: Char, rgb: Int,
              alpha: Float = 1f, emissive: Boolean = false) {
        buffer.pushCharCell(cx = x, cy = y, halfW = hw, halfH = hh, z = 0f,
            char = char, fgR = red(rgb), fgG = green(rgb), fgB = blue(rgb), fgA = alpha,
            lightIntensity = if (emissive) light.coerceAtLeast(1.15f) else light,
            tintR = tintR, tintG = tintG, tintB = tintB, gridX = gx, gridY = gy)
    }
}
