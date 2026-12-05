package cn.kasuminova.astd.renderer.crystal

import cn.kasuminova.astd.api.AstdLog
import cn.kasuminova.astd.internal.i18n.I18n
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ViewportAPI
import org.lazywizard.lazylib.ui.FontException
import org.lazywizard.lazylib.ui.LazyFont
import org.lwjgl.opengl.GL11
import java.awt.Color
import kotlin.math.roundToInt

internal data class PlatingBarColors(
    val fill: Color,
    val border: Color,
)

internal object CrystalPlatingBarStyle {

    const val BLEED_THRESHOLD = 0.15f

    private val CONDENSED_FILL = Color(115, 228, 255)
    private val CONDENSED_BORDER = Color(48, 108, 134, 230)

    private val PRECIPITATE_FILL = Color(186, 128, 255)
    private val PRECIPITATE_BORDER = Color(86, 56, 134, 230)

    private val VENT_FILL = Color(225, 245, 255)
    private val VENT_BORDER = Color(112, 136, 152, 230)

    private val CRITICAL_FILL = Color(255, 92, 108)
    private val CRITICAL_BORDER = Color(136, 46, 56, 230)

    private val OVERLOAD_FILL = Color(255, 122, 76)
    private val OVERLOAD_BORDER = Color(138, 62, 36, 230)

    fun resolveColors(
        platingRatio: Float,
        stanceBlend: Float,
        ventLevel: Float,
        isVenting: Boolean,
        isOverloaded: Boolean,
    ): PlatingBarColors {
        if (isOverloaded) {
            return PlatingBarColors(OVERLOAD_FILL, OVERLOAD_BORDER)
        }

        val ratio = clampUnit(platingRatio)
        val stance = clampUnit(stanceBlend)
        val baseColors = if (ratio < BLEED_THRESHOLD) {
            PlatingBarColors(CRITICAL_FILL, CRITICAL_BORDER)
        } else {
            PlatingBarColors(
                fill = lerpColor(CONDENSED_FILL, PRECIPITATE_FILL, stance),
                border = lerpColor(CONDENSED_BORDER, PRECIPITATE_BORDER, stance),
            )
        }

        val safeVent = clampUnit(ventLevel)
        val ventWeight = if (isVenting) maxOf(safeVent, 0.85f) else safeVent
        if (ventWeight <= 0.01f) return baseColors

        return PlatingBarColors(
            fill = lerpColor(baseColors.fill, VENT_FILL, ventWeight),
            border = lerpColor(baseColors.border, VENT_BORDER, ventWeight),
        )
    }

    internal fun clampUnit(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

    private fun lerpColor(a: Color, b: Color, t: Float): Color {
        val clamped = clampUnit(t)
        return Color(
            lerpChannel(a.red, b.red, clamped),
            lerpChannel(a.green, b.green, clamped),
            lerpChannel(a.blue, b.blue, clamped),
            lerpChannel(a.alpha, b.alpha, clamped),
        )
    }

    private fun lerpChannel(a: Int, b: Int, t: Float): Int =
        (a + (b - a) * t).roundToInt().coerceIn(0, 255)
}

internal class CrystalPlatingStatusBarRenderer {

    private var labelDrawable: LazyFont.DrawableString? = null
    private var labelFontLoadFailed: Boolean = false

