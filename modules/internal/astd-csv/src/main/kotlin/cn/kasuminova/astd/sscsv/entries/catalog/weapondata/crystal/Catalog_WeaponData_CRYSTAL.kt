package cn.kasuminova.astd.sscsv.entries.catalog.weapondata.crystal

import cn.kasuminova.astd.sscsv.entries.AiHint
import cn.kasuminova.astd.sscsv.entries.WeaponDataEntry
import cn.kasuminova.astd.sscsv.entries.catalog.weapondata.weaponName
import cn.kasuminova.astd.sscsv.i18n.SsI18n
import cn.kasuminova.astd.sscsv.outputs.proj.MissileEngineSlot
import cn.kasuminova.astd.sscsv.outputs.proj.MissileEngineSlotStyleSpec
import cn.kasuminova.astd.sscsv.outputs.proj.MissileEngineSpec
import cn.kasuminova.astd.sscsv.outputs.proj.MissileProjSpec
import cn.kasuminova.astd.sscsv.outputs.proj.ProjectileProjSpec
import cn.kasuminova.astd.sscsv.outputs.proj.Rgba
import cn.kasuminova.astd.sscsv.outputs.proj.SsProjMissileOutputs
import cn.kasuminova.astd.sscsv.outputs.proj.SsProjProjectileOutputs
import cn.kasuminova.astd.sscsv.outputs.proj.Vec2
import cn.kasuminova.astd.sscsv.outputs.proj.Vec2i

private const val CRYSTAL_TECH = "寒曜晶群"
private const val CRYSTAL_GROUP = "astd_crystal"
private const val CRYSTAL_PRIVATE_TAGS = "no_drop, no_drop_salvage, no_sell"

object Wpn_astd_hy_cold_ray : WeaponDataEntry() {
    override val id: String = "astd_hy_cold_ray"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 18000
    override val range: Int = 600
    override val damagePerSecond: Int = 300
    override val damagePerShot: Int = 0
    override val turnRate: Int = 95
    override val ops: Int = 8
    override val type: String = "ENERGY"
    override val energyPerSecond: Int = 300
    override val chargeup: Double = 0.12
    override val chargedown: Double = 0.12
    override val beamSpeed: Int = 10000
    override val aiHints: Set<AiHint> = setOf(AiHint.PD)
    override val tags: String = "pd8, energy8, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val customAncillary: String = SsI18n.t("weapon.$id.tooltip.customAncillary")
    override val customAncillaryHL: String = SsI18n.t("weapon.$id.tooltip.customAncillaryHL")
    override val number: Int = 9301
}

object Wpn_astd_hy_ice_spike : WeaponDataEntry(), SsProjProjectileOutputs {
    override val id: String = "astd_hy_ice_spike"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 22000
    override val range: Int = 800
    override val damagePerShot: Int = 240
    override val turnRate: Int = 60
    override val ops: Int = 10
    override val type: String = "KINETIC"
    override val energyPerShot: Int = 400
    override val chargedown: Double = 1.5
    override val burstSize: Int = 1
    override val burstDelay: Double = 0.0
    override val projSpeed: Int = 1650
    override val tags: String = "kinetic10, energy10, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val customAncillary: String = SsI18n.t("weapon.$id.tooltip.customAncillary")
    override val customAncillaryHL: String = SsI18n.t("weapon.$id.tooltip.customAncillaryHL")
    override val number: Int = 9302

    override val projSpec: ProjectileProjSpec = ProjectileProjSpec.boxBolt(
        id = "astd_hy_ice_spike_shot",
        onFireEffect = "cn.kasuminova.astd.combat.effect.generic.ProjectileSpecOnFireDispatcher",
        onHitEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalIceSpikeOnHitEffect",
        fringeColor = Rgba(155, 115, 255, 255),
        coreColor = Rgba(190, 235, 255, 220),
        length = 46.0,
        width = 11.0,
        hitGlowRadius = 24.0,
    )
}

object Wpn_astd_hy_glacial_cutter : WeaponDataEntry() {
    override val id: String = "astd_hy_glacial_cutter"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 34000
    override val range: Int = 1000
    override val damagePerSecond: Int = 1067
    override val damagePerShot: Int = 0
    override val turnRate: Int = 35
    override val ops: Int = 16
    override val type: String = "ENERGY"
    override val energyPerSecond: Int = 1600
    override val chargeup: Double = 0.5
    override val chargedown: Double = 0.25
    override val burstSize: Double = 1.5
    override val burstDelay: Double = 3.75
    override val beamSpeed: Int = 10000
    override val tags: String = "beam16, energy16, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val customAncillary: String = SsI18n.t("weapon.$id.tooltip.customAncillary")
    override val customAncillaryHL: String = SsI18n.t("weapon.$id.tooltip.customAncillaryHL")
    override val number: Int = 9303
}

