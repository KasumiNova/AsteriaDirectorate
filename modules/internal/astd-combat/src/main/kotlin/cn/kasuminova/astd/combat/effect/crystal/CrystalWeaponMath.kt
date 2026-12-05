package cn.kasuminova.astd.combat.effect.crystal

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object CrystalStatusMath {

    const val CHILL_MAX_STACKS = 50
    const val CHILL_DECAY_SECONDS = 1.0f
    const val CHILL_MOBILITY_ROF_PER_STACK = 0.01f
    const val CHILL_EXTRA_DR_REDUCTION_PER_STACK = 0.01f
    const val CHILL_HULL_ARMOR_TAKEN_PER_STACK = 0.005f

    const val ENTROPY_MAX_STACKS = 30
    const val ENTROPY_DECAY_SECONDS = 1.5f
    const val ENTROPY_TIME_FLOW_PER_STACK = 0.01f
    const val ENTROPY_EXTRA_TIME_FLOW_PER_STACK = 0.02f
    const val ENTROPY_HARD_FLUX_DISSIPATION_PER_STACK = 0.04f

    fun chillMobilityAndRofMult(stacks: Int): Float {
        val s = stacks.coerceIn(0, CHILL_MAX_STACKS)
        return (1f - s * CHILL_MOBILITY_ROF_PER_STACK).coerceAtLeast(0.1f)
    }

    fun chillHullArmorTakenMult(stacks: Int): Float {
        val s = stacks.coerceIn(0, CHILL_MAX_STACKS)
        return 1f + s * CHILL_HULL_ARMOR_TAKEN_PER_STACK
    }

    /**
     * 削弱目标除极寒自身之外获得的额外伤害减免（即 otherTakenMult < 1f 时对应的减免比例）。
     * 返回应叠乘到承伤乘数上的补偿倍率；无额外减免时返回 1f。
     */
    fun chillExtraDrCompensationMult(otherTakenMult: Float, stacks: Int): Float {
        val s = stacks.coerceIn(0, CHILL_MAX_STACKS)
        if (s <= 0 || !otherTakenMult.isFinite() || otherTakenMult >= 1f) return 1f
        val clampedOther = otherTakenMult.coerceAtLeast(0.05f)
        val extraDr = 1f - clampedOther
        val remainRatio = (1f - s * CHILL_EXTRA_DR_REDUCTION_PER_STACK).coerceAtLeast(0f)
        val reducedDr = extraDr * remainRatio
        val desiredFinal = 1f - reducedDr
        return (desiredFinal / clampedOther).coerceAtLeast(1f)
    }

    /**
     * 计算熵冻结应施加在 ship.mutableStats.timeMult 上的最终乘数。
     * 每层降低 1% 时间流速，且按最终比例削弱额外时间流速（otherTimeMult > 1f 的超出部分）2%。
     */
    fun entropyTimeFlowMultToApply(otherTimeMult: Float, stacks: Int): Float {
        val s = stacks.coerceIn(0, ENTROPY_MAX_STACKS)
        if (s <= 0) return 1f
        val safeOther = if (otherTimeMult.isFinite() && otherTimeMult > 0.05f) otherTimeMult else 1f
        val extra = (safeOther - 1f).coerceAtLeast(0f)
        val extraRemainRatio = (1f - s * ENTROPY_EXTRA_TIME_FLOW_PER_STACK).coerceAtLeast(0f)
        val afterExtra = if (extra > 0f) 1f + extra * extraRemainRatio else safeOther
        val baseRemainRatio = (1f - s * ENTROPY_TIME_FLOW_PER_STACK).coerceAtLeast(0.1f)
        val desiredFinal = (afterExtra * baseRemainRatio).coerceAtLeast(0.1f)
        return (desiredFinal / safeOther).coerceIn(0.05f, 1f)
    }

    fun entropyHardFluxDissipationMult(stacks: Int): Float {
        val s = stacks.coerceIn(0, ENTROPY_MAX_STACKS)
        return (1f - s * ENTROPY_HARD_FLUX_DISSIPATION_PER_STACK).coerceAtLeast(0f)
    }
}

object CrystalWeaponMath {

    /**
     * 精确反推传入 Starsector 护甲公式的等效输入伤害 X，使 X * max(0.15, k*X/(k*X + armor)) 等于
     * 以目标破甲强度 targetStrength 计算的预期过甲伤害 baseDamage * max(0.15, k*targetStrength/(k*targetStrength + armor))。
     */
    fun equivalentArmorPierceDamage(
        baseDamage: Float,
        targetStrength: Float,
        armorValue: Float,
        armorTypeMult: Float,
    ): Float {
        if (baseDamage <= 0f) return 0f
        if (armorValue <= 1f || armorTypeMult <= 0f || targetStrength <= baseDamage) return baseDamage
        val targetHit = (targetStrength * armorTypeMult).coerceAtLeast(0.01f)
        val targetFactor = (targetHit / (targetHit + armorValue)).coerceAtLeast(MIN_ARMOR_DAMAGE_MULT)
        val desiredOut = baseDamage * targetFactor

        val minFactorInput = desiredOut / MIN_ARMOR_DAMAGE_MULT
        val minFactorCheck = (minFactorInput * armorTypeMult) / (minFactorInput * armorTypeMult + armorValue)
        if (minFactorCheck <= MIN_ARMOR_DAMAGE_MULT) {
            return minFactorInput.coerceAtLeast(baseDamage)
        }
        // 解二次方程: X * (k*X / (k*X + A)) = desiredOut
        val discriminant = desiredOut * (desiredOut + 4f * armorValue / armorTypeMult)
        val solved = 0.5f * (desiredOut + sqrt(discriminant))
        return solved.coerceAtLeast(baseDamage)
    }

