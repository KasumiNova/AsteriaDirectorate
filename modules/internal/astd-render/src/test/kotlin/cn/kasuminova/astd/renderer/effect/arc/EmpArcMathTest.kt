package cn.kasuminova.astd.renderer.effect.arc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class EmpArcMathTest {

    @Test
    fun `entity local offset round trip preserves world position under rotation and translation`() {
        val entityLoc = Vector2f(320f, -180f)
        val angles = floatArrayOf(0f, 37.5f, 90f, 145f, -63.25f, 270f)
        val worldPoint = Vector2f(415.5f, -92.25f)

        for (angle in angles) {
            val local = EmpArcMath.toEntityLocalOffset(worldPoint, entityLoc, angle)
            val restored = EmpArcMath.fromEntityLocalOffset(local, entityLoc, angle)
            assertEquals(worldPoint.x, restored.x, 1e-3f, "x mismatch at angle=$angle")
            assertEquals(worldPoint.y, restored.y, 1e-3f, "y mismatch at angle=$angle")
        }
    }

    @Test
    fun `entity local offset rotates with entity heading`() {
        val entityLoc = Vector2f(100f, 50f)
        val worldAt0 = Vector2f(140f, 70f)
        val local = EmpArcMath.toEntityLocalOffset(worldAt0, entityLoc, 0f)
        assertEquals(40f, local.x, 1e-4f)
        assertEquals(20f, local.y, 1e-4f)

        val movedLoc = Vector2f(200f, 150f)
        val rotatedWorld = EmpArcMath.fromEntityLocalOffset(local, movedLoc, 90f)
        assertEquals(180f, rotatedWorld.x, 1e-3f)
        assertEquals(190f, rotatedWorld.y, 1e-3f)
    }

    @Test
    fun `computeGeometry maps uv 0_045 and 0_955 accurately onto endpoints`() {
        val fromX = 120f
        val fromY = -40f
        val toX = 520f
        val toY = 260f
        val thickness = 18f

        val geom = EmpArcMath.computeGeometry(fromX, fromY, toX, toY, thickness)
        val dist = hypot((toX - fromX).toDouble(), (toY - fromY).toDouble()).toFloat()
        val rad = Math.toRadians(geom.facingDeg.toDouble())
        val fwdX = cos(rad).toFloat()
        val fwdY = sin(rad).toFloat()

        // v_uv.x = 0.045 -> offset = (0.045 - 0.5) * 2 * halfWidth = -0.91 * halfWidth
        val uvStartOffset = (0.045f - 0.5f) * 2f * geom.halfWidthWorld
        val uvEndOffset = (0.955f - 0.5f) * 2f * geom.halfWidthWorld
        assertEquals(fromX, geom.centerX + fwdX * uvStartOffset, 1e-2f)
        assertEquals(fromY, geom.centerY + fwdY * uvStartOffset, 1e-2f)
        assertEquals(toX, geom.centerX + fwdX * uvEndOffset, 1e-2f)
        assertEquals(toY, geom.centerY + fwdY * uvEndOffset, 1e-2f)

        assertEquals(dist / EmpArcMath.UV_SPAN_WORLD_DIVISOR, geom.halfWidthWorld, 1e-3f)
        assertEquals(thickness * EmpArcMath.THICKNESS_TO_HALF_HEIGHT, geom.halfHeightWorld, 1e-3f)
        assertEquals(hypot(geom.halfWidthWorld, geom.halfHeightWorld), geom.renderRadius, 1e-3f)
        assertTrue(geom.aspect >= 1f)
    }

    @Test
    fun `computeGeometry clamps halfHeight and handles degenerate zero length`() {
        val thin = EmpArcMath.computeGeometry(0f, 0f, 0f, 0f, 2f)
        assertEquals(EmpArcMath.MIN_HALF_WIDTH, thin.halfWidthWorld, 1e-4f)
        assertEquals(EmpArcMath.MIN_HALF_HEIGHT, thin.halfHeightWorld, 1e-4f)
        assertEquals(1f, thin.aspect, 1e-4f)

        val thick = EmpArcMath.computeGeometry(0f, 0f, 600f, 0f, 50f)
        assertEquals(EmpArcMath.MAX_HALF_HEIGHT, thick.halfHeightWorld, 1e-4f)
    }

    @Test
    fun `arrivalDelaySeconds matches shader leader progression formula`() {
        assertEquals(0.42f * 0.28f, EmpArcMath.arrivalDelaySeconds(0.42f, EmpArcMode.FULL_SPAN.defaultTailChase), 1e-5f)
        assertEquals(0.42f * 0.54f, EmpArcMath.arrivalDelaySeconds(0.42f, EmpArcMode.FLOWING_CHASE.defaultTailChase), 1e-5f)
        assertEquals(0.50f * 0.41f, EmpArcMath.arrivalDelaySeconds(0.50f, 0.5f), 1e-5f)
        assertEquals(0.05f * 0.54f, EmpArcMath.arrivalDelaySeconds(0.01f, 2.0f), 1e-5f)
    }

    @Test
    fun `deriveDeepColor darkens while preserving dominant hue channel`() {
        val purple = Color(164, 108, 255)
        val deepPurple = EmpArcMath.deriveDeepColor(purple)
        assertTrue(deepPurple.blue > deepPurple.red && deepPurple.red > deepPurple.green)
        assertTrue(deepPurple.blue < purple.blue)

        val cyan = Color(118, 196, 255)
        val deepCyan = EmpArcMath.deriveDeepColor(cyan)
        assertTrue(deepCyan.blue > deepCyan.green && deepCyan.green > deepCyan.red)
        assertTrue(deepCyan.blue < cyan.blue)
    }
}
