package cn.kasuminova.astd.combat.hullmods.crystal

import cn.kasuminova.astd.api.combat.CombatFeedback
import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.hullmods.base.signedPercentOf
import cn.kasuminova.astd.combat.hullmods.base.unsignedPercentOf
import cn.kasuminova.astd.impl.combat.CombatFeedbackImpl
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.ui.dsl.HullmodThemes
import cn.kasuminova.astd.ui.dsl.HullmodTone
import cn.kasuminova.astd.ui.dsl.hl
import cn.kasuminova.astd.ui.dsl.hullmodCard
import cn.kasuminova.astd.ui.dsl.v
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseHullMod
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.ui.TooltipMakerAPI
import org.lwjgl.util.vector.Vector2f
import java.awt.Color

class CrystalHexFluxNetworkHullMod : BaseHullMod() {

    companion object {
        val WEAPON_FLUX_REDUCTION = ScalingEntry(0.10f, 0.20f, 0.50f)
        val VENT_RATE_BONUS = ScalingEntry(0.20f, 0.25f, 0.40f)
        val EMP_RESIST = ScalingEntry(0.40f, 0.50f, 0.80f)
        val VENT_DAMAGE_REDUCTION = ScalingEntry(0.22f, 0.33f, 0.66f)

        private const val VENT_DR_MOD_ID = "astd_hy_hex_flux_vent_dr"
        private const val HUD_KEY = "astd_hy_hex_flux_vent_hud"
        private const val HUD_ICON = "graphics/hullmods/astd_hy_hex_flux_network.png"
        private val THEME = HullmodThemes.CRYSTAL
        private val feedback: CombatFeedback = CombatFeedbackImpl
    }

    override fun applyEffectsBeforeShipCreation(hullSize: ShipAPI.HullSize, stats: MutableShipStatsAPI, id: String) {
        val isPlayer = (stats.fleetMember?.owner ?: 1) == 0 || isInPlayerFleet(stats)
        val fluxReduction = DifficultyTuningImpl.valueFor(WEAPON_FLUX_REDUCTION, isPlayer).coerceIn(0f, 0.90f)
        val fluxMult = 1f - fluxReduction
        val ventBonus = DifficultyTuningImpl.valueFor(VENT_RATE_BONUS, isPlayer)
        val empResist = DifficultyTuningImpl.valueFor(EMP_RESIST, isPlayer).coerceIn(0f, 0.95f)

        stats.ballisticWeaponFluxCostMod.modifyMult(id, fluxMult)
        stats.energyWeaponFluxCostMod.modifyMult(id, fluxMult)
        stats.missileWeaponFluxCostMod.modifyMult(id, fluxMult)
        stats.ventRateMult.modifyPercent(id, ventBonus * 100f)
        stats.empDamageTakenMult.modifyMult(id, 1f - empResist)
    }

    override fun advanceInCombat(ship: ShipAPI, amount: Float) {
        val engine = Global.getCombatEngine() ?: return
        if (ship.isHulk || !ship.isAlive) return

        val tracker = ship.fluxTracker
        val stats = ship.mutableStats
        val isPlayer = ship.owner == 0

        if (!engine.isPaused && tracker.isOverloaded) {
            tracker.stopOverload()
            tracker.ventFlux()
            ship.setCustomData(CrystalShipIds.DATA_FORCE_CONDENSED_FLAG, true)
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = ship.location,
                count = 14,
                speedMin = 55f,
                speedMax = 150f,
                sizeMin = 6f,
                sizeMax = 12f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
            )
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                ship.location,
                Vector2f(ship.velocity.x * 0.3f, ship.velocity.y * 0.3f),
                ship.collisionRadius * 1.15f,
                1.4f,
                0.1f,
                0.35f,
                0.75f,
                Color(180, 238, 255, 115),
            )
        }

        if (tracker.isVenting) {
            val dr = DifficultyTuningImpl.valueFor(VENT_DAMAGE_REDUCTION, isPlayer).coerceIn(0f, 0.90f)
            val mult = 1f - dr
            stats.hullDamageTakenMult.modifyMult(VENT_DR_MOD_ID, mult)
            stats.armorDamageTakenMult.modifyMult(VENT_DR_MOD_ID, mult)
            stats.shieldDamageTakenMult.modifyMult(VENT_DR_MOD_ID, mult)

            if (ship == engine.playerShip) {
                feedback.maintainPlayerStatus(
                    engine,
                    HUD_KEY,
                    HUD_ICON,
                    I18n[I18n.Categories.MOD, "ui.crystal.hex_flux.vent_dr.title"],
                    I18n.t(I18n.Categories.MOD, "ui.crystal.hex_flux.vent_dr.desc", "pct" to unsignedPercentOf(dr)),
                    negative = false,
                )
            }
        } else {
            stats.hullDamageTakenMult.unmodifyMult(VENT_DR_MOD_ID)
            stats.armorDamageTakenMult.unmodifyMult(VENT_DR_MOD_ID)
            stats.shieldDamageTakenMult.unmodifyMult(VENT_DR_MOD_ID)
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
        val fluxReduction = DifficultyTuningImpl.valueFor(WEAPON_FLUX_REDUCTION, isPlayer).coerceIn(0f, 0.90f)
        val ventBonus = DifficultyTuningImpl.valueFor(VENT_RATE_BONUS, isPlayer)
        val empResist = DifficultyTuningImpl.valueFor(EMP_RESIST, isPlayer).coerceIn(0f, 0.95f)
        val ventDr = DifficultyTuningImpl.valueFor(VENT_DAMAGE_REDUCTION, isPlayer).coerceIn(0f, 0.90f)

        tooltip.hullmodCard(width, THEME, spec?.displayName) {
            para("ui.hullmod.crystal_hex_flux.desc")
            heading("ui.hullmod.export.section.effect")
            table {
                row(
                    "ui.hullmod.crystal_hex_flux.row.weapon_flux.label",
                    "ui.hullmod.crystal_hex_flux.row.weapon_flux.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", signedPercentOf(-fluxReduction)),
                )
                row(
                    "ui.hullmod.crystal_hex_flux.row.vent.label",
                    "ui.hullmod.crystal_hex_flux.row.vent.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", signedPercentOf(ventBonus)),
                )
                row(
                    "ui.hullmod.crystal_hex_flux.row.emp.label",
                    "ui.hullmod.crystal_hex_flux.row.emp.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", unsignedPercentOf(empResist)),
                )
                row(
                    "ui.hullmod.crystal_hex_flux.row.vent_dr.label",
                    "ui.hullmod.crystal_hex_flux.row.vent_dr.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("pct", unsignedPercentOf(ventDr)),
                )
            }
            para(
                "ui.hullmod.crystal_hex_flux.line.overload_vent",
                hl("强制排辐", HullmodTone.HIGHLIGHT),
            )
            spacer(6f)
            para("ui.hullmod.export.difficulty_note", hl("难度系数", HullmodTone.DEFAULT))
        }
    }

    override fun getBorderColor(): Color = THEME.borderColor

    override fun getNameColor(): Color = THEME.nameColor
}
