package cn.kasuminova.astd.impl.render

import java.awt.Color

internal object BeamMath {

    fun colorLerp(a: Color, b: Color, t: Float): Color {
        val tt = t.coerceIn(0f, 1f)
        return Color(
            (a.red + (b.red - a.red) * tt).toInt().coerceIn(0, 255),
            (a.green + (b.green - a.green) * tt).toInt().coerceIn(0, 255),
            (a.blue + (b.blue - a.blue) * tt).toInt().coerceIn(0, 255),
            (a.alpha + (b.alpha - a.alpha) * tt).toInt().coerceIn(0, 255),
        )
    }
}