object Wpn_astd_hy_permafrost_dem : WeaponDataEntry(), SsProjMissileOutputs {
    override val id: String = "astd_hy_permafrost_dem"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 38000
    override val range: Int = 3000
    override val damagePerShot: Int = 8000
    override val turnRate: Int = 30
    override val ops: Int = 18
    override val ammo: Int = 4
    override val ammoPerSec: Double = 0.0333
    override val reloadSize: Int = 1
    override val type: String = "FRAGMENTATION"
    override val energyPerShot: Int = 2000
    override val chargedown: Double = 10.0
    override val burstSize: Int = 1
    override val burstDelay: Double = 0.0
    override val projSpeed: Int = 240
    override val flightTime: Double = 16.0
    override val projHitpoints: Int = 800
    override val aiHints: Set<AiHint> = setOf(AiHint.DO_NOT_AIM, AiHint.STRIKE)
    override val tags: String = "missile18, strike18, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val customAncillary: String = SsI18n.t("weapon.$id.tooltip.customAncillary")
    override val customAncillaryHL: String = SsI18n.t("weapon.$id.tooltip.customAncillaryHL")
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9304

    override val projSpec: MissileProjSpec = MissileProjSpec(
        id = "astd_hy_permafrost_dem_msl",
        missileType = "MISSILE",
        onFireEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalPermafrostDemOnFireEffect",
        sprite = "graphics/missiles/astd_hy_permafrost_dem_msl.png",
        glowSprite = "graphics/missiles/astd_hy_permafrost_dem_msl_glow.png",
        glowColor = Rgba(255, 255, 255, 255),
        size = Vec2i(16, 30),
        center = Vec2(8.0, 15.0),
        collisionRadius = 9,
        collisionClass = "MISSILE_NO_FF",
        explosionColor = Rgba(115, 228, 255, 190),
        explosionRadius = 60,
        armingTime = 0.3,
        flameoutTime = 1.5,
        noEngineGlowTime = 0.0,
        fadeTime = 0.25,
        engineSpec = MissileEngineSpec(turnAcc = 180, turnRate = 65, acc = 420, dec = 120),
        engineSlots = listOf(
            MissileEngineSlot(
                id = "ES1",
                loc = Vec2i(-14, 0),
                style = "CUSTOM",
                styleSpec = MissileEngineSlotStyleSpec(
                    mode = "QUAD_STRIP",
                    engineColor = Rgba(115, 228, 255, 255),
                    glowSizeMult = 2.4,
                    contrailDuration = 0.9,
                    contrailWidthMult = 1.0,
                    contrailWidthAddedFractionAtEnd = 2.2,
                    contrailMinSeg = 5,
                    contrailMaxSpeedMult = 0.5,
                    contrailAngularVelocityMult = 0.5,
                    contrailSpawnDistMult = 1.0,
                    contrailColor = Rgba(115, 228, 255, 85),
                    type = "GLOW",
                ),
                width = 8.0,
                length = 38.0,
                angle = 180.0,
            ),
        ),
        behaviorSpec = mapOf(
            "behavior" to "CUSTOM",
            "minDelayBeforeTriggering" to 0.5,
            "triggerDistance" to listOf(580, 640),
            "preferredMinFireDistance" to listOf(540, 620),
            "turnRateBoost" to 120,
            "targetingTime" to 0.55,
            "firingTime" to 1.0,
            "targetingLaserId" to "astd_hy_permafrost_dem_targeting",
            "targetingLaserFireOffset" to listOf(10, 0),
            "targetingLaserSweepAngles" to listOf(0, 0),
            "payloadWeaponId" to "astd_hy_permafrost_dem_payload",
            "targetingLaserRange" to 820,
            "targetingLaserArc" to 10,
            "bombPumped" to true,
            "fadeOutEngineWhenFiring" to false,
            "destroyMissleWhenDoneFiring" to true,
            "snapFacingToTargetIfCloseEnough" to false,
        ),
    )
}

