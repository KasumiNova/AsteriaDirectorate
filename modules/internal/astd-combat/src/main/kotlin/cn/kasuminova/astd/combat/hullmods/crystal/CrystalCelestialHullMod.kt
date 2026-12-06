package cn.kasuminova.astd.combat.hullmods.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.hullmods.base.signedPercentOf
import cn.kasuminova.astd.combat.hullmods.base.unsignedPercentOf
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.ui.dsl.HullmodThemes
import cn.kasuminova.astd.ui.dsl.HullmodTone
import cn.kasuminova.astd.ui.dsl.hl
import cn.kasuminova.astd.ui.dsl.hullmodCard
import cn.kasuminova.astd.ui.dsl.v
import cn.kasuminova.astd.renderer.effect.system.ShipGlowRenderer
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.combat.BaseHullMod
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.impl.campaign.ids.Stats
import com.fs.starfarer.api.ui.TooltipMakerAPI
import java.awt.Color

class CrystalCelestialHullMod : BaseHullMod() {

    companion object {
        val RANGE_FRIGATE = ScalingEntry(0.15f, 0.20f, 0.35f)
        val RANGE_DESTROYER = ScalingEntry(0.15f, 0.20f, 0.35f)
        val RANGE_CRUISER = ScalingEntry(0.25f, 0.30f, 0.45f)
        val RANGE_CAPITAL = ScalingEntry(0.35f, 0.40f, 0.55f)
        val HULL_DAMAGE_REDUCTION = ScalingEntry(0.20f, 0.30f, 0.60f)

        const val MIN_ARMOR_FRACTION_BONUS = 0.10f
        private const val INVALID_CAPTAIN_CR_PENALTY = -10f
        private val THEME = HullmodThemes.CRYSTAL

        fun rangeBonusFor(hullSize: ShipAPI.HullSize, isPlayer: Boolean): Float {
            val entry = when (hullSize) {
                ShipAPI.HullSize.FRIGATE -> RANGE_FRIGATE
                ShipAPI.HullSize.DESTROYER -> RANGE_DESTROYER
                ShipAPI.HullSize.CRUISER -> RANGE_CRUISER
                ShipAPI.HullSize.CAPITAL_SHIP -> RANGE_CAPITAL
                else -> RANGE_FRIGATE
            }
            return DifficultyTuningImpl.valueFor(entry, isPlayer)
        }

        fun isCrystalAiCore(captain: PersonAPI?): Boolean {
            if (captain == null || captain.isDefault) return true
            val coreId = captain.aiCoreId ?: return false
            return coreId.startsWith(CrystalShipIds.AI_CORE_ID_PREFIX)
        }
    }

    override fun applyEffectsBeforeShipCreation(hullSize: ShipAPI.HullSize, stats: MutableShipStatsAPI, id: String) {
        val inPlayerFleet = isInPlayerFleet(stats)
        val isPlayer = (stats.fleetMember?.owner ?: 1) == 0 || inPlayerFleet

        // 视作全自动舰船：零船员需求
        stats.minCrewMod.modifyMult(id, 0f)
        stats.maxCrewMod.modifyMult(id, 0f)

        // 非玩家舰队所属舰船始终不可打捞
        if (!inPlayerFleet) {
            stats.dynamic.getMod(Stats.INDIVIDUAL_SHIP_RECOVERY_MOD).modifyMult(id, 0f)
        }

        // 搭载人类军官或非寒曜 AI 核心时，最大战备值 -1000%
        val captain = stats.fleetMember?.captain
        if (captain != null && !captain.isDefault && !isCrystalAiCore(captain)) {
            stats.maxCombatReadiness.modifyFlat(
                id,
                INVALID_CAPTAIN_CR_PENALTY,
                I18n[I18n.Categories.MOD, "ui.hullmod.crystal_celestial.invalid_captain_penalty"],
            )
        }

        val rangeBonus = rangeBonusFor(hullSize, isPlayer)
        val rangePercent = rangeBonus * 100f
        stats.ballisticWeaponRangeBonus.modifyPercent(id, rangePercent)
        stats.energyWeaponRangeBonus.modifyPercent(id, rangePercent)

        val hullDr = DifficultyTuningImpl.valueFor(HULL_DAMAGE_REDUCTION, isPlayer).coerceIn(0f, 0.90f)
        stats.hullDamageTakenMult.modifyMult(id, 1f - hullDr)
        stats.minArmorFraction.modifyFlat(id, MIN_ARMOR_FRACTION_BONUS)
    }

    override fun applyEffectsAfterShipCreation(ship: ShipAPI, id: String) {
        ship.isInvalidTransferCommandTarget = ship.owner != 0
        ShipGlowRenderer.suppressOverlayBarrelsForUi(ship)
    }

    override fun advanceInCombat(ship: ShipAPI, amount: Float) {
        val engine = Global.getCombatEngine() ?: return
        if (ship.isHulk || !ship.isAlive) return
        CrystalShipVisualBridge.ensureTracked(engine, ship)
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
        val hullDr = DifficultyTuningImpl.valueFor(HULL_DAMAGE_REDUCTION, isPlayer).coerceIn(0f, 0.90f)
        val rFrig = signedPercentOf(DifficultyTuningImpl.valueFor(RANGE_FRIGATE, isPlayer))
        val rDest = signedPercentOf(DifficultyTuningImpl.valueFor(RANGE_DESTROYER, isPlayer))
        val rCrui = signedPercentOf(DifficultyTuningImpl.valueFor(RANGE_CRUISER, isPlayer))
        val rCap = signedPercentOf(DifficultyTuningImpl.valueFor(RANGE_CAPITAL, isPlayer))
        val captainPenalty = unsignedPercentOf(-INVALID_CAPTAIN_CR_PENALTY)

        tooltip.hullmodCard(width, THEME, spec?.displayName) {
            para("ui.hullmod.crystal_celestial.desc")
            heading("ui.hullmod.export.section.effect")
            table {
                row(
                    "ui.hullmod.crystal_celestial.row.auto.label",
                    "ui.hullmod.crystal_celestial.row.auto.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                )
                row(
                    "ui.hullmod.crystal_celestial.row.range.label",
                    "ui.hullmod.crystal_celestial.row.range.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("ranges", "$rFrig / $rDest / $rCrui / $rCap"),
                )
                row(
                    "ui.hullmod.crystal_celestial.row.hull_dr.label",
                    "ui.hullmod.crystal_celestial.row.hull_dr.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", unsignedPercentOf(hullDr)),
                )
                row(
                    "ui.hullmod.crystal_celestial.row.min_armor.label",
                    "ui.hullmod.crystal_celestial.row.min_armor.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", signedPercentOf(MIN_ARMOR_FRACTION_BONUS)),
                )
            }
            heading("ui.hullmod.crystal_celestial.section.limits")
            para(
                "ui.hullmod.crystal_celestial.line.unrecoverable",
                hl("#", HullmodTone.RED),
                hl("无法被打捞", HullmodTone.RED),
            )
            para(
                "ui.hullmod.crystal_celestial.line.captain_limit",
                v("penalty", captainPenalty),
                hl("#", HullmodTone.RED),
                hl(captainPenalty, HullmodTone.RED),
            )
            spacer(6f)
            para("ui.hullmod.export.difficulty_note", hl("难度系数", HullmodTone.DEFAULT))
        }
    }

    override fun getBorderColor(): Color = THEME.borderColor

    override fun getNameColor(): Color = THEME.nameColor
}
