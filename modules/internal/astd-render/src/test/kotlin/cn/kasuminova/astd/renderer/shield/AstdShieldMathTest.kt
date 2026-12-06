package cn.kasuminova.astd.renderer.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class AstdShieldMathTest {

    @Test
    fun `variant resolver maps ARC and LENS hull styles exclusively`() {
        assertEquals(ShieldStyleVariant.ARC, AstdShieldMath.resolveVariant("ASTD_ARC"))
        assertEquals(ShieldStyleVariant.LENS, AstdShieldMath.resolveVariant("ASTD_LENS"))
        assertNull(AstdShieldMath.resolveVariant("UNKNOWN_STYLE"))
        assertNull(AstdShieldMath.resolveVariant(null))
    }

    @Test
    fun `impact local theta maps forward right left and rear accurately`() {
        val facingDeg = 90f
        val forward = AstdShieldMath.computeImpactLocalThetaRad(0f, 0f, facingDeg, 0f, 100f)
        val right = AstdShieldMath.computeImpactLocalThetaRad(0f, 0f, facingDeg, 100f, 0f)
        val left = AstdShieldMath.computeImpactLocalThetaRad(0f, 0f, facingDeg, -100f, 0f)
        val rear = AstdShieldMath.computeImpactLocalThetaRad(0f, 0f, facingDeg, 0f, -100f)

        assertEquals(0f, forward, 1e-4f)
        assertEquals((PI / 2.0).toFloat(), right, 1e-4f)
        assertEquals((-PI / 2.0).toFloat(), left, 1e-4f)
        assertEquals(PI.toFloat(), kotlin.math.abs(rear), 1e-4f)
    }

    @Test
    fun `slow capital unfold keeps opening rate active then settles cleanly`() {
        val state = ShieldShipState(ShieldStyleVariant.LENS)
        val dt = 0.05f
        val maxArc = 240f
        val arcPerSec = 24f // 10s full unfold

        var arc = 0f
        repeat(60) {
            arc = (arc + arcPerSec * dt).coerceAtMost(maxArc)
            AstdShieldMath.stepShieldState(
                state = state,
                dt = dt,
                isOn = true,
                isOverloaded = false,
                activeArcDeg = arc,
                maxArcDeg = maxArc,
                facingDeg = 90f,
                radius = 215.5f,
                fluxLevel = 0.2f,
            )
        }
        assertTrue(state.openingRate > 0.4f)
        assertTrue(state.openElapsedSec > 1.0f)

        repeat(40) {
            AstdShieldMath.stepShieldState(
                state = state,
                dt = dt,
                isOn = true,
                isOverloaded = false,
                activeArcDeg = maxArc,
                maxArcDeg = maxArc,
                facingDeg = 90f,
                radius = 215.5f,
                fluxLevel = 0.2f,
            )
        }
        assertTrue(state.openingRate < 0.05f)
    }

    @Test
    fun `full 360 shield closure triggers lock flash once`() {
        val state = ShieldShipState(ShieldStyleVariant.ARC)
        AstdShieldMath.stepShieldState(state, 0.05f, true, false, 350f, 360f, 0f, 160f, 0f)
        assertEquals(0f, state.lockFlash, 1e-4f)

        AstdShieldMath.stepShieldState(state, 0.05f, true, false, 360f, 360f, 0f, 160f, 0f)
        assertEquals(1f, state.lockFlash, 1e-4f)

        AstdShieldMath.stepShieldState(state, 0.05f, true, false, 360f, 360f, 0f, 160f, 0f)
        assertTrue(state.lockFlash < 0.7f && state.lockFlash > 0f)
    }

    @Test
    fun `overload drop locks geometry and plays collapse while manual drop does not`() {
        val overloadState = ShieldShipState(ShieldStyleVariant.LENS)
        AstdShieldMath.stepShieldState(overloadState, 0.05f, true, false, 240f, 240f, 45f, 215.5f, 0.95f)
        AstdShieldMath.stepShieldState(overloadState, 0.05f, false, true, 0f, 240f, 45f, 215.5f, 1.0f)

        assertEquals(0f, overloadState.overloadNormalized(), 1e-4f)
        assertEquals(240f, overloadState.lastActiveArcDeg, 1e-4f)
        assertTrue(overloadState.isRenderable())

        repeat(20) {
            AstdShieldMath.stepShieldState(overloadState, 0.05f, false, true, 0f, 240f, 45f, 215.5f, 1.0f)
        }
        assertFalse(overloadState.isRenderable())

        val manualState = ShieldShipState(ShieldStyleVariant.LENS)
        repeat(3) {
            AstdShieldMath.stepShieldState(manualState, 0.05f, true, false, 240f, 240f, 45f, 215.5f, 0.3f)
        }
        assertEquals(1f, manualState.renderAlpha(), 1e-4f)

        // Manual lower fades smoothly over ~0.26s even when activeArc snaps to 0 immediately
        AstdShieldMath.stepShieldState(manualState, 0.05f, false, false, 0f, 240f, 45f, 215.5f, 0.3f)
        assertTrue(manualState.overloadNormalized() < 0f)
        assertTrue(manualState.isRenderable())
        val midAlpha = manualState.renderAlpha()
        assertTrue(midAlpha in 0.5f..0.98f)
        assertEquals(240f, manualState.lastActiveArcDeg, 1e-4f)

        repeat(6) {
            AstdShieldMath.stepShieldState(manualState, 0.05f, false, false, 0f, 240f, 45f, 215.5f, 0.3f)
        }
        assertFalse(manualState.isRenderable())
        assertEquals(0f, manualState.renderAlpha(), 1e-4f)
    }

    @Test
    fun `impact ring buffer throttles rapid light ticks without freezing age and upgrades on heavy hit`() {
        val state = ShieldShipState(ShieldStyleVariant.ARC)
        AstdShieldMath.recordImpact(state, 0.20f, 0.28f)
        state.impacts[0].advance(0.05f)
        AstdShieldMath.recordImpact(state, 0.25f, 0.28f)

        assertEquals(1, state.impacts.count { it.active })
        assertEquals(0.28f, state.impacts[0].strength, 1e-4f)
        assertEquals(0.05f, state.impacts[0].elapsedSec, 1e-4f)

        AstdShieldMath.recordImpact(state, 0.24f, 0.92f)
        assertEquals(1, state.impacts.count { it.active })
        assertEquals(0.92f, state.impacts[0].strength, 1e-4f)
        assertEquals(0f, state.impacts[0].elapsedSec, 1e-4f)

        AstdShieldMath.recordImpact(state, -0.8f, 0.95f)
        AstdShieldMath.recordImpact(state, 0.9f, 0.25f)
        AstdShieldMath.recordImpact(state, -0.2f, 0.20f)
        AstdShieldMath.recordImpact(state, 1.4f, 0.85f)

        assertTrue(state.impacts.any { it.active && it.strength >= 0.94f })
        assertTrue(state.impacts.any { it.active && it.strength >= 0.84f })
    }

    @Test
    fun `impact strength separates light medium and heavy hits across frigate and capital flux pools`() {
        val capitalMaxFlux = 25000f
        val pdBeam = AstdShieldMath.normalizeImpactStrength(AstdShieldMath.effectiveImpactDamage(80f, true), capitalMaxFlux)
        val medBeam = AstdShieldMath.normalizeImpactStrength(AstdShieldMath.effectiveImpactDamage(500f, true), capitalMaxFlux)
        val heavyBeam = AstdShieldMath.normalizeImpactStrength(AstdShieldMath.effectiveImpactDamage(1200f, true), capitalMaxFlux)

        assertTrue(pdBeam < 0.32f)
        assertTrue(medBeam in 0.42f..0.72f)
        assertTrue(heavyBeam >= 0.75f)

        val heavyCannonOnCapital = AstdShieldMath.normalizeImpactStrength(800f, capitalMaxFlux)
        val lightGunOnFrigate = AstdShieldMath.normalizeImpactStrength(45f, 2000f)
        assertTrue(heavyCannonOnCapital >= 0.90f)
        assertTrue(lightGunOnFrigate < 0.38f)
    }

    @Test
    fun `flow phase advances monotonically even when flux drops`() {
        val state = ShieldShipState(ShieldStyleVariant.LENS)
        AstdShieldMath.stepShieldState(state, 0.05f, true, false, 200f, 240f, 0f, 200f, 0.9f)
        val p1 = state.flowPhase
        AstdShieldMath.stepShieldState(state, 0.05f, true, false, 200f, 240f, 0f, 200f, 0.0f)
        val p2 = state.flowPhase

        assertTrue(p1 > 0f)
        assertTrue(p2 > p1)
    }
}
