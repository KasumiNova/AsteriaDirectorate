package cn.kasuminova.astd.renderer.crystal

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class CrystalPlumeQuadGeometry(
    val centerX: Float,
    val centerY: Float,
    val halfLength: Float,
    val halfWidth: Float,
    val aspect: Float,
    val worldAngleRad: Float,
)

/**
 * 寒曜舰船外溢能量尾焰的几何锚点映射、推力平滑目标与惯性甩尾纯算法工具。
 */
object CrystalEnginePlumeMath {

    const val ANCHOR_U = 0.16f

    private const val MIN_SLOT_LENGTH = 8f
    private const val MIN_SLOT_WIDTH = 4f
    private const val QUAD_LENGTH_MULT = 2.15f
    private const val QUAD_WIDTH_MULT = 3.8f
    private const val MIN_QUAD_WIDTH = 22f
    private const val MIN_SCALE = 0.4f
    private const val MAX_SCALE = 2.2f
    private const val MIN_ASPECT = 0.75f
    private const val MAX_ASPECT = 4.5f

    private const val IDLE_THRUST = 0.36f
    private const val BRAKE_THRUST = 0.42f
    private const val MANEUVER_MIN_THRUST = 0.24f
    private const val MANEUVER_THRUST_SPAN = 0.76f
    private const val SYSTEM_THRUST_BONUS = 0.22f
    private const val EXTEND_THRUST_BONUS = 0.35f
    private const val MAX_THRUST = 1.40f

    private const val TANGENTIAL_VELOCITY_DIVISOR = 90f
    private const val STRAFE_BEND_WEIGHT = 0.22f
    private const val MAX_BEND = 0.85f

    private const val SEED_MIN = 0.1f
    private const val SEED_SPAN = 31.8f

    private const val FLOW_SPEED_MIN = 0.95f
    private const val FLOW_SPEED_MAX = 2.55f
    private const val FLOW_SPEED_VENT = 0.72f
    private const val FLOW_SPEED_VENT_WEIGHT = 0.65f
    private const val FLOW_SPEED_THRUST_MAX = 1.2f

    fun computeFlowSpeed(thrust: Float, vent: Float): Float {
        val t = (thrust.coerceIn(0f, FLOW_SPEED_THRUST_MAX) / FLOW_SPEED_THRUST_MAX)
        val baseSpeed = FLOW_SPEED_MIN + (FLOW_SPEED_MAX - FLOW_SPEED_MIN) * t
        val ventBlend = vent.coerceIn(0f, 1f) * FLOW_SPEED_VENT_WEIGHT
        return baseSpeed + (FLOW_SPEED_VENT - baseSpeed) * ventBlend
    }

    fun advanceFlowPhase(currentPhase: Float, dt: Float, thrust: Float, vent: Float): Float {
        if (dt <= 0f || !dt.isFinite()) return currentPhase
        return currentPhase + dt * computeFlowSpeed(thrust, vent)
    }

    fun computePlumeQuadGeometry(
        anchorX: Float,
        anchorY: Float,
        worldAngleDeg: Float,
        slotLength: Float,
        slotWidth: Float,
        lengthScale: Float = 1f,
        widthScale: Float = 1f,
    ): CrystalPlumeQuadGeometry {
        require(anchorX.isFinite() && anchorY.isFinite()) { "Plume anchor must be finite: ($anchorX, $anchorY)" }
        require(worldAngleDeg.isFinite()) { "Plume worldAngleDeg must be finite: $worldAngleDeg" }
        require(slotLength.isFinite() && slotWidth.isFinite()) {
            "Plume slot dimensions must be finite: ($slotLength, $slotWidth)"
        }
        require(lengthScale.isFinite() && widthScale.isFinite()) {
            "Plume scales must be finite: ($lengthScale, $widthScale)"
        }

        val safeLen = max(slotLength, MIN_SLOT_LENGTH)
        val safeWid = max(slotWidth, MIN_SLOT_WIDTH)
        val quadLen = safeLen * QUAD_LENGTH_MULT * lengthScale.coerceIn(MIN_SCALE, MAX_SCALE)
        val quadWid = max(safeWid * QUAD_WIDTH_MULT, MIN_QUAD_WIDTH) * widthScale.coerceIn(MIN_SCALE, MAX_SCALE)
        val halfLen = quadLen * 0.5f
        val halfWid = quadWid * 0.5f
        val aspect = (halfLen / max(halfWid, 1f)).coerceIn(MIN_ASPECT, MAX_ASPECT)

        val rad = Math.toRadians(worldAngleDeg.toDouble()).toFloat()
        val dirX = cos(rad)
        val dirY = sin(rad)
        val offset = halfLen * (1f - 2f * ANCHOR_U)

        return CrystalPlumeQuadGeometry(
            centerX = anchorX + dirX * offset,
            centerY = anchorY + dirY * offset,
            halfLength = halfLen,
            halfWidth = halfWid,
            aspect = aspect,
            worldAngleRad = rad,
        )
    }