    /**
     * 极寒切割刃：每帧分摊的破片伤害按面板全额伤害计算破甲穿透率。
     */
    fun glacialCutterEquivalentFragDamage(
        frameFragDamage: Float,
        fullPanelDamage: Float,
        cellArmor: Float,
    ): Float = equivalentArmorPierceDamage(
        baseDamage = frameFragDamage,
        targetStrength = fullPanelDamage,
        armorValue = cellArmor,
        armorTypeMult = 0.25f,
    )

    /**
     * 逆熵冰锥炮附着跳伤：能量伤害具备 2 倍穿甲率。
     */
    fun doubleArmorPierceEquivalentDamage(
        baseDamage: Float,
        cellArmor: Float,
    ): Float = equivalentArmorPierceDamage(
        baseDamage = baseDamage,
        targetStrength = baseDamage * 2f,
        armorValue = cellArmor * 0.85f,
        armorTypeMult = 1.0f,
    )

    private const val MIN_ARMOR_DAMAGE_MULT = 0.15f

    const val SHARD_TORRENT_FLAT_COST = 100f
    const val SHARD_TORRENT_POOL_RATIO = 0.001f

    data class ShardTorrentShotCalc(val cost: Float, val damage: Float)

    fun shardTorrentCostAndDamage(
        hasPlating: Boolean,
        maxPoolValue: Float,
        damageMult: Float = if (hasPlating) 2.0f else 1.5f,
    ): ShardTorrentShotCalc {
        val safeMax = maxPoolValue.coerceAtLeast(0f)
        val cost = SHARD_TORRENT_FLAT_COST + safeMax * SHARD_TORRENT_POOL_RATIO
        return ShardTorrentShotCalc(cost = cost, damage = cost * damageMult.coerceAtLeast(0f))
    }

    data class RiftLanceDetonateCalc(val triggered: Boolean, val consumedStacks: Int, val aoeEnergyDamage: Float)

    fun riftIceLanceDetonate(
        currentChillStacks: Int,
        damagePerStack: Float = 200f,
    ): RiftLanceDetonateCalc {
        if (currentChillStacks < 10 || damagePerStack <= 0f) {
            return RiftLanceDetonateCalc(triggered = false, consumedStacks = 0, aoeEnergyDamage = 0f)
        }
        val consumed = floor(currentChillStacks * 0.5f).toInt().coerceAtLeast(1)
        val damage = consumed * damagePerStack
        return RiftLanceDetonateCalc(triggered = true, consumedStacks = consumed, aoeEnergyDamage = damage)
    }

    fun entropyTorpedoDpBaseline(hullSizeOrdinal: Int): Float = when (hullSizeOrdinal) {
        0 -> 5f   // FRIGATE
        1 -> 10f  // DESTROYER
        2 -> 20f  // CRUISER
        3 -> 40f  // CAPITAL_SHIP
        else -> 5f
    }

    fun entropyTorpedoAdaptiveBonus(
        panelDamage: Float,
        unmodifiedDp: Float,
        dpBaseline: Float,
        bonusPerDpDiff: Float,
    ): Float {
        if (panelDamage <= 0f || bonusPerDpDiff <= 0f) return 0f
        val diff = max(0f, unmodifiedDp - dpBaseline)
        return panelDamage * diff * bonusPerDpDiff
    }

    fun entropyTorpedoHardFluxPush(maxFlux: Float, flat: Float, pct: Float): Float {
        if (maxFlux <= 0f) return 0f
        return (flat.coerceAtLeast(0f) + maxFlux * pct.coerceAtLeast(0f)).coerceAtMost(maxFlux)
    }

    fun negentropyBlastPushSpeed(distance: Float, radius: Float, targetMass: Float): Float {
        if (radius <= 0f || distance >= radius) return 0f
        val falloff = (1f - (distance / radius).coerceIn(0f, 1f))
        val massScale = (1600f / max(targetMass, 220f)).coerceIn(0.28f, 2.2f)
        return min(340f, 165f * falloff * massScale)
    }

    fun isWithinConeShockwave(
        originX: Float,
        originY: Float,
        facingDeg: Float,
        coneRange: Float,
        halfAngleDeg: Float,
        targetX: Float,
        targetY: Float,
        targetRadius: Float,
    ): Boolean {
        if (!coneRange.isFinite() || coneRange <= 0f) return false
        if (!halfAngleDeg.isFinite() || halfAngleDeg <= 0f) return false
        val safeRadius = targetRadius.coerceAtLeast(0f)
        val dx = (targetX - originX).toDouble()
        val dy = (targetY - originY).toDouble()
        val dist = hypot(dx, dy)
        val surfaceDist = (dist - safeRadius).coerceAtLeast(0.0)
        if (surfaceDist > coneRange.toDouble()) return false
        if (dist <= safeRadius + 1e-3) return true

        val targetAngleDeg = Math.toDegrees(atan2(dy, dx))
        var diff = ((targetAngleDeg - facingDeg.toDouble()) % 360.0 + 540.0) % 360.0 - 180.0
        if (diff < 0.0) diff = -diff
        val angularRadiusDeg = Math.toDegrees(asin((safeRadius / dist).coerceIn(0.0, 1.0)))
        return diff <= halfAngleDeg.toDouble() + angularRadiusDeg
    }
}
