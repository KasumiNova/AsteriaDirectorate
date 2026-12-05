package cn.kasuminova.astd.combat.hullmods.crystal

import cn.kasuminova.astd.api.combat.CombatFeedback
import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.api.difficulty.ScalingTable
import cn.kasuminova.astd.combat.effect.crystal.CrystalPlatingState
import cn.kasuminova.astd.combat.hullmods.HullmodIncompatibility
import cn.kasuminova.astd.combat.hullmods.arc.ASTDArmorDamageReduction
import cn.kasuminova.astd.combat.hullmods.base.IncompatibleHullmodStripper
import cn.kasuminova.astd.combat.hullmods.base.unsignedPercentOf
import cn.kasuminova.astd.impl.combat.CombatFeedbackImpl
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.renderer.crystal.CrystalShipRenderer
import cn.kasuminova.astd.ui.dsl.HullmodThemes
import cn.kasuminova.astd.ui.dsl.HullmodTone
import cn.kasuminova.astd.ui.dsl.hl
import cn.kasuminova.astd.ui.dsl.hullmodCard
import cn.kasuminova.astd.ui.dsl.v
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseHullMod
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.listeners.AdvanceableListener
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI
import com.fs.starfarer.api.combat.listeners.DamageListener
import com.fs.starfarer.api.combat.listeners.DamageTakenModifier
import com.fs.starfarer.api.ui.TooltipMakerAPI
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class CrystalHeteroPlatingHullMod : BaseHullMod() {

    companion object {
        private val FORBIDDEN_HULLMOD_IDS: Set<String> =
            HullmodIncompatibility.forbiddenByController(CrystalShipIds.HULLMOD_HETERO_PLATING)

        val PLATING_CAPACITY_RATIO = ScalingEntry(0.60f, 0.80f, 1.40f)
        val PLATING_REGEN_RATIO = ScalingEntry(0.30f, 0.40f, 0.70f)
        val BASE_ABSORB_EFFICIENCY = ScalingEntry(1.10f, 1.00f, 0.70f)
        val FRAG_ABSORB_EFFICIENCY = ScalingTable(0.33f, 0.30f, 0.26f, 0.23f, 0.20f)
        val EMP_ABSORB_EFFICIENCY = ScalingTable(0.11f, 0.10f, 0.08f, 0.07f, 0.06f)
        val CONVERSION_EFFICIENCY = ScalingEntry(0.45f, 0.40f, 0.25f)

        private const val MOD_DAMAGE_ID = "astd_crystal_hetero_plating_absorb"
        private const val MOD_PLATING_EMP_ID = CrystalShipIds.MOD_PLATING_EMP_GUARD
        private const val EMP_PROBE_EPSILON = 1e-5f
        private const val HUD_KEY = "astd_crystal_hetero_plating_hud"
        private const val HUD_ICON = "graphics/hullmods/astd_hy_hetero_plating.png"
        private const val FLOAT_TEXT_MIN_INTERVAL = 0.07f

        private val PLATING_ABSORB_TEXT_COLOR = Color(120, 232, 255, 240)
        private val THEME = HullmodThemes.CRYSTAL
        private val feedback: CombatFeedback = CombatFeedbackImpl

        internal data class Values(
            val capacityRatio: Float,
            val regenRatio: Float,
            val baseAbsorbEff: Float,
            val fragAbsorbEff: Float,
            val empAbsorbEff: Float,
            val conversionEff: Float,
        ) {
            companion object {
                fun resolve(isPlayer: Boolean): Values = Values(
                    capacityRatio = DifficultyTuningImpl.valueFor(PLATING_CAPACITY_RATIO, isPlayer),
                    regenRatio = DifficultyTuningImpl.valueFor(PLATING_REGEN_RATIO, isPlayer),
                    baseAbsorbEff = DifficultyTuningImpl.valueFor(BASE_ABSORB_EFFICIENCY, isPlayer),
                    fragAbsorbEff = DifficultyTuningImpl.valueFor(FRAG_ABSORB_EFFICIENCY, isPlayer),
                    empAbsorbEff = DifficultyTuningImpl.valueFor(EMP_ABSORB_EFFICIENCY, isPlayer),
                    conversionEff = DifficultyTuningImpl.valueFor(CONVERSION_EFFICIENCY, isPlayer),
                )
            }
        }
    }

    override fun applyEffectsBeforeShipCreation(hullSize: ShipAPI.HullSize, stats: MutableShipStatsAPI, id: String) {
        IncompatibleHullmodStripper.requestStrip(stats.variant, FORBIDDEN_HULLMOD_IDS, CrystalShipIds.HULLMOD_HETERO_PLATING)
    }

    override fun applyEffectsAfterShipCreation(ship: ShipAPI, id: String) {
        IncompatibleHullmodStripper.requestStrip(ship.variant, FORBIDDEN_HULLMOD_IDS, CrystalShipIds.HULLMOD_HETERO_PLATING)
        IncompatibleHullmodStripper.drainPending()
        enforceNoShield(ship)
    }

    override fun advanceInCombat(ship: ShipAPI, amount: Float) {
        val engine = Global.getCombatEngine() ?: return
        enforceNoShield(ship)
        if (ship.isHulk || !ship.isAlive) return

        CrystalShipVisualBridge.ensureTracked(engine, ship)
        if (!ship.hasListenerOfClass(PlatingRuntimeListener::class.java)) {
            val listener = PlatingRuntimeListener(ship, engine)
            ship.addListener(listener)
            ship.setCustomData(CrystalPlatingState.CUSTOM_DATA_KEY, listener)
        }
    }

    override fun showInRefitScreenModPickerFor(ship: ShipAPI): Boolean = false

    override fun addPostDescriptionSection(
        tooltip: TooltipMakerAPI,
        hullSize: ShipAPI.HullSize,
        ship: ShipAPI?,
        width: Float,
        isForModSpec: Boolean,
    ) {
        val isPlayer = ship == null || ship.owner == 0
        val values = Values.resolve(isPlayer)
        tooltip.hullmodCard(width, THEME, spec?.displayName) {
            para("ui.hullmod.crystal_plating.desc")
            heading("ui.hullmod.export.section.effect")
            table {
                row(
                    "ui.hullmod.crystal_plating.row.cap.label",
                    "ui.hullmod.crystal_plating.row.cap.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("pct", unsignedPercentOf(values.capacityRatio)),
                )
                row(
                    "ui.hullmod.crystal_plating.row.regen.label",
                    "ui.hullmod.crystal_plating.row.regen.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("pct", unsignedPercentOf(values.regenRatio)),
                )
                row(
                    "ui.hullmod.crystal_plating.row.absorb.label",
                    "ui.hullmod.crystal_plating.row.absorb.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("val", String.format(Locale.ROOT, "%.2f", values.baseAbsorbEff)),
                )
                row(
                    "ui.hullmod.crystal_plating.row.frag_emp.label",
                    "ui.hullmod.crystal_plating.row.frag_emp.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("frag", String.format(Locale.ROOT, "%.2f", values.fragAbsorbEff)),
                    v("emp", String.format(Locale.ROOT, "%.2f", values.empAbsorbEff)),
                )
                row(
                    "ui.hullmod.crystal_plating.row.conv.label",
                    "ui.hullmod.crystal_plating.row.conv.value",
                    HullmodTone.DEFAULT, HullmodTone.ORANGE,
                    v("val", String.format(Locale.ROOT, "%.2f", values.conversionEff)),
                )
                row(
                    "ui.hullmod.crystal_plating.row.armor.label",
                    "ui.hullmod.crystal_plating.row.armor.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", unsignedPercentOf(CrystalShipMath.PLATING_BASE_ARMOR_FRACTION)),
                )
            }
            val startPct = unsignedPercentOf(CrystalShipMath.PLATING_REGEN_DECAY_START)
            val endPct = unsignedPercentOf(CrystalShipMath.PLATING_REGEN_DECAY_END)
            val softFluxPerPt = CrystalShipMath.PLATING_REGEN_SOFT_FLUX_PER_POINT.toInt().toString()
            val bleedPct = unsignedPercentOf(CrystalShipMath.PLATING_BLEED_THRESHOLD)
            para(
                "ui.hullmod.crystal_plating.line.regen_rules",
                v("start", startPct),
                v("end", endPct),
                v("flux", softFluxPerPt),
                hl(startPct, HullmodTone.HIGHLIGHT),
                hl(endPct, HullmodTone.HIGHLIGHT),
                hl("${softFluxPerPt}点软辐能", HullmodTone.ORANGE),
            )
            heading("ui.hullmod.crystal_plating.section.limits")
            para(
                "ui.hullmod.crystal_plating.line.bleed",
                v("threshold", bleedPct),
                hl("#", HullmodTone.RED),
                hl(bleedPct, HullmodTone.RED),
            )
            para(
                "ui.hullmod.crystal_plating.line.no_shield",
                hl("#", HullmodTone.RED),
                hl("无法安装护盾", HullmodTone.RED),
            )
            spacer(6f)
            para("ui.hullmod.export.difficulty_note", hl("难度系数", HullmodTone.DEFAULT))
        }
    }

    override fun getBorderColor(): Color = THEME.borderColor

    override fun getNameColor(): Color = THEME.nameColor

    private fun enforceNoShield(ship: ShipAPI) {
        val shield = ship.shield ?: return
        shield.arc = 0f
        if (shield.isOn) {
            shield.toggleOff()
        }
    }

    internal class PlatingRuntimeListener(
        private val ship: ShipAPI,
        private val engine: CombatEngineAPI,
    ) : DamageTakenModifier, DamageListener, AdvanceableListener, CrystalPlatingState {

        private var values: Values = Values.resolve(ship.owner == 0)
        private var current: Float = 0f
        private var platingInitialized: Boolean = false
        private var protectedHull: Float = ship.hitpoints
        private var protectedArmor: Array<FloatArray> = snapshotArmor()
        private var expectedLegitHullDrop: Float = 0f
        private val legitArmorCells = HashSet<Int>()
        private var currentEmpStatMult: Float = 1f
        private var lastHandledEmpSource: Any? = null
        private var lastFrameDt: Float = 1f / 60f
        private var floatTextCooldown: Float = 0f
        private var recentDropWindow: Float = 0f
        private var recentDropAccum: Float = 0f

        override val currentPlating: Float
            get() {
                ensureInitialized()
                return current
            }

        override val maxPlating: Float
            get() = computeMaxPlating()

        override fun consumePlating(amount: Float): Float {
            ensureInitialized()
            if (amount <= 0f || current <= 0f) return 0f
            val taken = min(current, amount)
            current -= taken
            syncPlatingEmpGuard(computeMaxPlating())
            return taken
        }

        fun recentDropRatio(): Float {
            val maxP = maxPlating
            return if (maxP > 1f) (recentDropAccum / maxP).coerceIn(0f, 1f) else 0f
        }

        override fun advance(amount: Float) {
            if (ship.isHulk || !ship.isAlive || !engine.isEntityInPlay(ship)) {
                ship.mutableStats.empDamageTakenMult.unmodifyMult(MOD_PLATING_EMP_ID)
                ship.removeListener(this)
                return
            }
            if (engine.isPaused || amount <= 0f) return

            lastFrameDt = amount.coerceIn(0.001f, 0.1f)
            values = Values.resolve(ship.owner == 0)
            ensureInitialized()
            val maxP = computeMaxPlating()
            if (current > maxP) current = maxP
            lastHandledEmpSource = null

            if (floatTextCooldown > 0f) floatTextCooldown = (floatTextCooldown - amount).coerceAtLeast(0f)
            recentDropWindow += amount
            if (recentDropWindow >= 1.5f) {
                recentDropWindow = 0f
                recentDropAccum *= 0.35f
            }

            guardAgainstTrueDamage(maxP)

            val stanceRegenMult = (ship.customData[CrystalShipIds.DATA_STANCE_REGEN_MULT] as? Float) ?: 1f
            val regenPaused = (ship.customData[CrystalShipIds.DATA_PLATING_REGEN_PAUSED] as? Boolean == true) || ship.isPhased
            val tracker = ship.fluxTracker
            val canRegen = !tracker.isVenting && !tracker.isOverloaded && !regenPaused && stanceRegenMult > 0.001f && current < maxP
            var regeneratedThisFrame = false

            if (canRegen) {
                val baseRate = ship.mutableStats.fluxDissipation.modifiedValue * values.regenRatio
                val fluxFactor = CrystalShipMath.platingRegenFluxFactor(tracker.fluxLevel)
                val maxFlux = tracker.maxFlux
                val headroom = (maxFlux * 0.99f - tracker.currFlux).coerceAtLeast(0f)
                val maxRegenByFlux = headroom / CrystalShipMath.PLATING_REGEN_SOFT_FLUX_PER_POINT
                val desired = baseRate * fluxFactor * stanceRegenMult * amount
                val gained = min(min(desired, maxP - current), maxRegenByFlux).coerceAtLeast(0f)
                if (gained > 0.0001f) {
                    current += gained
                    tracker.increaseFlux(gained * CrystalShipMath.PLATING_REGEN_SOFT_FLUX_PER_POINT, false)
                    regeneratedThisFrame = true
                }
            }

            syncPlatingEmpGuard(maxP)
            val visual = CrystalShipVisualBridge.ensureTracked(engine, ship)
            visual.syncPlating(current, maxP, regeneratedThisFrame)
            maintainPlayerHud(maxP)
        }

        override fun modifyDamageTaken(
            param: Any?,
            target: CombatEntityAPI?,
            damage: DamageAPI?,
            point: Vector2f?,
            shieldHit: Boolean,
        ): String? {
            val dmg = damage ?: return null
            if (target !== ship || ship.isHulk || !ship.isAlive || shieldHit) return null

            // 连续光束会跨帧复用同一 DamageAPI 实例，每次回调先清除旧帧残留乘数
            dmg.modifier.unmodify(MOD_DAMAGE_ID)
            ensureInitialized()

            val maxP = computeMaxPlating()
            val incomingDmg = effectiveAmount(dmg)
            if (current <= 0f || maxP <= 0f) {
                syncPlatingEmpGuard(maxP)
                expectedLegitHullDrop += incomingDmg
                markLegitArmorSplash(point)
                return null
            }

            val incomingEmp = effectiveEmpAmount(dmg)
            if (incomingEmp > 0f && param != null) {
                lastHandledEmpSource = param
            }
            val stanceDmgMult = (ship.customData[CrystalShipIds.DATA_STANCE_DAMAGE_MULT] as? Float) ?: 1f
            val extraArmorFrac = (ship.customData[CrystalShipIds.DATA_PLATING_ARMOR_FRACTION] as? Float) ?: 0f
            val totalArmorFrac = (CrystalShipMath.PLATING_BASE_ARMOR_FRACTION + extraArmorFrac).coerceAtLeast(0f)
            val basePlatingArmor = if (totalArmorFrac > 0f) ship.armorGrid.armorRating * totalArmorFrac else 0f
            val effectivePlatingArmor = if (basePlatingArmor > 0f) {
                ship.mutableStats.effectiveArmorBonus.computeEffective(basePlatingArmor).coerceAtLeast(0f)
            } else {
                0f
            }
            val isBeam = param is BeamAPI || dmg.isDps
            val hitBaseDamage = if (dmg.baseDamage > 0f) dmg.baseDamage else dmg.damage
            val baseHitStrength = ASTDArmorDamageReduction.hitStrength(dmg.type, hitBaseDamage, isBeam)
            val hitStrength = dmg.stats?.hitStrengthBonus?.computeEffective(baseHitStrength) ?: baseHitStrength
            val damageTakenMult = resolvePlatingDamageTakenMult(dmg.type, isBeam)
            val realEmpMult = CrystalShipMath.effectiveStatExcludingMult(
                ship.mutableStats.empDamageTakenMult,
                MOD_PLATING_EMP_ID,
            ).coerceIn(0f, CrystalShipMath.MAX_PURE_EMP_EFFECTIVE_MULT)

            val res = CrystalShipMath.resolvePlatingHit(
                incomingDamage = incomingDmg,
                damageType = dmg.type,
                incomingEmp = incomingEmp,
                currentPlating = current,
                maxPlating = maxP,
                baseAbsorbEff = values.baseAbsorbEff,
                fragAbsorbEff = values.fragAbsorbEff,
                empAbsorbEff = values.empAbsorbEff,
                conversionEff = values.conversionEff,
                stanceDamageMult = stanceDmgMult,
                platingArmorValue = effectivePlatingArmor,
                hitStrength = hitStrength,
                effectiveArmorMult = 1f,
                maxArmorDamageReduction = ship.mutableStats.maxArmorDamageReduction.modifiedValue,
                damageTakenMult = damageTakenMult,
                empDamageTakenMult = realEmpMult,
            )

            applyPlatingConsumption(res, point ?: ship.location)

            val passDamage = incomingDmg * res.hullPassThroughRatio
            expectedLegitHullDrop += passDamage
            if (passDamage > 0.01f) {
                markLegitArmorSplash(point)
            }

            if (res.hullPassThroughRatio < 0.999f) {
                dmg.modifier.modifyMult(MOD_DAMAGE_ID, res.hullPassThroughRatio)
            }
            // Damage.computeFluxDealt 已乘以 dmg.modifier：
            // 仅在本次部分渗漏/击穿时临时解除 empDamageTakenMult 避免二次平方衰减，满吸收时保持探针拦截。
            if (res.empPassThroughRatio > 0.001f) {
                ship.mutableStats.empDamageTakenMult.unmodifyMult(MOD_PLATING_EMP_ID)
                currentEmpStatMult = 1f
            } else {
                syncPlatingEmpGuard(maxP)
            }
            return if (res.hullPassThroughRatio < 0.999f) MOD_DAMAGE_ID else null
        }

        override fun reportDamageApplied(source: Any?, target: CombatEntityAPI?, result: ApplyDamageResultAPI?) {
            if (target !== ship) return
            if (ship.isHulk || !ship.isAlive) {
                lastHandledEmpSource = null
                return
            }

            val maxP = computeMaxPlating()
            if (source != null && source === lastHandledEmpSource) {
                lastHandledEmpSource = null
                syncPlatingEmpGuard(maxP)
                return
            }

            // Starsector 引擎对 baseDamage <= 0 的纯 EMP 伤害（如电弧）会跳过 modifyDamageTaken，
            // 通过 empDamageTakenMult 探针乘数拦下绝大部分实伤，并在此处仅针对纯 EMP 结算还原并扣减镀层。
            val resObj = result
            val appliedEmp = resObj?.empDamage ?: 0f
            val isPureEmpHit = resObj != null &&
                appliedEmp > 0f &&
                resObj.damageToHull <= 0f &&
                resObj.totalDamageToArmor <= 0f &&
                resObj.damageToShields <= 0f &&
                resObj.overMaxDamageToShields <= 0f
            if (isPureEmpHit && current > 0f && maxP > 0f && currentEmpStatMult > 0f && currentEmpStatMult < 0.999f) {
                val empStat = ship.mutableStats.empDamageTakenMult
                val totalEmpMult = empStat.modifiedValue
                val realEmpMult = CrystalShipMath.effectiveStatExcludingMult(empStat, MOD_PLATING_EMP_ID)
                val effectiveEmp = CrystalShipMath.resolvePureEmpPlatingInput(
                    appliedEmp = appliedEmp,
                    totalEmpMult = totalEmpMult,
                    realEmpMultWithoutProbe = realEmpMult,
                )
                val stanceDmgMult = (ship.customData[CrystalShipIds.DATA_STANCE_DAMAGE_MULT] as? Float) ?: 1f
                val res = CrystalShipMath.resolvePlatingHit(
                    incomingDamage = 0f,
                    damageType = DamageType.ENERGY,
                    incomingEmp = effectiveEmp,
                    currentPlating = current,
                    maxPlating = maxP,
                    baseAbsorbEff = values.baseAbsorbEff,
                    fragAbsorbEff = values.fragAbsorbEff,
                    empAbsorbEff = values.empAbsorbEff,
                    conversionEff = values.conversionEff,
                    stanceDamageMult = stanceDmgMult,
                    platingArmorValue = 0f,
                )
                applyPlatingConsumption(res, ship.location)
            }
            syncPlatingEmpGuard(maxP)
        }

        private fun applyPlatingConsumption(res: PlatingHitResult, hitPoint: Vector2f) {
            if (res.platingConsumed <= 0f) return
            current = (current - res.platingConsumed).coerceAtLeast(0f)
            recentDropAccum += res.platingConsumed
            if (res.hardFluxAdded > 0f) {
                ship.fluxTracker.increaseFlux(res.hardFluxAdded, true)
            }
            val visual = CrystalShipVisualBridge.ensureTracked(engine, ship)
            CrystalShipRenderer.spawnPlatingImpactVfx(engine, ship, visual, hitPoint, res.platingConsumed)

            val shownDamage = res.platingConsumed
            if (shownDamage >= 12f && floatTextCooldown <= 0f) {
                floatTextCooldown = FLOAT_TEXT_MIN_INTERVAL
                engine.addFloatingDamageText(
                    hitPoint,
                    shownDamage,
                    PLATING_ABSORB_TEXT_COLOR,
                    ship,
                    null,
                )
            }
        }

        private fun resolvePlatingDamageTakenMult(damageType: DamageType, isBeam: Boolean): Float {
            val stats = ship.mutableStats
            val shieldMult = stats.shieldDamageTakenMult.modifiedValue.coerceAtLeast(0f)
            val beamMult = if (isBeam) stats.beamDamageTakenMult.modifiedValue.coerceAtLeast(0f) else 1f
            val typeMult = when (damageType) {
                DamageType.KINETIC ->
                    stats.kineticDamageTakenMult.modifiedValue.coerceAtLeast(0f) *
                        stats.kineticShieldDamageTakenMult.modifiedValue.coerceAtLeast(0f)
                DamageType.HIGH_EXPLOSIVE ->
                    stats.highExplosiveDamageTakenMult.modifiedValue.coerceAtLeast(0f) *
                        stats.highExplosiveShieldDamageTakenMult.modifiedValue.coerceAtLeast(0f)
                DamageType.ENERGY ->
                    stats.energyDamageTakenMult.modifiedValue.coerceAtLeast(0f) *
                        stats.energyShieldDamageTakenMult.modifiedValue.coerceAtLeast(0f)
                DamageType.FRAGMENTATION ->
                    stats.fragmentationDamageTakenMult.modifiedValue.coerceAtLeast(0f) *
                        stats.fragmentationShieldDamageTakenMult.modifiedValue.coerceAtLeast(0f)
                DamageType.OTHER -> 1f
            }
            return (shieldMult * beamMult * typeMult).coerceAtLeast(0f)
        }

        private fun syncPlatingEmpGuard(maxP: Float) {
            if (current <= 0f || maxP <= 0f) {
                ship.mutableStats.empDamageTakenMult.unmodifyMult(MOD_PLATING_EMP_ID)
                currentEmpStatMult = 1f
                return
            }
            val absorbFrac = CrystalShipMath.platingBleedAbsorptionRatio(current / maxP)
            val empMult = (1f - absorbFrac).coerceAtLeast(EMP_PROBE_EPSILON)
            ship.mutableStats.empDamageTakenMult.modifyMult(MOD_PLATING_EMP_ID, empMult)
            currentEmpStatMult = empMult
        }

        private fun ensureInitialized() {
            if (platingInitialized) return
            platingInitialized = true
            current = computeMaxPlating()
            syncPlatingEmpGuard(computeMaxPlating())
        }

        private fun markLegitArmorSplash(point: Vector2f?) {
            val hit = point ?: return
            val cell = ship.armorGrid.getCellAtLocation(hit) ?: return
            if (cell.size < 2) return
            val grid = ship.armorGrid.grid
            val cols = grid.size
            val rows = if (cols > 0) grid[0].size else 0
            val cx = cell[0]
            val cy = cell[1]
            // 原版护甲溅射为受击格周围 5x5 邻域
            for (dx in -2..2) {
                val nx = cx + dx
                if (nx !in 0 until cols) continue
                for (dy in -2..2) {
                    val ny = cy + dy
                    if (ny !in 0 until rows) continue
                    legitArmorCells += (nx shl 16) or ny
                }
            }
        }

        private fun guardAgainstTrueDamage(maxP: Float) {
            val stanceDmgMult = (ship.customData[CrystalShipIds.DATA_STANCE_DAMAGE_MULT] as? Float) ?: 1f
            val currentHull = ship.hitpoints
            if (currentHull >= protectedHull) {
                protectedHull = currentHull
            } else {
                val allowedHull = (protectedHull - expectedLegitHullDrop).coerceAtLeast(0f)
                if (currentHull < allowedHull - 0.5f && current > 0f && maxP > 0f) {
                    val guard = CrystalShipMath.resolveTrueDamageGuard(
                        protectedValue = allowedHull,
                        currentValue = currentHull,
                        currentPlating = current,
                        maxPlating = maxP,
                        baseAbsorbEff = values.baseAbsorbEff,
                        conversionEff = values.conversionEff,
                        stanceDamageMult = stanceDmgMult,
                    )
                    if (guard.restoreAmount > 0.01f) {
                        val restored = (currentHull + guard.restoreAmount).coerceAtMost(ship.maxHitpoints)
                        ship.hitpoints = restored
                        current = (current - guard.platingConsumed).coerceAtLeast(0f)
                        recentDropAccum += guard.platingConsumed
                        if (guard.hardFluxAdded > 0f) {
                            ship.fluxTracker.increaseFlux(guard.hardFluxAdded, true)
                        }
                        val visual = CrystalShipVisualBridge.ensureTracked(engine, ship)
                        CrystalShipRenderer.spawnPlatingImpactVfx(engine, ship, visual, ship.location, guard.platingConsumed)
                        protectedHull = restored
                    } else {
                        protectedHull = currentHull
                    }
                } else {
                    protectedHull = currentHull
                }
            }

            val grid = ship.armorGrid
            val cols = grid.grid.size
            val rows = if (cols > 0) grid.grid[0].size else 0
            if (cols == protectedArmor.size && (cols == 0 || rows == protectedArmor[0].size)) {
                var totalRestored = 0f
                var totalConsumed = 0f
                var totalHardFlux = 0f
                for (x in 0 until cols) {
                    for (y in 0 until rows) {
                        val cur = grid.getArmorValue(x, y)
                        val prev = protectedArmor[x][y]
                        val cellKey = (x shl 16) or y
                        if (cur >= prev || cellKey in legitArmorCells) {
                            protectedArmor[x][y] = cur
                        } else if (prev - cur > 0.5f && current > 0f && maxP > 0f) {
                            val guard = CrystalShipMath.resolveTrueDamageGuard(
                                protectedValue = prev,
                                currentValue = cur,
                                currentPlating = current,
                                maxPlating = maxP,
                                baseAbsorbEff = values.baseAbsorbEff,
                                conversionEff = values.conversionEff,
                                stanceDamageMult = stanceDmgMult,
                            )
                            if (guard.restoreAmount > 0.01f) {
                                val nextVal = (cur + guard.restoreAmount).coerceAtMost(grid.maxArmorInCell)
                                grid.setArmorValue(x, y, nextVal)
                                current = (current - guard.platingConsumed).coerceAtLeast(0f)
                                totalRestored += guard.restoreAmount
                                totalConsumed += guard.platingConsumed
                                totalHardFlux += guard.hardFluxAdded
                                protectedArmor[x][y] = nextVal
                            } else {
                                protectedArmor[x][y] = cur
                            }
                        } else {
                            protectedArmor[x][y] = cur
                        }
                    }
                }
                if (totalHardFlux > 0f) {
                    ship.fluxTracker.increaseFlux(totalHardFlux, true)
                }
                if (totalRestored > 1f && totalConsumed > 0f) {
                    recentDropAccum += totalConsumed
                    val visual = CrystalShipVisualBridge.ensureTracked(engine, ship)
                    CrystalShipRenderer.spawnPlatingImpactVfx(engine, ship, visual, ship.location, totalConsumed)
                }
            } else {
                protectedArmor = snapshotArmor()
            }
            expectedLegitHullDrop = 0f
            legitArmorCells.clear()
        }

        private fun snapshotArmor(): Array<FloatArray> {
            val grid = ship.armorGrid
            val cols = grid.grid.size
            val rows = if (cols > 0) grid.grid[0].size else 0
            return Array(cols) { x -> FloatArray(rows) { y -> grid.getArmorValue(x, y) } }
        }

        private fun computeMaxPlating(): Float {
            val maxFlux = ship.fluxTracker?.maxFlux ?: ship.mutableStats.fluxCapacity.modifiedValue
            val extraMult = (ship.customData[CrystalShipIds.DATA_PLATING_MAX_MULT] as? Float) ?: 1f
            return max(1f, maxFlux * values.capacityRatio * extraMult)
        }

        private fun effectiveAmount(dmg: DamageAPI): Float {
            val dur = if (dmg.isDps) {
                if (dmg.dpsDuration > 0f) dmg.dpsDuration else lastFrameDt
            } else {
                1f
            }
            val mult = dmg.multiplier.coerceAtLeast(0f) * dmg.modifier.modifiedValue.coerceAtLeast(0f)
            return dmg.damage.coerceAtLeast(0f) * dur * mult
        }

        private fun effectiveEmpAmount(dmg: DamageAPI): Float {
            val dur = if (dmg.isDps) {
                if (dmg.dpsDuration > 0f) dmg.dpsDuration else lastFrameDt
            } else {
                1f
            }
            val mult = dmg.multiplier.coerceAtLeast(0f) * dmg.modifier.modifiedValue.coerceAtLeast(0f)
            return dmg.fluxComponent.coerceAtLeast(0f) * dur * mult
        }

        private fun maintainPlayerHud(maxP: Float) {
            if (ship != engine.playerShip) return
            val pct = floor((current / maxP).coerceIn(0f, 1f) * 1000f) / 10f
            val bleedWarning = current / maxP < CrystalShipMath.PLATING_BLEED_THRESHOLD
            val key = if (bleedWarning) "ui.crystal.plating.hud.bleed" else "ui.crystal.plating.hud.normal"
            feedback.maintainPlayerStatus(
                engine,
                HUD_KEY,
                HUD_ICON,
                I18n[I18n.Categories.MOD, "ui.crystal.plating.hud.title"],
                I18n.t(
                    I18n.Categories.MOD,
                    key,
                    "cur" to current.roundToInt(),
                    "max" to maxP.roundToInt(),
                    "pct" to pct,
                ),
                negative = bleedWarning,
            )
        }
    }
}
