package cn.kasuminova.astd.renderer.effect.arc

import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

data class EmpArcGeometry(
    val centerX: Float,
    val centerY: Float,
    val facingDeg: Float,
    val halfWidthWorld: Float,
    val halfHeightWorld: Float,
    val aspect: Float,
    val renderRadius: Float,
)

/**
 * 流动电弧的几何映射、实体局部偏移坐标变换与色彩推导纯算法工具。
 */
object EmpArcMath {

    /** 片元中起止点位于 v_uv.x = 0.045..0.955，对应半宽倍率 2 * 0.91 = 1.82。 */
    const val UV_SPAN_WORLD_DIVISOR = 1.82f
    const val MIN_HALF_WIDTH = 4f
    const val THICKNESS_TO_HALF_HEIGHT = 4.8f
    const val MIN_HALF_HEIGHT = 28f
    const val MAX_HALF_HEIGHT = 160f

    private const val MIN_DURATION_SECONDS = 0.05f
    private const val ARRIVE_BASE_RATIO = 0.28f
    private const val ARRIVE_CHASE_SPAN = 0.26f
    private const val DIST_EPS = 1e-4f

    fun computeGeometry(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        thickness: Float,
    ): EmpArcGeometry {
        require(fromX.isFinite() && fromY.isFinite()) { "EmpArc from point must be finite: ($fromX, $fromY)" }
        require(toX.isFinite() && toY.isFinite()) { "EmpArc to point must be finite: ($toX, $toY)" }
        require(thickness.isFinite() && thickness > 0f) { "EmpArc thickness must be positive and finite: $thickness" }

        val dx = toX - fromX
        val dy = toY - fromY
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val facingDeg = if (dist > DIST_EPS) {
            Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        } else {
            0f
        }
        val halfWidth = (dist / UV_SPAN_WORLD_DIVISOR).coerceAtLeast(MIN_HALF_WIDTH)
        val halfHeight = (thickness * THICKNESS_TO_HALF_HEIGHT).coerceIn(MIN_HALF_HEIGHT, MAX_HALF_HEIGHT)
        val aspect = (halfWidth / halfHeight).coerceAtLeast(1f)
        val renderRadius = hypot(halfWidth, halfHeight)

        return EmpArcGeometry(
            centerX = (fromX + toX) * 0.5f,
            centerY = (fromY + toY) * 0.5f,
            facingDeg = facingDeg,
            halfWidthWorld = halfWidth,
            halfHeightWorld = halfHeight,
            aspect = aspect,
            renderRadius = renderRadius,
        )
    }

    fun arrivalDelaySeconds(durationSeconds: Float, tailChase: Float): Float {
        require(durationSeconds.isFinite()) { "EmpArc durationSeconds must be finite: $durationSeconds" }
        require(tailChase.isFinite()) { "EmpArc tailChase must be finite: $tailChase" }
        val safeDuration = durationSeconds.coerceAtLeast(MIN_DURATION_SECONDS)
        val safeChase = tailChase.coerceIn(0f, 1f)
        return safeDuration * (ARRIVE_BASE_RATIO + ARRIVE_CHASE_SPAN * safeChase)
    }

    fun toEntityLocalOffset(
        worldPoint: Vector2f,
        entityLoc: Vector2f,
        entityFacingDeg: Float,
        out: Vector2f = Vector2f(),
    ): Vector2f {
        val dx = worldPoint.x - entityLoc.x
        val dy = worldPoint.y - entityLoc.y
        val rad = Math.toRadians(entityFacingDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        out.set(dx * c + dy * s, -dx * s + dy * c)
        return out
    }

    fun fromEntityLocalOffset(
        localOffset: Vector2f,
        entityLoc: Vector2f,
        entityFacingDeg: Float,
        out: Vector2f = Vector2f(),
    ): Vector2f {
        val rad = Math.toRadians(entityFacingDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        out.set(
            entityLoc.x + localOffset.x * c - localOffset.y * s,
            entityLoc.y + localOffset.x * s + localOffset.y * c,
        )
        return out
    }

    fun deriveDeepColor(fringeColor: Color): Color {
        val rf = fringeColor.red / 255f
        val gf = fringeColor.green / 255f
        val bf = fringeColor.blue / 255f
        val maxCh = max(rf, max(gf, bf)).coerceAtLeast(1e-4f)
        // 压低低通道并加深明度，保持电离冷雾的高饱和色相
        val r = ((rf / maxCh) * rf * 0.62f).coerceIn(0f, 1f)
        val g = ((gf / maxCh) * gf * 0.62f).coerceIn(0f, 1f)
        val b = ((bf / maxCh) * bf * 0.62f).coerceIn(0f, 1f)
        return Color(
            (r * 255f + 0.5f).toInt().coerceIn(0, 255),
            (g * 255f + 0.5f).toInt().coerceIn(0, 255),
            (b * 255f + 0.5f).toInt().coerceIn(0, 255),
        )
    }
}