    fun render(
        engine: CombatEngineAPI,
        viewport: ViewportAPI,
        states: List<CrystalShipVisualState>,
    ) {
        if (!engine.isUIShowingHUD || states.isEmpty()) return
        val commandAlpha = CrystalPlatingBarStyle.clampUnit(1f - (engine.combatUI?.commandUIOpacity ?: 0f))
        val dialogMult = if (engine.isUIShowingDialog) DIALOG_ALPHA_MULT else 1f
        val uiAlpha = CrystalPlatingBarStyle.clampUnit(commandAlpha * dialogMult * viewport.alphaMult)
        if (uiAlpha <= 0.005f) return

        val rawViewMult = viewport.viewMult
        val viewMult = if (rawViewMult.isFinite()) rawViewMult.coerceAtLeast(0.01f) else 1f
        val drawable = resolveLabelDrawable()

        // 固定在 GL_MODELVIEW 执行，避免 LazyFont.draw 的 push/pop 触碰投影矩阵栈。
        GL11.glPushAttrib(
            GL11.GL_TRANSFORM_BIT or
                GL11.GL_ENABLE_BIT or
                GL11.GL_TEXTURE_BIT or
                GL11.GL_COLOR_BUFFER_BIT or
                GL11.GL_CURRENT_BIT or
                GL11.GL_LINE_BIT,
        )
        GL11.glMatrixMode(GL11.GL_MODELVIEW)
        GL11.glPushMatrix()
        try {
            for (state in states) {
                val ship = state.ship
                if (!state.hasPlating || ship.isFighter || ship.isHulk || !ship.isAlive) continue
                if (!viewport.isNearViewport(ship.location, ship.collisionRadius + VIEWPORT_CULL_MARGIN)) continue
                drawShipBar(viewport, ship, state, viewMult, uiAlpha, drawable)
            }
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW)
            GL11.glPopMatrix()
            GL11.glPopAttrib()
        }
    }

    fun cleanup() {
        labelDrawable?.dispose()
        labelDrawable = null
        labelFontLoadFailed = false
    }

    private fun drawShipBar(
        viewport: ViewportAPI,
        ship: ShipAPI,
        state: CrystalShipVisualState,
        viewMult: Float,
        uiAlpha: Float,
        drawable: LazyFont.DrawableString?,
    ) {
        val fill = CrystalPlatingBarStyle.clampUnit(state.platingRatio)
        val tracker = ship.fluxTracker
        val colors = CrystalPlatingBarStyle.resolveColors(
            platingRatio = fill,
            stanceBlend = state.stanceBlend,
            ventLevel = state.ventLevel,
            isVenting = tracker?.isVenting == true,
            isOverloaded = tracker?.isOverloaded == true,
        )

        val screenX = viewport.convertWorldXtoScreenX(ship.location.x).toInt().toFloat()
        val screenY = viewport.convertWorldYtoScreenY(ship.location.y).toInt().toFloat()
        val offsetX = (-ship.collisionRadius / viewMult).toInt().toFloat()
        val offsetY = (ship.collisionRadius / viewMult).toInt().toFloat()

        val barX = screenX + offsetX
        val barY = screenY + BAR_OFFSET_Y + offsetY
        val shadowX = barX + 1f
        val shadowY = barY - 1f
        val fillWidth = (BAR_WIDTH * fill).toInt().toFloat()

        GL11.glDisable(GL11.GL_TEXTURE_2D)
        GL11.glEnable(GL11.GL_BLEND)
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA)

        if (fillWidth > 0f) {
            GL11.glBegin(GL11.GL_TRIANGLE_STRIP)
            GL11.glColor4f(0f, 0f, 0f, uiAlpha)
            GL11.glVertex2f(shadowX - 1f, shadowY)
            GL11.glVertex2f(shadowX + fillWidth, shadowY)
            GL11.glVertex2f(shadowX - 1f, shadowY + BAR_HEIGHT + 1f)
            GL11.glVertex2f(shadowX + fillWidth, shadowY + BAR_HEIGHT + 1f)
            GL11.glEnd()
        }

        val border = colors.border
        val borderAlpha = uiAlpha * (border.alpha / 255f)
        GL11.glLineWidth(1f)
        GL11.glBegin(GL11.GL_LINES)
        drawBarBorderVertices(shadowX, shadowY, 0f, 0f, 0f, uiAlpha)
        drawBarBorderVertices(barX, barY, 0f, 0f, 0f, uiAlpha)
        drawBarBorderVertices(
            barX,
            barY,
            border.red / 255f,
            border.green / 255f,
            border.blue / 255f,
            borderAlpha,
        )
        GL11.glEnd()