object Wpn_astd_hy_permafrost_dem_targeting : WeaponDataEntry() {
    override val id: String = "astd_hy_permafrost_dem_targeting"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 0
    override val range: Int = 850
    override val damagePerSecond: Int = 0
    override val damagePerShot: Int = 0
    override val turnRate: Int = 30
    override val type: String = "ENERGY"
    override val beamSpeed: Int = 1000000
    override val aiHints: Set<AiHint> = setOf(AiHint.SYSTEM)
    override val tags: String = CRYSTAL_PRIVATE_TAGS
    override val tech: String = CRYSTAL_TECH
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9305
}

object Wpn_astd_hy_permafrost_dem_payload : WeaponDataEntry() {
    override val id: String = "astd_hy_permafrost_dem_payload"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 0
    override val range: Int = 900
    override val damagePerSecond: Int = 6000
    override val damagePerShot: Int = 0
    override val turnRate: Int = 30
    override val type: String = "FRAGMENTATION"
    override val chargeup: Double = 0.12
    override val chargedown: Double = 0.20
    override val burstSize: Int = 1
    override val burstDelay: Double = 0.0
    override val beamSpeed: Int = 1000000
    override val aiHints: Set<AiHint> = setOf(AiHint.SYSTEM, AiHint.DANGEROUS)
    override val tags: String = "fires_one_burst, $CRYSTAL_PRIVATE_TAGS"
    override val tech: String = CRYSTAL_TECH
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9306
}

object Wpn_astd_hy_shard_torrent : WeaponDataEntry(), SsProjProjectileOutputs {
    override val id: String = "astd_hy_shard_torrent"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 34000
    override val range: Int = 1000
    override val damagePerShot: Int = 100
    override val turnRate: Int = 45
    override val ops: Int = 16
    override val type: String = "KINETIC"
    override val energyPerShot: Int = 100
    override val chargeup: Double = 0.2
    override val chargedown: Double = 0.1
    override val burstSize: Int = 1
    override val burstDelay: Double = 0.0
    override val minSpread: Double = 1.5
    override val maxSpread: Double = 7.0
    override val spreadPerShot: Double = 1.0
    override val spreadDecayPerSec: Double = 8.0
    override val projSpeed: Int = 1550
    override val tags: String = "kinetic16, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val customAncillary: String = SsI18n.t("weapon.$id.tooltip.customAncillary")
    override val customAncillaryHL: String = SsI18n.t("weapon.$id.tooltip.customAncillaryHL")
    override val number: Int = 9307

    override val projSpec: ProjectileProjSpec = ProjectileProjSpec.boxBolt(
        id = "astd_hy_shard_torrent_shot",
        onFireEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalShardTorrentOnFireEffect",
        onHitEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalShardTorrentOnHitEffect",
        fringeColor = Rgba(115, 228, 255, 255),
        coreColor = Rgba(230, 248, 255, 220),
        length = 36.0,
        width = 9.0,
        hitGlowRadius = 20.0,
    )
}

object Wpn_astd_hy_negentropy_blast : WeaponDataEntry(), SsProjProjectileOutputs {
    override val id: String = "astd_hy_negentropy_blast"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 62000
    override val range: Int = 1200
    override val damagePerShot: Int = 1200
    override val turnRate: Int = 24
    override val ops: Int = 33
    override val ammo: Int = 4
    override val ammoPerSec: Double = 0.25
    override val reloadSize: Int = 1
    override val type: String = "ENERGY"
    override val energyPerShot: Int = 2000
    override val chargeup: Double = 1.0
    override val chargedown: Double = 0.5
    override val burstSize: Int = 1
    override val burstDelay: Double = 0.0
    override val projSpeed: Int = 1800
    override val tags: String = "energy33, LR, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val customAncillary: String = SsI18n.t("weapon.$id.tooltip.customAncillary")
    override val customAncillaryHL: String = SsI18n.t("weapon.$id.tooltip.customAncillaryHL")
    override val number: Int = 9308

    override val projSpec: ProjectileProjSpec = ProjectileProjSpec.boxBolt(
        id = "astd_hy_negentropy_blast_shot",
        onFireEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalNegentropyBlastOnFireEffect",
        onHitEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalNegentropyBlastOnHitEffect",
        fringeColor = Rgba(155, 115, 255, 255),
        coreColor = Rgba(190, 235, 255, 230),
        length = 68.0,
        width = 22.0,
        hitGlowRadius = 45.0,
    )
}

