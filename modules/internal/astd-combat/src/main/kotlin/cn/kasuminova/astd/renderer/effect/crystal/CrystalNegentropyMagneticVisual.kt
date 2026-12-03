package cn.kasuminova.astd.renderer.effect.crystal

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseCombatLayeredRenderingPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ViewportAPI
import com.fs.starfarer.api.graphics.SpriteAPI
import com.fs.starfarer.api.impl.campaign.terrain.AuroraRenderer
import com.fs.starfarer.api.impl.campaign.terrain.RangeBlockerUtil
import org.lwjgl.opengl.GL11
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.EnumSet
import kotlin.math.sin

class CrystalNegentropyMagneticVisual private constructor(
    private val engine: CombatEngineAPI,
    private val ship: ShipAPI,
    private val texture: SpriteAPI,
) : BaseCombatLayeredRenderingPlugin(LAYER), AuroraRenderer.AuroraRendererDelegate {

    private val auroraRenderer = AuroraRenderer(this)

    private var coreColor = Color(190, 235, 255, MAGNETIC_ALPHA)
    private var fringeColor = Color(155, 115, 255, MAGNETIC_ALPHA)
    private var fieldBlend = 0f
    private var innerRadius = 60f
    private var outerRadius = 400f
    private var elapsed = 0f
    private var disposed = false

    override fun isExpired(): Boolean = disposed

    val expired: Boolean get() = disposed || entity == null

    fun update(core: Color, fringe: Color, fieldBlend: Float, fieldRadius: Float) {
        this.coreColor = withAlpha(core)
        this.fringeColor = withAlpha(fringe)
        this.fieldBlend = fieldBlend.coerceIn(0f, 1f)
        applyEdgeBandRadii(fieldRadius)
        entity?.location?.set(ship.location)
    }

    private fun applyEdgeBandRadii(fieldRadius: Float) {
        val outer = fieldRadius.coerceAtLeast(MIN_OUTER_RADIUS)
        val inner = (outer - EDGE_BAND_WIDTH).coerceAtLeast(outer * MIN_INNER_RATIO)
        innerRadius = inner
        outerRadius = outer
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        entity?.let { engine.removeEntity(it) }
    }

    override fun getActiveLayers(): EnumSet<CombatEngineLayers> = EnumSet.of(LAYER)

    override fun getRenderRadius(): Float = outerRadius * 1.25f + 120f

    override fun advance(amount: Float) {
        if (disposed || engine.isPaused || amount <= 0f) return
        if (!engine.isEntityInPlay(ship) || ship.isHulk || !ship.isAlive) {
            dispose()
            return
        }
        elapsed += amount
        if (Global.getSector() != null) {
            auroraRenderer.advance(amount)
        }
        entity?.location?.set(ship.location)
    }

    override fun render(layer: CombatEngineLayers, viewport: ViewportAPI) {
        if (disposed || layer != LAYER) return
        val alpha = fieldBlend * viewport.alphaMult * RENDER_ALPHA_MULT
        if (alpha <= 0.001f) return

        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT or GL11.GL_COLOR_BUFFER_BIT or GL11.GL_CURRENT_BIT or GL11.GL_TEXTURE_BIT,
        )
        try {
            auroraRenderer.render(alpha)
        } finally {
            GL11.glPopAttrib()
        }
    }

    override fun getAuroraInnerRadius(): Float = innerRadius

    override fun getAuroraOuterRadius(): Float = outerRadius

    override fun getAuroraCenterLoc(): Vector2f = Vector2f(ship.location)

    override fun getAuroraColorForAngle(angle: Float): Color {
        val mix = (sin(Math.toRadians((angle * 2f).toDouble())).toFloat() + 1f) * 0.5f
        return Color(
            (fringeColor.red + (coreColor.red - fringeColor.red) * mix).toInt().coerceIn(0, 255),
            (fringeColor.green + (coreColor.green - fringeColor.green) * mix).toInt().coerceIn(0, 255),
            (fringeColor.blue + (coreColor.blue - fringeColor.blue) * mix).toInt().coerceIn(0, 255),
            (fringeColor.alpha + (coreColor.alpha - fringeColor.alpha) * mix).toInt().coerceIn(0, 255),
        )
    }

    override fun getAuroraAlphaMultForAngle(angle: Float): Float = 1f

    override fun getAuroraShortenMult(angle: Float): Float = PULSE_SHORTEN_MULT

    override fun getAuroraInnerOffsetMult(angle: Float): Float = 1f

    override fun getAuroraThicknessMult(angle: Float): Float =
        1f + THICKNESS_BREATHE_AMPLITUDE * sin(elapsed * THICKNESS_BREATHE_SPEED + Math.toRadians((angle * 2f).toDouble())).toFloat()

    override fun getAuroraThicknessFlat(angle: Float): Float = 0f

    override fun getAuroraTexPerSegmentMult(): Float = 1f

    override fun getAuroraBandWidthInTexture(): Float = BAND_WIDTH_IN_TEXTURE

    override fun getAuroraTexture(): SpriteAPI = texture

    override fun getAuroraBlocker(): RangeBlockerUtil? = null

    companion object {
        private val log = Global.getLogger(CrystalNegentropyMagneticVisual::class.java)

        private val LAYER = CombatEngineLayers.BELOW_SHIPS_LAYER
        private const val TEXTURE_CATEGORY = "terrain"
        private const val TEXTURE_ID = "aurora"
        private const val TEXTURE_PATH = "graphics/planets/aurorae.png"

        private const val MAGNETIC_ALPHA = 125
        private const val RENDER_ALPHA_MULT = 0.56f
        private const val MIN_OUTER_RADIUS = 120f
        private const val EDGE_BAND_WIDTH = 210f
        private const val MIN_INNER_RATIO = 0.78f
        private const val BAND_WIDTH_IN_TEXTURE = 256f
        private const val PULSE_SHORTEN_MULT = 0.18f
        private const val THICKNESS_BREATHE_AMPLITUDE = 0.20f
        private const val THICKNESS_BREATHE_SPEED = 1.4f

        fun spawn(engine: CombatEngineAPI, ship: ShipAPI, fieldRadius: Float): CrystalNegentropyMagneticVisual? {
            val sprite = try {
                Global.getSettings().loadTexture(TEXTURE_PATH)
                Global.getSettings().getSprite(TEXTURE_CATEGORY, TEXTURE_ID)
            } catch (t: Throwable) {
                log.warn("逆熵凝视磁场贴图加载失败（$TEXTURE_PATH，ship=${ship.id}），本次磁场视觉跳过", t)
                return null
            }
            val plugin = CrystalNegentropyMagneticVisual(engine, ship, sprite)
            plugin.applyEdgeBandRadii(fieldRadius)
            val entity = engine.addLayeredRenderingPlugin(plugin)
            if (entity == null) {
                log.error("逆熵凝视磁场 addLayeredRenderingPlugin 返回 null（ship=${ship.id}），本次磁场视觉缺失")
                plugin.disposed = true
                return null
            }
            entity.location.set(ship.location)
            return plugin
        }

        private fun withAlpha(color: Color): Color = Color(color.red, color.green, color.blue, MAGNETIC_ALPHA)
    }
}
