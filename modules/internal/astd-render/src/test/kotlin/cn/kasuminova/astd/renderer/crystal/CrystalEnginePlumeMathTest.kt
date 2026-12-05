package cn.kasuminova.astd.renderer.crystal

import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CrystalEnginePlumeMathTest {

    @Test
    fun `computePlumeQuadGeometry maps uv 0_16 and 0_5 accurately back to nozzle anchor`() {
        val angles = floatArrayOf(0f, 45f, 135f, 180f, -155f, 270f)
        val anchorX = 240f
        val anchorY = -125f

        for (angle in angles) {
            val geom = CrystalEnginePlumeMath.computePlumeQuadGeometry(
                anchorX = anchorX,
                anchorY = anchorY,
                worldAngleDeg = angle,
                slotLength = 44f,
                slotWidth = 10f,
                lengthScale = 1.2f,
                widthScale = 1.1f,
            )
            val dirX = cos(geom.worldAngleRad)
            val dirY = sin(geom.worldAngleRad)
            val perpX = -dirY
            val perpY = dirX

            // uv = (0.16, 0.5) -> local axial offset = (0.16 - 0.5) * 2 * halfLength = -0.68 * halfLength
            val uOffset = (CrystalEnginePlumeMath.ANCHOR_U - 0.5f) * 2f * geom.halfLength
            val vOffset = (0.5f - 0.5f) * 2f * geom.halfWidth
            val reconstructedX = geom.centerX + dirX * uOffset + perpX * vOffset
            val reconstructedY = geom.centerY + dirY * uOffset + perpY * vOffset

            assertEquals(anchorX, reconstructedX, 1e-3f, "anchorX mismatch at angle=$angle")
            assertEquals(anchorY, reconstructedY, 1e-3f, "anchorY mismatch at angle=$angle")
            assertTrue(geom.aspect in 0.75f..4.5f)
        }
    }

    @Test
    fun `computePlumeQuadGeometry enforces minimum dimensions and aspect bounds`() {
        val tiny = CrystalEnginePlumeMath.computePlumeQuadGeometry(
            anchorX = 0f,
            anchorY = 0f,
            worldAngleDeg = 180f,
            slotLength = 1f,
            slotWidth = 1f,
            lengthScale = 0.1f,
            widthScale = 0.1f,
        )
        assertEquals(8f * 2.15f * 0.4f * 0.5f, tiny.halfLength, 1e-4f)
        assertEquals(22f * 0.4f * 0.5f, tiny.halfWidth, 1e-4f)
        assertEquals((8f * 2.15f * 0.4f) / (22f * 0.4f), tiny.aspect, 1e-4f)

        val stubby = CrystalEnginePlumeMath.computePlumeQuadGeometry(
            anchorX = 0f,
            anchorY = 0f,
            worldAngleDeg = 180f,
            slotLength = 8f,
            slotWidth = 24f,
            lengthScale = 0.4f,
            widthScale = 2.2f,
        )
        assertEquals(0.75f, stubby.aspect, 1e-4f)

        val elongated = CrystalEnginePlumeMath.computePlumeQuadGeometry(
            anchorX = 0f,
            anchorY = 0f,
            worldAngleDeg = 180f,
            slotLength = 120f,
            slotWidth = 4f,
            lengthScale = 2.2f,
            widthScale = 0.4f,
        )
        assertEquals(4.5f, elongated.aspect, 1e-4f)
    }

    @Test
    fun `computeEngineThrustTarget handles disabled idle braking thrust turn and boosts monotonically`() {
        val disabled = CrystalEnginePlumeMath.computeEngineThrustTarget(
            usable = false,
            accelerating = true,
            braking = false,
            strafingLeft = false,
            strafingRight = false,
            turningLeft = false,
            turningRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            turnMoment = 0f,
            maxMoment = 20f,
            isLateral = false,
            systemLevel = 1f,
            extendLengthRatio = 2f,
        )
        assertEquals(0f, disabled, 1e-5f)

        val idle = CrystalEnginePlumeMath.computeEngineThrustTarget(
            usable = true,
            accelerating = false,
            braking = false,
            strafingLeft = false,
            strafingRight = false,
            turningLeft = false,
            turningRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            turnMoment = 0f,
            maxMoment = 20f,
            isLateral = false,
            systemLevel = 0f,
            extendLengthRatio = 1f,
        )
        assertEquals(0.36f, idle, 1e-5f)

        val braking = CrystalEnginePlumeMath.computeEngineThrustTarget(
            usable = true,
            accelerating = false,
            braking = true,
            strafingLeft = false,
            strafingRight = false,
            turningLeft = false,
            turningRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            turnMoment = 0f,
            maxMoment = 20f,
            isLateral = false,
            systemLevel = 0f,
            extendLengthRatio = 1f,
        )
        assertEquals(0.42f, braking, 1e-5f)

        val fullAccel = CrystalEnginePlumeMath.computeEngineThrustTarget(
            usable = true,
            accelerating = true,
            braking = false,
            strafingLeft = false,
            strafingRight = false,
            turningLeft = false,
            turningRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            turnMoment = 0f,
            maxMoment = 20f,
            isLateral = false,
            systemLevel = 0f,
            extendLengthRatio = 1f,
        )
        assertEquals(1.0f, fullAccel, 1e-5f)

        val turnRightPortNozzle = CrystalEnginePlumeMath.computeEngineThrustTarget(
            usable = true,
            accelerating = false,
            braking = false,
            strafingLeft = false,
            strafingRight = false,
            turningLeft = false,
            turningRight = true,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            turnMoment = -20f,
            maxMoment = 20f,
            isLateral = false,
            systemLevel = 0f,
            extendLengthRatio = 1f,
        )
        val turnRightStarboardNozzle = CrystalEnginePlumeMath.computeEngineThrustTarget(
            usable = true,
            accelerating = false,
            braking = false,
            strafingLeft = false,
            strafingRight = false,
            turningLeft = false,
            turningRight = true,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            turnMoment = 20f,
            maxMoment = 20f,
            isLateral = false,
            systemLevel = 0f,
            extendLengthRatio = 1f,
        )
        assertTrue(turnRightPortNozzle > turnRightStarboardNozzle)
        assertEquals(1.0f, turnRightPortNozzle, 1e-5f)
        assertEquals(0.24f, turnRightStarboardNozzle, 1e-5f)

        val boosted = CrystalEnginePlumeMath.computeEngineThrustTarget(
            usable = true,
            accelerating = true,
            braking = false,
            strafingLeft = false,
            strafingRight = false,
            turningLeft = false,
            turningRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            turnMoment = 0f,
            maxMoment = 20f,
            isLateral = false,
            systemLevel = 1f,
            extendLengthRatio = 2.5f,
        )
        assertEquals(1.40f, boosted, 1e-5f)
    }

    @Test
    fun `computeEngineBendTarget is zero at rest antisymmetric under rotation and clamped`() {
        val rest = CrystalEnginePlumeMath.computeEngineBendTarget(
            angularVelocityDegPerSec = 0f,
            strafingLeft = false,
            strafingRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            localRelX = -32f,
            localRelY = 0f,
        )
        assertEquals(0f, rest, 1e-5f)

        val leftTurn = CrystalEnginePlumeMath.computeEngineBendTarget(
            angularVelocityDegPerSec = 60f,
            strafingLeft = false,
            strafingRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            localRelX = -32f,
            localRelY = 0f,
        )
        val rightTurn = CrystalEnginePlumeMath.computeEngineBendTarget(
            angularVelocityDegPerSec = -60f,
            strafingLeft = false,
            strafingRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            localRelX = -32f,
            localRelY = 0f,
        )
        assertTrue(leftTurn < 0f)
        assertEquals(-leftTurn, rightTurn, 1e-5f)

        val extreme = CrystalEnginePlumeMath.computeEngineBendTarget(
            angularVelocityDegPerSec = 900f,
            strafingLeft = true,
            strafingRight = false,
            thrustAxisX = 1f,
            thrustAxisY = 0f,
            localRelX = -120f,
            localRelY = 0f,
        )
        assertEquals(-0.85f, extreme, 1e-5f)
    }

    @Test
    fun `computeEngineSeed is deterministic and spreads across slots`() {
        val s0a = CrystalEnginePlumeMath.computeEngineSeed("astd_hy_101", 0)
        val s0b = CrystalEnginePlumeMath.computeEngineSeed("astd_hy_101", 0)
        val s1 = CrystalEnginePlumeMath.computeEngineSeed("astd_hy_101", 1)
        val s2 = CrystalEnginePlumeMath.computeEngineSeed("astd_hy_101", 2)

        assertEquals(s0a, s0b, 1e-6f)
        assertTrue(s0a in 0.1f..31.9f)
        assertTrue(s1 in 0.1f..31.9f)
        assertTrue(s2 in 0.1f..31.9f)
        assertNotEquals(s0a, s1)
        assertNotEquals(s1, s2)
    }

    @Test
    fun `moveToward clamps step size and snaps at target`() {
        assertEquals(0.5f, CrystalEnginePlumeMath.moveToward(0.2f, 1.0f, 0.3f), 1e-5f)
        assertEquals(1.0f, CrystalEnginePlumeMath.moveToward(0.9f, 1.0f, 0.3f), 1e-5f)
        assertEquals(0.4f, CrystalEnginePlumeMath.moveToward(0.7f, 0.1f, 0.3f), 1e-5f)
    }

    @Test
    fun `advanceFlowPhase integrates speed monotonically across thrust and vent transitions`() {
        var phase = 12.5f
        val dt = 1f / 60f
        val profile = floatArrayOf(0.36f, 0.65f, 1.0f, 1.35f, 0.80f, 0.36f, 0.24f)
        for (thrust in profile) {
            val next = CrystalEnginePlumeMath.advanceFlowPhase(phase, dt, thrust, vent = 0f)
            val delta = next - phase
            assertTrue(delta > 0f, "phase must advance monotonically when thrust changes to $thrust")
            assertTrue(delta <= dt * 2.56f, "phase step must stay bounded by max flow speed")
            phase = next
        }

        val speedFull = CrystalEnginePlumeMath.computeFlowSpeed(thrust = 1.2f, vent = 0f)
        val speedIdle = CrystalEnginePlumeMath.computeFlowSpeed(thrust = 0.36f, vent = 0f)
        val speedVent = CrystalEnginePlumeMath.computeFlowSpeed(thrust = 1.2f, vent = 1f)
        assertTrue(speedFull > speedIdle)
        assertTrue(speedFull > speedVent)
        assertEquals(phase, CrystalEnginePlumeMath.advanceFlowPhase(phase, 0f, 1f, 0f), 1e-6f)
    }
}