object Wpn_astd_hy_rift_ice_lance : WeaponDataEntry(), SsProjProjectileOutputs {
    override val id: String = "astd_hy_rift_ice_lance"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 72000
    override val range: Int = 1200
    override val damagePerShot: Int = 2000
    override val turnRate: Int = 20
    override val ops: Int = 35
    override val type: String = "KINETIC"
    override val energyPerShot: Int = 3500
    override val chargeup: Double = 1.5
    override val chargedown: Double = 6.5
    override val burstSize: Int = 1
    override val burstDelay: Double = 0.0
    override val projSpeed: Int = 2600
    override val aiHints: Set<AiHint> = setOf(AiHint.STRIKE)
    override val tags: String = "kinetic35, strike35, LR, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val customAncillary: String = SsI18n.t("weapon.$id.tooltip.customAncillary")
    override val customAncillaryHL: String = SsI18n.t("weapon.$id.tooltip.customAncillaryHL")
    override val number: Int = 9309

    override val projSpec: ProjectileProjSpec = ProjectileProjSpec.boxBolt(
        id = "astd_hy_rift_ice_lance_shot",
        onFireEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalRiftIceLanceOnFireEffect",
        onHitEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalRiftIceLanceOnHitEffect",
        fringeColor = Rgba(115, 228, 255, 255),
        coreColor = Rgba(230, 248, 255, 240),
        length = 185.0,
        width = 34.0,
        hitGlowRadius = 60.0,
    ).copy(passThroughMissiles = true, passThroughFighters = true)
}

object Wpn_astd_hy_eternal_collapse : WeaponDataEntry() {
    override val id: String = "astd_hy_eternal_collapse"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 72000
    override val range: Int = 1200
    override val damagePerSecond: Int = 1067
    override val damagePerShot: Int = 0
    override val turnRate: Int = 20
    override val ops: Int = 35
    override val type: String = "ENERGY"
    override val energyPerSecond: Int = 1867
    override val chargeup: Double = 1.0
    override val chargedown: Double = 0.5
    override val burstSize: Double = 3.0
    override val burstDelay: Double = 5.5
    override val beamSpeed: Int = 10000
    override val tags: String = "beam35, energy35, LR, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val number: Int = 9310
}

object Wpn_astd_hy_entropy_torpedo : WeaponDataEntry(), SsProjMissileOutputs {
    override val id: String = "astd_hy_entropy_torpedo"
    override val name: String = weaponName(id)
    override val tier: Int = 3
    override val baseValue: Int = 0
    override val range: Int = 1500
    override val damagePerShot: Int = 2000
    override val turnRate: Int = 10
    override val ops: Int = 0
    override val ammo: Int = 1
    override val ammoPerSec: Double = 0.0
    override val type: String = "ENERGY"
    override val energyPerShot: Int = 200
    override val chargedown: Double = 6.0
    override val burstSize: Int = 1
    override val burstDelay: Double = 0.0
    override val projSpeed: Int = 520
    override val flightTime: Double = 3.5
    override val projHitpoints: Int = 700
    override val aiHints: Set<AiHint> = setOf(AiHint.STRIKE, AiHint.DANGEROUS)
    override val tags: String = "missile12, strike12, $CRYSTAL_PRIVATE_TAGS"
    override val groupTag: String = CRYSTAL_GROUP
    override val tech: String = CRYSTAL_TECH
    override val primaryRoleStr: String = SsI18n.t("weapon.$id.primaryRoleStr")
    override val customPrimary: String = SsI18n.t("weapon.$id.tooltip.customPrimary")
    override val customPrimaryHL: String = SsI18n.t("weapon.$id.tooltip.customPrimaryHL")
    override val customAncillary: String = SsI18n.t("weapon.$id.tooltip.customAncillary")
    override val customAncillaryHL: String = SsI18n.t("weapon.$id.tooltip.customAncillaryHL")
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9311

