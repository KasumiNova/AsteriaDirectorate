package cn.kasuminova.astd.renderer.crystal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CrystalPlatingBarStyleTest {

    @Test
    fun stanceBlendInterpolatesMonotonicallyBetweenCondensedAndPrecipitate() {
        val condensed = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.8f,
            stanceBlend = 0f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )
        val mid = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.8f,
            stanceBlend = 0.5f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )
        val precipitate = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.8f,
            stanceBlend = 1f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )

        assertNotEquals(condensed.fill, precipitate.fill)
        assertNotEquals(condensed.border, precipitate.border)
        assertTrue(mid.fill.red in minOf(condensed.fill.red, precipitate.fill.red)..maxOf(condensed.fill.red, precipitate.fill.red))
        assertTrue(mid.fill.green in minOf(condensed.fill.green, precipitate.fill.green)..maxOf(condensed.fill.green, precipitate.fill.green))
        assertTrue(mid.fill.red != condensed.fill.red && mid.fill.red != precipitate.fill.red)
    }

    @Test
    fun platingBelowBleedThresholdSwitchesToCriticalStateIgnoringStance() {
        val criticalCondensed = CrystalPlatingBarStyle.resolveColors(
            platingRatio = CrystalPlatingBarStyle.BLEED_THRESHOLD - 0.01f,
            stanceBlend = 0f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )
        val criticalPrecipitate = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0f,
            stanceBlend = 1f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )
        val healthyCondensed = CrystalPlatingBarStyle.resolveColors(
            platingRatio = CrystalPlatingBarStyle.BLEED_THRESHOLD,
            stanceBlend = 0f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )

        assertEquals(criticalCondensed, criticalPrecipitate)
        assertNotEquals(criticalCondensed.fill, healthyCondensed.fill)
        assertTrue(criticalCondensed.fill.red > criticalCondensed.fill.blue)
    }

    @Test
    fun ventingBlendsTowardVentStateEvenBeforeVentLevelRampsUp() {
        val normal = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.8f,
            stanceBlend = 0f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )
        val ventStart = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.8f,
            stanceBlend = 0f,
            ventLevel = 0f,
            isVenting = true,
            isOverloaded = false,
        )
        val ventFull = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.8f,
            stanceBlend = 0f,
            ventLevel = 1f,
            isVenting = true,
            isOverloaded = false,
        )

        assertNotEquals(normal.fill, ventStart.fill)
        assertTrue(ventStart.fill.red > normal.fill.red)
        assertTrue(ventFull.fill.red >= ventStart.fill.red)
    }

    @Test
    fun overloadOverridesVentingAndCriticalStates() {
        val overloaded = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.05f,
            stanceBlend = 1f,
            ventLevel = 1f,
            isVenting = true,
            isOverloaded = true,
        )
        val venting = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.05f,
            stanceBlend = 1f,
            ventLevel = 1f,
            isVenting = true,
            isOverloaded = false,
        )
        val critical = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0.05f,
            stanceBlend = 1f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )

        assertNotEquals(overloaded.fill, venting.fill)
        assertNotEquals(overloaded.fill, critical.fill)
        assertTrue(overloaded.fill.red > overloaded.fill.blue)
    }

    @Test
    fun nonFiniteAndOutOfRangeInputsClampSafelyWithoutThrowing() {
        val nanResult = CrystalPlatingBarStyle.resolveColors(
            platingRatio = Float.NaN,
            stanceBlend = Float.NaN,
            ventLevel = Float.NaN,
            isVenting = false,
            isOverloaded = false,
        )
        val zeroCritical = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 0f,
            stanceBlend = 0f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )
        assertEquals(zeroCritical, nanResult)

        val infPrecipitate = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 2f,
            stanceBlend = Float.POSITIVE_INFINITY,
            ventLevel = Float.NEGATIVE_INFINITY,
            isVenting = false,
            isOverloaded = false,
        )
        val condensed = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 1f,
            stanceBlend = 0f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )
        assertEquals(condensed, infPrecipitate)

        val clampedPrecipitate = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 1.5f,
            stanceBlend = 5f,
            ventLevel = -1f,
            isVenting = false,
            isOverloaded = false,
        )
        val exactPrecipitate = CrystalPlatingBarStyle.resolveColors(
            platingRatio = 1f,
            stanceBlend = 1f,
            ventLevel = 0f,
            isVenting = false,
            isOverloaded = false,
        )
        assertEquals(exactPrecipitate, clampedPrecipitate)
    }
}
