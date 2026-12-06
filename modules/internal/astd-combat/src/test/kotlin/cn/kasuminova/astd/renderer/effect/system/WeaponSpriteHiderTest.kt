package cn.kasuminova.astd.renderer.effect.system

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WeaponSpriteHiderTest {

    private open class FakeRawSprite(val tag: String)

    private class MethodSpriteWrapper(private val inner: FakeRawSprite) {
        @Suppress("unused")
        fun getSprite(): FakeRawSprite = inner
    }

    private class ObfuscatedNamedTypeWrapper(private val o00000: FakeRawSprite)

    private class OpaquePayload(val tag: String)

    private class FullyObfuscatedWrapper(
        @Suppress("unused") private val label: String,
        private val o00000: OpaquePayload,
    )

    private open class BaseStandardWeapon(
        var barrelSprite: FakeRawSprite,
        var underSprite: FakeRawSprite,
    )

    private class StandardBeamWeapon(
        barrel: FakeRawSprite,
        under: FakeRawSprite,
    ) : BaseStandardWeapon(barrel, under)

    private class RenamedWeapon(
        var turretLayer: FakeRawSprite,
        var underLayer: FakeRawSprite,
        var glowSprite: FakeRawSprite,
    )

    private class ObfuscatedDistinctWeapon(
        var o00000: FakeRawSprite,
        var superField: FakeRawSprite,
    )

    private class BinaryEliminationWeapon(
        var underSprite: FakeRawSprite,
        var o00000: FakeRawSprite,
    )

    private class AmbiguousSharedWeapon(
        var o00000: FakeRawSprite,
        var o00001: FakeRawSprite,
    )

    @BeforeTest
    fun setUp() {
        WeaponSpriteHider.clearCachesForTest()
    }

    @Test
    fun `底层精灵解包依次覆盖 getSprite 方法与启发式字段回退`() {
        val raw = FakeRawSprite("bloom")
        assertSame(raw, WeaponSpriteHider.unwrapUnderlyingSprite(MethodSpriteWrapper(raw)))
        assertSame(raw, WeaponSpriteHider.unwrapUnderlyingSprite(ObfuscatedNamedTypeWrapper(raw)))

        val opaque = OpaquePayload("opaque")
        assertSame(opaque, WeaponSpriteHider.unwrapUnderlyingSprite(FullyObfuscatedWrapper("meta", opaque)))
    }

    @Test
    fun `标准继承链只替换 barrelSprite 且保留 underSprite 与原共享精灵不变`() {
        val shared = FakeRawSprite("shared_bloom")
        val empty = FakeRawSprite("empty")
        val w1 = StandardBeamWeapon(shared, shared)
        val w2 = StandardBeamWeapon(shared, shared)

        assertTrue(WeaponSpriteHider.hideBarrelOnTarget(w1, empty, shared, shared))
        assertSame(empty, w1.barrelSprite)
        assertSame(shared, w1.underSprite)
        assertSame(shared, w2.barrelSprite)
        assertEquals("shared_bloom", shared.tag)

        assertTrue(WeaponSpriteHider.hideAllOnTarget(w1, empty, shared, shared))
        assertSame(empty, w1.barrelSprite)
        assertSame(empty, w1.underSprite)
        assertSame(shared, w2.underSprite)
    }

    @Test
    fun `字段改名与二元排除启发式可准确区分 barrel 与 under`() {
        val barrel = FakeRawSprite("barrel")
        val under = FakeRawSprite("under")
        val glow = FakeRawSprite("glow")
        val empty = FakeRawSprite("empty")

        val renamed = RenamedWeapon(barrel, under, glow)
        assertTrue(WeaponSpriteHider.hideBarrelOnTarget(renamed, empty, barrel, under))
        assertSame(empty, renamed.turretLayer)
        assertSame(under, renamed.underLayer)
        assertSame(glow, renamed.glowSprite)

        val binary = BinaryEliminationWeapon(under, barrel)
        assertTrue(WeaponSpriteHider.hideBarrelOnTarget(binary, empty, barrel, barrel))
        assertSame(empty, binary.o00000)
        assertSame(under, binary.underSprite)
    }

    @Test
    fun `完全混淆字段可通过引用身份区分 barrel 并安全处理共享引用的全隐藏`() {
        val barrel = FakeRawSprite("barrel")
        val under = FakeRawSprite("under")
        val empty = FakeRawSprite("empty")

        val distinct = ObfuscatedDistinctWeapon(barrel, under)
        assertTrue(WeaponSpriteHider.hideBarrelOnTarget(distinct, empty, barrel, under))
        assertSame(empty, distinct.o00000)
        assertSame(under, distinct.superField)

        val shared = FakeRawSprite("shared")
        val ambiguous = AmbiguousSharedWeapon(shared, shared)
        assertFalse(WeaponSpriteHider.hideBarrelOnTarget(ambiguous, empty, shared, shared))
        assertSame(shared, ambiguous.o00000)
        assertSame(shared, ambiguous.o00001)

        assertTrue(WeaponSpriteHider.hideAllOnTarget(ambiguous, empty, shared, shared))
        assertTrue(WeaponSpriteHider.hideAllOnTarget(ambiguous, empty, shared, shared))
        assertSame(empty, ambiguous.o00000)
        assertSame(empty, ambiguous.o00001)
        assertNotSame(shared, ambiguous.o00000)
    }
}