    override val projSpec: MissileProjSpec = MissileProjSpec(
        id = "astd_hy_entropy_torpedo_shot",
        missileType = "ROCKET",
        onFireEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalEntropyTorpedoOnFireEffect",
        onHitEffect = "cn.kasuminova.astd.combat.effect.crystal.CrystalEntropyTorpedoOnHitEffect",
        sprite = "graphics/missiles/astd_hy_entropy_torpedo.png",
        size = Vec2i(16, 32),
        center = Vec2(8.0, 16.0),
        collisionRadius = 11,
        collisionClass = "MISSILE_NO_FF",
        explosionColor = Rgba(155, 115, 255, 210),
        explosionRadius = 110,
        armingTime = 0.25,
        flameoutTime = 0.6,
        noEngineGlowTime = 0.0,
        fadeTime = 0.25,
        engineSpec = MissileEngineSpec(turnAcc = 0, turnRate = 0, acc = 650, dec = 50),
        engineSlots = listOf(
            MissileEngineSlot(
                id = "ES1",
                loc = Vec2i(-15, 0),
                style = "CUSTOM",
                styleSpec = MissileEngineSlotStyleSpec(
                    mode = "QUAD_STRIP",
                    engineColor = Rgba(155, 115, 255, 255),
                    glowSizeMult = 2.6,
                    contrailDuration = 1.0,
                    contrailWidthMult = 1.2,
                    contrailWidthAddedFractionAtEnd = 2.4,
                    contrailMinSeg = 5,
                    contrailMaxSpeedMult = 0.4,
                    contrailAngularVelocityMult = 0.4,
                    contrailSpawnDistMult = 1.0,
                    contrailColor = Rgba(155, 115, 255, 95),
                    type = "GLOW",
                ),
                width = 9.0,
                length = 42.0,
                angle = 180.0,
            ),
        ),
    )
}

object Wpn_astd_hy_101_glow_deco : WeaponDataEntry() {
    override val id: String = "astd_hy_101_glow_deco"
    override val name: String = weaponName(id)
    override val tier: Int = 5
    override val baseValue: Int = 0
    override val range: Int = 0
    override val turnRate: Int = 0
    override val type: String = "OTHER"
    override val tags: String = CRYSTAL_PRIVATE_TAGS
    override val aiHints: Set<AiHint> = setOf(AiHint.SYSTEM)
    override val tech: String = CRYSTAL_TECH
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9351
}

object Wpn_astd_hy_101_crystal_deco : WeaponDataEntry() {
    override val id: String = "astd_hy_101_crystal_deco"
    override val name: String = weaponName(id)
    override val tier: Int = 5
    override val baseValue: Int = 0
    override val range: Int = 0
    override val turnRate: Int = 0
    override val type: String = "OTHER"
    override val tags: String = CRYSTAL_PRIVATE_TAGS
    override val aiHints: Set<AiHint> = setOf(AiHint.SYSTEM)
    override val tech: String = CRYSTAL_TECH
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9352
}

object Wpn_astd_hy_102_glow_deco : WeaponDataEntry() {
    override val id: String = "astd_hy_102_glow_deco"
    override val name: String = weaponName(id)
    override val tier: Int = 5
    override val baseValue: Int = 0
    override val range: Int = 0
    override val turnRate: Int = 0
    override val type: String = "OTHER"
    override val tags: String = CRYSTAL_PRIVATE_TAGS
    override val aiHints: Set<AiHint> = setOf(AiHint.SYSTEM)
    override val tech: String = CRYSTAL_TECH
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9353
}

object Wpn_astd_hy_102_crystal_deco : WeaponDataEntry() {
    override val id: String = "astd_hy_102_crystal_deco"
    override val name: String = weaponName(id)
    override val tier: Int = 5
    override val baseValue: Int = 0
    override val range: Int = 0
    override val turnRate: Int = 0
    override val type: String = "OTHER"
    override val tags: String = CRYSTAL_PRIVATE_TAGS
    override val aiHints: Set<AiHint> = setOf(AiHint.SYSTEM)
    override val tech: String = CRYSTAL_TECH
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9354
}

object Wpn_astd_hy_103_glow_deco : WeaponDataEntry() {
    override val id: String = "astd_hy_103_glow_deco"
    override val name: String = weaponName(id)
    override val tier: Int = 5
    override val baseValue: Int = 0
    override val range: Int = 0
    override val turnRate: Int = 0
    override val type: String = "OTHER"
    override val tags: String = CRYSTAL_PRIVATE_TAGS
    override val aiHints: Set<AiHint> = setOf(AiHint.SYSTEM)
    override val tech: String = CRYSTAL_TECH
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9355
}

object Wpn_astd_hy_103_crystal_deco : WeaponDataEntry() {
    override val id: String = "astd_hy_103_crystal_deco"
    override val name: String = weaponName(id)
    override val tier: Int = 5
    override val baseValue: Int = 0
    override val range: Int = 0
    override val turnRate: Int = 0
    override val type: String = "OTHER"
    override val tags: String = CRYSTAL_PRIVATE_TAGS
    override val aiHints: Set<AiHint> = setOf(AiHint.SYSTEM)
    override val tech: String = CRYSTAL_TECH
    override val noDpsInTooltip: Boolean = true
    override val number: Int = 9356
}