    fun computeEngineThrustTarget(
        usable: Boolean,
        accelerating: Boolean,
        braking: Boolean,
        strafingLeft: Boolean,
        strafingRight: Boolean,
        turningLeft: Boolean,
        turningRight: Boolean,
        thrustAxisX: Float,
        thrustAxisY: Float,
        turnMoment: Float,
        maxMoment: Float,
        isLateral: Boolean,
        systemLevel: Float,
        extendLengthRatio: Float,
    ): Float {
        if (!usable) return 0f

        val intentX = if (accelerating) 1f else 0f
        val intentY = (if (strafingLeft) 1f else 0f) - (if (strafingRight) 1f else 0f)
        val turnIntent = (if (turningLeft) 1f else 0f) - (if (turningRight) 1f else 0f)
        val hasLinearIntent = intentX != 0f || intentY != 0f
        val hasTurnIntent = turnIntent != 0f

        val base = when {
            !hasLinearIntent && !hasTurnIntent -> if (braking) BRAKE_THRUST else IDLE_THRUST
            else -> {
                val linearAlign = if (hasLinearIntent) {
                    val invLen = 1f / sqrt(intentX * intentX + intentY * intentY)
                    val dot = (intentX * invLen) * thrustAxisX + (intentY * invLen) * thrustAxisY
                    if (isLateral && !strafingLeft && !strafingRight) {
                        dot.coerceIn(0f, 1f) * 0.65f
                    } else {
                        dot.coerceIn(0f, 1f)
                    }
                } else {
                    0f
                }
                val turnAlign = if (hasTurnIntent && maxMoment > 1e-3f) {
                    val normalizedMoment = (turnMoment / maxMoment).coerceIn(-1f, 1f)
                    (turnIntent * normalizedMoment).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val align = max(linearAlign, turnAlign)
                MANEUVER_MIN_THRUST + MANEUVER_THRUST_SPAN * align
            }
        }

        val sysBonus = systemLevel.coerceIn(0f, 1f) * SYSTEM_THRUST_BONUS
        val extBonus = (extendLengthRatio - 1f).coerceAtLeast(0f) * EXTEND_THRUST_BONUS
        return (base + sysBonus + extBonus).coerceIn(0f, MAX_THRUST)
    }

    fun computeEngineBendTarget(
        angularVelocityDegPerSec: Float,
        strafingLeft: Boolean,
        strafingRight: Boolean,
        thrustAxisX: Float,
        thrustAxisY: Float,
        localRelX: Float,
        localRelY: Float,
    ): Float {
        val omegaRad = Math.toRadians(angularVelocityDegPerSec.toDouble()).toFloat()
        // 喷口在船体本地系的切向速度为 (-omega * y, omega * x)，尾流惯性相对速度取反
        val relFlowX = omegaRad * localRelY
        val relFlowY = -omegaRad * localRelX

        // 喷射方向 jet = (-thrustAxisX, -thrustAxisY)，片元 +wy 法线为 (-jetY, jetX) = (thrustAxisY, -thrustAxisX)
        val normX = thrustAxisY
        val normY = -thrustAxisX

        val angularBend = (relFlowX * normX + relFlowY * normY) / TANGENTIAL_VELOCITY_DIVISOR

        // 船向左横移(+Y)时尾流惯性偏右(-Y)，投影到法线 norm
        val strafeFlowY = (if (strafingRight) 1f else 0f) - (if (strafingLeft) 1f else 0f)
        val strafeBend = strafeFlowY * normY * STRAFE_BEND_WEIGHT

        return (angularBend + strafeBend).coerceIn(-MAX_BEND, MAX_BEND)
    }

    fun computeEngineSeed(hullId: String, slotIndex: Int): Float {
        var h = hullId.hashCode() * 31 + slotIndex * 0x45d9f3b
        h = (h xor (h ushr 16)) * 0x45d9f3b
        h = h xor (h ushr 16)
        val frac = (abs(h.toLong()) % 10000L).toFloat() / 10000f
        return SEED_MIN + frac * SEED_SPAN
    }

    fun moveToward(current: Float, target: Float, maxDelta: Float): Float {
        if (maxDelta <= 0f) return current
        val diff = target - current
        return when {
            abs(diff) <= maxDelta -> target
            diff > 0f -> current + maxDelta
            else -> current - maxDelta
        }
    }
}