        val fillColor = colors.fill
        if (fillWidth > 0f) {
            GL11.glBegin(GL11.GL_TRIANGLE_STRIP)
            GL11.glColor4f(
                fillColor.red / 255f,
                fillColor.green / 255f,
                fillColor.blue / 255f,
                uiAlpha * (fillColor.alpha / 255f),
            )
            GL11.glVertex2f(barX, barY)
            GL11.glVertex2f(barX + fillWidth, barY)
            GL11.glVertex2f(barX, barY + BAR_HEIGHT)
            GL11.glVertex2f(barX + fillWidth, barY + BAR_HEIGHT)
            GL11.glEnd()
        }

        if (drawable == null) return
        val labelX = barX - LABEL_GAP
        val labelY = barY + BAR_HEIGHT / 2f
        val textAlpha = (uiAlpha * (fillColor.alpha / 255f) * 255f).roundToInt().coerceIn(0, 255)
        val shadowTextAlpha = (uiAlpha * 255f).roundToInt().coerceIn(0, 255)

        drawable.baseColor = Color(0, 0, 0, shadowTextAlpha)
        drawable.draw(labelX + 1f, labelY - 1f)
        drawable.baseColor = Color(fillColor.red, fillColor.green, fillColor.blue, textAlpha)
        drawable.draw(labelX, labelY)
    }

    private fun drawBarBorderVertices(x: Float, y: Float, r: Float, g: Float, b: Float, a: Float) {
        GL11.glColor4f(r, g, b, a)
        GL11.glVertex2f(x, y - 1f)
        GL11.glVertex2f(x + 3f, y - 1f)
        GL11.glVertex2f(x, y + BAR_HEIGHT)
        GL11.glVertex2f(x + 3f, y + BAR_HEIGHT)
        GL11.glVertex2f(x + BAR_WIDTH, y)
        GL11.glVertex2f(x + BAR_WIDTH, y + BAR_HEIGHT)
    }

    private fun resolveLabelDrawable(): LazyFont.DrawableString? {
        labelDrawable?.let { return it }
        if (labelFontLoadFailed) return null
        return try {
            val font = LazyFont.loadFont(LABEL_FONT_PATH)
            val labelText = I18n[I18n.Categories.MOD, LABEL_I18N_KEY]
            val drawable = font.createText(labelText, Color.WHITE, LABEL_FONT_SIZE, Float.MAX_VALUE, Float.MAX_VALUE)
            drawable.anchor = LazyFont.TextAnchor.CENTER_RIGHT
            drawable.alignment = LazyFont.TextAlignment.RIGHT
            labelDrawable = drawable
            drawable
        } catch (e: FontException) {
            labelFontLoadFailed = true
            log.warn("[ASTD] 异构晶层状态条字体加载失败（$LABEL_FONT_PATH），状态条标签将缺席", e)
            null
        } catch (e: RuntimeException) {
            labelFontLoadFailed = true
            log.warn("[ASTD] 异构晶层状态条字体初始化失败（$LABEL_FONT_PATH），状态条标签将缺席", e)
            null
        }
    }

    companion object {
        private const val BAR_OFFSET_Y = 16f
        private const val BAR_WIDTH = 59f
        private const val BAR_HEIGHT = 5f
        private const val LABEL_GAP = 5f
        private const val LABEL_FONT_SIZE = 10f
        private const val LABEL_FONT_PATH = "graphics/fonts/victor10.fnt"
        private const val LABEL_I18N_KEY = "ui.crystal.plating.hud.title"
        private const val DIALOG_ALPHA_MULT = 0.33f
        private const val VIEWPORT_CULL_MARGIN = 160f

        private val log = AstdLog.logger
    }
}
