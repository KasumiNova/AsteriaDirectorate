package cn.kasuminova.astd.combat.shipsystems.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipIds
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipMath
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipVisualBridge
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.crystal.CrystalShipRenderer
import cn.kasuminova.astd.renderer.projectile.driver.ProjectileVfxDriverPlugin
import cn.kasuminova.astd.renderer.shader.crystal.PrismFocusReticleShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CollisionClass
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipCommand
import com.fs.starfarer.api.combat.ShipSystemAIScript
import com.fs.starfarer.api.combat.ShipSystemAPI
import com.fs.starfarer.api.combat.ShipwideAIFlags
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.combat.listeners.AdvanceableListener
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript
import com.fs.starfarer.api.loading.BeamWeaponSpecAPI
import com.fs.starfarer.api.loading.WeaponGroupSpec
import com.fs.starfarer.api.loading.WeaponGroupType
import com.fs.starfarer.api.plugins.ShipSystemStatsScript
import com.fs.starfarer.api.util.IntervalUtil
import com.fs.starfarer.api.util.Misc
import org.lazywizard.lazylib.MathUtils
import org.lazywizard.lazylib.VectorUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.IdentityHashMap
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class CrystalPrismRefractionStats : BaseShipSystemScript() {

    private var cycleActive: Boolean = false
    private var previousJitterShields: Boolean? = null
    private var lastDamagePct: Int = 50

    override fun isUsable(system: ShipSystemAPI, ship: ShipAPI): Boolean {
        val engine = Global.getCombatEngine() ?: return false
        return resolveValidTarget(engine, ship, ship.shipTarget) != null
    }

    override fun getInfoText(system: ShipSystemAPI, ship: ShipAPI): String? {
        if (system.state != ShipSystemAPI.SystemState.IDLE) return null
        val target = ship.shipTarget
        if (target == null || target === ship || target.owner == ship.owner || !target.isAlive || target.isHulk) {
            return I18n[I18n.Categories.MOD, "system.crystal_prism_refraction.info.no_target"]
        }
        val maxRange = effectiveLockRange(ship)
        if (MathUtils.getDistance(ship, target) > maxRange) {
            return I18n[I18n.Categories.MOD, "system.crystal_prism_refraction.info.out_of_range"]
        }
        return I18n[I18n.Categories.MOD, "system.crystal_prism_refraction.info.ready"]
    }

    override fun apply(
        stats: MutableShipStatsAPI,
        id: String,
        state: ShipSystemStatsScript.State,
        effectLevel: Float,
    ) {
        val ship = stats.entity as? ShipAPI ?: return
        val engine = Global.getCombatEngine() ?: return
        if (ship.isHulk || !ship.isAlive) {
            unapply(stats, id)
            return
        }

        val level = effectLevel.coerceIn(0f, 1f)
        if (level <= 0.001f) {
            unapply(stats, id)
            return
        }

        val isPlayer = ship.owner == 0
        val damageRatio = DifficultyTuningImpl.valueFor(REPLICA_DAMAGE_RATIO, isPlayer)
        lastDamagePct = (damageRatio * 100f).roundToInt()

        val visual = CrystalShipVisualBridge.ensureTracked(engine, ship)
        visual.systemLevel = level
        val precipitate = visual.stanceBlend > 0.5f

        if (previousJitterShields == null) {
            previousJitterShields = ship.isJitterShields
        }
        ship.isJitterShields = false
        val jitterColor = if (precipitate) JITTER_PRECIPITATE else JITTER_CONDENSED
        val jitterUnder = if (precipitate) JITTER_UNDER_PRECIPITATE else JITTER_UNDER_CONDENSED
        ship.setJitter(this, jitterColor, 0.45f * level, 3, 0f, 2f + 2.5f * level)
        ship.setJitterUnder(this, jitterUnder, 0.72f * level, 14, 0f, 4f + 5f * level)

        if (engine.isPaused) return

        val processor = processorOf(ship, engine)
        if (!cycleActive) {
            cycleActive = true
            val locked = resolveValidTarget(engine, ship, ship.shipTarget)
                ?: findFallbackEnemy(engine, ship)
            if (locked != null) {
                processor.openPortals(locked, precipitate)
            }
        }
        processor.setWindowActive(level, precipitate)
        scanFiredProjectiles(engine, ship, processor)
    }

    override fun unapply(stats: MutableShipStatsAPI, id: String) {
        val ship = stats.entity as? ShipAPI
        val engine = Global.getCombatEngine()
        if (ship != null) {
            previousJitterShields?.let {
                ship.isJitterShields = it
                previousJitterShields = null
            }
            if (engine != null && ship.isAlive && !ship.isHulk && engine.isEntityInPlay(ship)) {
                CrystalShipVisualBridge.ensureTracked(engine, ship).systemLevel = 0f
            }
            (ship.customData[PROCESSOR_KEY] as? PrismRefractionProcessor)?.closePortals()
        }
        cycleActive = false
    }

    override fun getStatusData(
        index: Int,
        state: ShipSystemStatsScript.State,
        effectLevel: Float,
    ): ShipSystemStatsScript.StatusData? = when (index) {
        0 -> ShipSystemStatsScript.StatusData(
            I18n.t(
                I18n.Categories.MOD,
                "system.crystal_prism_refraction.status.active",
                "dmg" to lastDamagePct,
                "flux" to (REPLICA_FLUX_RATIO * 100f).roundToInt(),
            ),
            false,
        )
        else -> null
    }

    private fun scanFiredProjectiles(
        engine: CombatEngineAPI,
        ship: ShipAPI,
        processor: PrismRefractionProcessor,
    ) {
        if (!processor.hasActivePortals) return
        for (proj in engine.projectiles) {
            if (proj.source !== ship) continue
            if (proj.customData[SCAN_MARK_KEY] == true) continue
            proj.setCustomData(SCAN_MARK_KEY, true)
            if (proj is MissileAPI) continue
            if (proj.elapsed > SCAN_AGE_TOLERANCE) continue

            val weapon = proj.weapon ?: continue
            if (weapon.ship !== ship || !isReplicableProjectileWeapon(weapon)) continue
            val weaponId = weapon.spec?.weaponId ?: continue

            val speed = max(proj.velocity.length(), proj.moveSpeed).coerceAtLeast(300f)
            spawnMuzzleRefractionFlash(engine, Vector2f(proj.location), proj.facing)
            processor.enqueueProjectile(
                ProjectileReplicaOrder(
                    weapon = weapon,
                    weaponId = weaponId,
                    damageAmount = proj.damageAmount,
                    empAmount = proj.empAmount,
                    fluxPerShot = weapon.fluxCostToFire,
                    speed = speed,
                    fallbackFacing = proj.facing,
                ),
            )
        }
    }

    private fun spawnMuzzleRefractionFlash(engine: CombatEngineAPI, point: Vector2f, facing: Float) {
        PooledCombatVfx.spawnSprite(
            engine = engine,
            key = CrystalShipRenderer.STAR_FLASH_POOL,
            x = point.x,
            y = point.y,
            velX = 0f,
            velY = 0f,
            facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(facing),
            turnRateDeg = 90f,
            scaleX = 22f,
            scaleY = 22f,
            color = Color(CrystalPalette.CHILL_MAIN.red, CrystalPalette.CHILL_MAIN.green, CrystalPalette.CHILL_MAIN.blue, 210),
            emissiveColor = Color(CrystalPalette.CHILL_CORE.red, CrystalPalette.CHILL_CORE.green, CrystalPalette.CHILL_CORE.blue, 175),
            fadeIn = 0.015f,
            full = 0.04f,
            fadeOut = 0.14f,
        )
    }

    private fun processorOf(ship: ShipAPI, engine: CombatEngineAPI): PrismRefractionProcessor {
        val existing = ship.customData[PROCESSOR_KEY] as? PrismRefractionProcessor
        if (existing != null) return existing
        val created = PrismRefractionProcessor(ship, engine)
        ship.setCustomData(PROCESSOR_KEY, created)
        ship.addListener(created)
        return created
    }

    private class PrismPortal(
        val id: String,
        val position: Vector2f,
        var facingDeg: Float,
    )

    private class ProjectileReplicaOrder(
        val weapon: WeaponAPI,
        val weaponId: String,
        val damageAmount: Float,
        val empAmount: Float,
        val fluxPerShot: Float,
        val speed: Float,
        val fallbackFacing: Float,
    ) {
        var portalIndex: Int = 0
        var elapsed: Float = 0f
    }

    // 通过原版 FXDrone 挂载同规格隐蔽槽位光束武器，完整复用任意原版/本模组/第三方模组光束的渲染与脚本效果。
    private class BeamEmitterSlot(
        val portal: PrismPortal,
        val spawnDelay: Float,
        var drone: ShipAPI? = null,
        var droneWeapon: WeaponAPI? = null,
        var baseFluxPerSec: Float = 0f,
        var retiring: Boolean = false,
        var retireElapsed: Float = 0f,
    )

    private class BeamMirrorTrack(
        val sourceWeapon: WeaponAPI,
        val weaponId: String,
        portals: List<PrismPortal>,
    ) {
        var fireElapsed: Float = 0f
        var sourceActive: Boolean = true
        val slots: List<BeamEmitterSlot> = portals.mapIndexed { idx, portal ->
            BeamEmitterSlot(portal = portal, spawnDelay = replicaDelayFor(idx))
        }
    }

    private class PrismRefractionProcessor(
        private val ship: ShipAPI,
        private val engine: CombatEngineAPI,
    ) : AdvanceableListener {

        private val portals = ArrayList<PrismPortal>(PORTAL_COUNT)
        private val pendingProjectiles = ArrayList<ProjectileReplicaOrder>()
        private val activeBeamTracks = IdentityHashMap<WeaponAPI, BeamMirrorTrack>()
        private val retiringEmitters = ArrayList<BeamEmitterSlot>()

        private var trackedTarget: ShipAPI? = null
        private var windowActive: Boolean = false
        private var windowLevel: Float = 0f
        private var precipitate: Boolean = false
        private var serial: Int = 0
        private var lastPortalSnapshot: List<PrismPortal> = emptyList()

        val hasActivePortals: Boolean
            get() = windowActive && portals.isNotEmpty()

        fun openPortals(target: ShipAPI, isPrecipitate: Boolean) {
            retireActiveBeamTracks()
            portals.clear()
            trackedTarget = target
            precipitate = isPrecipitate

            val jitters = FloatArray(PORTAL_COUNT) { Random.nextFloat() * 2f - 1f }
            val positions = CrystalShipMath.computePrismPortalPositions(
                shipX = ship.location.x,
                shipY = ship.location.y,
                shipRadius = ship.collisionRadius,
                targetX = target.location.x,
                targetY = target.location.y,
                targetRadius = target.collisionRadius,
                count = PORTAL_COUNT,
                jitterSamples = jitters,
            )

            val coreAstd = if (isPrecipitate) CrystalPalette.ENTROPY_CORE_ASTD else CrystalPalette.CHILL_CORE_ASTD
            val fringeAstd = if (isPrecipitate) CrystalPalette.ENTROPY_MAIN_ASTD else CrystalPalette.CHILL_MAIN_ASTD
            val coreCol = if (isPrecipitate) CrystalPalette.ENTROPY_CORE else CrystalPalette.CHILL_CORE
            val fringeCol = if (isPrecipitate) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN

            for (i in positions.indices) {
                val p = Vector2f(positions[i].x, positions[i].y)
                val facing = VectorUtils.getAngle(p, target.location)
                val portal = PrismPortal("astd_prism_portal:${ship.id}:${++serial}:$i", p, facing)
                portals += portal

                CrystalVfxPrimitives.spawnHexStarFlare(
                    engine = engine,
                    center = Vector2f(p),
                    baseAngleDeg = facing,
                    lengthStart = 38f,
                    lengthEnd = 86f,
                    width = 8f,
                    duration = 0.36f,
                    coreColor = coreAstd,
                    fringeColor = fringeAstd,
                    coreDiscSize = 26f,
                    glowPower = 0.30f,
                )
                CrystalVfxPrimitives.spawnDistortion(
                    engine = engine,
                    center = Vector2f(p),
                    sizeIn = 18f,
                    sizeFull = 52f,
                    sizeOut = 74f,
                    powerIn = 0.38f,
                    powerFull = 0.52f,
                    powerOut = 0f,
                    fadeIn = 0.06f,
                    full = 0.12f,
                    fadeOut = 0.24f,
                )
                CrystalVfxPrimitives.spawnMixedShardBurst(
                    engine = engine,
                    center = Vector2f(p),
                    count = 6,
                    speedMin = 40f,
                    speedMax = 125f,
                    sizeMin = 4f,
                    sizeMax = 7.5f,
                    coreColor = coreCol,
                    fringeColor = fringeCol,
                    durationFullLo = 0.10f,
                    durationFullHi = 0.20f,
                    fadeOut = 0.24f,
                )
            }
            lastPortalSnapshot = portals.toList()
        }

        fun setWindowActive(level: Float, isPrecipitate: Boolean) {
            windowActive = true
            windowLevel = level
            precipitate = isPrecipitate
        }

        fun closePortals() {
            if (windowActive && portals.isNotEmpty()) {
                val coreCol = if (precipitate) CrystalPalette.ENTROPY_CORE else CrystalPalette.CHILL_CORE
                val fringeCol = if (precipitate) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN
                for (portal in portals) {
                    CrystalVfxPrimitives.spawnMixedShardBurst(
                        engine = engine,
                        center = Vector2f(portal.position),
                        count = 5,
                        speedMin = 35f,
                        speedMax = 110f,
                        sizeMin = 3.5f,
                        sizeMax = 6.5f,
                        coreColor = coreCol,
                        fringeColor = fringeCol,
                        durationFullLo = 0.08f,
                        durationFullHi = 0.16f,
                        fadeOut = 0.20f,
                    )
                }
            }
            windowActive = false
            windowLevel = 0f
            retireActiveBeamTracks()
            portals.clear()
        }

        fun enqueueProjectile(order: ProjectileReplicaOrder) {
            pendingProjectiles += order
        }

        override fun advance(amount: Float) {
            if (!engine.isEntityInPlay(ship) || ship.isHulk || !ship.isAlive) {
                pendingProjectiles.clear()
                windowActive = false
                windowLevel = 0f
                destroyAllBeamEmittersImmediately()
                portals.clear()
                lastPortalSnapshot = emptyList()
                ship.removeCustomData(PROCESSOR_KEY)
                ship.removeListener(this)
                return
            }
            if (engine.isPaused || amount <= 0f) return

            val damageRatio = DifficultyTuningImpl.valueFor(REPLICA_DAMAGE_RATIO, ship.owner == 0)
            val currentTarget = resolveActiveTarget()

            if (windowActive && portals.isNotEmpty()) {
                renderPortals(currentTarget)
                advanceActiveBeamTracks(amount, currentTarget, damageRatio)
            } else if (activeBeamTracks.isNotEmpty()) {
                retireActiveBeamTracks()
            }

            advanceRetiringEmitters(amount, currentTarget)
            advanceProjectileQueue(amount, damageRatio)
        }

        private fun resolveActiveTarget(): ShipAPI? {
            val cur = trackedTarget
            if (cur != null && cur.isAlive && !cur.isHulk && engine.isEntityInPlay(cur) && cur.owner != ship.owner) {
                return cur
            }
            val next = resolveValidTarget(engine, ship, ship.shipTarget) ?: findFallbackEnemy(engine, ship)
            trackedTarget = next
            return next
        }

        private fun renderPortals(target: ShipAPI?) {
            val coreCol = if (precipitate) CrystalPalette.ENTROPY_CORE else CrystalPalette.CHILL_CORE
            val accentCol = if (precipitate) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN
            for (portal in portals) {
                if (target != null) {
                    portal.facingDeg = VectorUtils.getAngle(portal.position, target.location)
                }
                PrismFocusReticleShader.upsert(
                    engine = engine,
                    instanceId = portal.id,
                    center = portal.position,
                    facingDeg = portal.facingDeg,
                    radius = PORTAL_RETICLE_RADIUS,
                    chargeLevel = (0.45f + 0.55f * windowLevel).coerceIn(0f, 1f),
                    alphaMult = (0.88f * windowLevel.coerceAtLeast(0.25f)).coerceIn(0f, 1f),
                    aspectFlat = 2.0f,
                    coreColor = coreCol,
                    accentColor = accentCol,
                )
            }
        }

        private fun advanceProjectileQueue(amount: Float, damageRatio: Float) {
            if (pendingProjectiles.isEmpty()) return
            val activePortals = if (portals.isNotEmpty()) portals else lastPortalSnapshot
            if (activePortals.isEmpty()) {
                pendingProjectiles.clear()
                return
            }

            val target = resolveActiveTarget()
            val it = pendingProjectiles.iterator()
            while (it.hasNext()) {
                val order = it.next()
                order.elapsed += amount
                while (order.portalIndex < activePortals.size &&
                    order.elapsed >= replicaDelayFor(order.portalIndex)
                ) {
                    val portal = activePortals[order.portalIndex]
                    spawnReplicatedProjectile(order, portal, target, damageRatio)
                    order.portalIndex++
                }
                if (order.portalIndex >= activePortals.size) {
                    it.remove()
                }
            }
        }

        private fun spawnReplicatedProjectile(
            order: ProjectileReplicaOrder,
            portal: PrismPortal,
            target: ShipAPI?,
            damageRatio: Float,
        ) {
            val weaponSpec = Global.getSettings().getWeaponSpec(order.weaponId)
            if (weaponSpec?.projectileSpec == null || !ship.allWeapons.contains(order.weapon) || order.weapon.isDisabled) {
                order.portalIndex = PORTAL_COUNT
                return
            }

            val aimFacing = computeAimFacing(portal, target, order.speed, order.fallbackFacing)
            val spawned = engine.spawnProjectile(
                ship,
                order.weapon,
                order.weaponId,
                Vector2f(portal.position),
                aimFacing,
                Vector2f(),
            )
            if (spawned is DamagingProjectileAPI) {
                spawned.damageAmount = CrystalShipMath.prismReplicaDamage(order.damageAmount, damageRatio)
                if (order.empAmount > 0f) {
                    spawned.damage.fluxComponent = CrystalShipMath.prismReplicaDamage(order.empAmount, damageRatio)
                }
                spawned.setCustomData(SCAN_MARK_KEY, true)
                ProjectileVfxDriverPlugin.track(engine, spawned, spawned.projectileSpecId)
            } else {
                log.warn("[ASTD] 棱镜分光 spawnProjectile 未产出伤害弹体（weaponId=${order.weaponId}, ship=${ship.id}）")
            }

            val fluxCost = CrystalShipMath.prismReplicaFlux(order.fluxPerShot, REPLICA_FLUX_RATIO)
            if (fluxCost > 0f) {
                ship.fluxTracker.increaseFlux(fluxCost, false)
            }

            val coreAstd = if (precipitate) CrystalPalette.ENTROPY_CORE_ASTD else CrystalPalette.CHILL_CORE_ASTD
            val fringeAstd = if (precipitate) CrystalPalette.ENTROPY_MAIN_ASTD else CrystalPalette.CHILL_MAIN_ASTD
            CrystalVfxPrimitives.spawnHexStarFlare(
                engine = engine,
                center = Vector2f(portal.position),
                baseAngleDeg = aimFacing,
                lengthStart = 24f,
                lengthEnd = 52f,
                width = 5.5f,
                duration = 0.22f,
                coreColor = coreAstd,
                fringeColor = fringeAstd,
                coreDiscSize = 18f,
                glowPower = 0.24f,
            )
        }

        private fun advanceActiveBeamTracks(amount: Float, target: ShipAPI?, damageRatio: Float) {
            val firingWeapons = HashSet<WeaponAPI>()
            for (weapon in ship.allWeapons) {
                if (!isReplicableBeamWeapon(weapon) || weapon.isDisabled) continue
                val engaged = weapon.isFiring || weapon.chargeLevel > 0.01f ||
                    (weapon.beams?.any { it.brightness > 0.02f } == true)
                if (!engaged) continue

                val weaponId = weapon.spec?.weaponId ?: continue
                firingWeapons += weapon
                val track = activeBeamTracks.getOrPut(weapon) {
                    BeamMirrorTrack(weapon, weaponId, portals)
                }
                track.sourceActive = true
                track.fireElapsed += amount

                val baseFluxPerSec = resolveBeamFluxPerSecond(weapon)
                for (slot in track.slots) {
                    if (track.fireElapsed < slot.spawnDelay) continue
                    if (slot.drone == null) {
                        spawnBeamEmitterDrone(slot, weapon, weaponId, target, damageRatio)
                    }
                    val drone = slot.drone ?: continue
                    val droneWeapon = slot.droneWeapon ?: continue
                    slot.baseFluxPerSec = baseFluxPerSec
                    syncEmitterDamageMult(drone, damageRatio)
                    val aimPoint = syncEmitterPose(drone, droneWeapon, slot.portal, target)
                    if (weapon.isFiring) {
                        drone.giveCommand(ShipCommand.FIRE, aimPoint, 0)
                    }
                    applyReplicaBeamFlux(droneWeapon, baseFluxPerSec, amount)
                }
            }

            val it = activeBeamTracks.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (entry.key !in firingWeapons) {
                    retireTrackSlots(entry.value)
                    it.remove()
                }
            }
        }

        private fun spawnBeamEmitterDrone(
            slot: BeamEmitterSlot,
            sourceWeapon: WeaponAPI,
            weaponId: String,
            target: ShipAPI?,
            damageRatio: Float,
        ) {
            val hullSpec = try {
                Global.getSettings().getHullSpec(CrystalShipIds.HULL_PRISM_EMITTER)
            } catch (t: Throwable) {
                log.warn("[ASTD] 棱镜分光读取隐形发射体船体规格失败（${CrystalShipIds.HULL_PRISM_EMITTER}）", t)
                return
            }
            val variant = Global.getSettings().createEmptyVariant(CrystalShipIds.HULL_PRISM_EMITTER, hullSpec)
            variant.addWeapon(EMITTER_SLOT_ID, weaponId)
            val group = WeaponGroupSpec(WeaponGroupType.LINKED)
            group.addSlot(EMITTER_SLOT_ID)
            variant.addWeaponGroup(group)

            val drone = engine.createFXDrone(variant)
            drone.layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER
            drone.owner = ship.owner
            drone.isDrone = true
            drone.collisionClass = CollisionClass.NONE
            drone.extraAlphaMult = 0f
            drone.aiFlags.setFlag(ShipwideAIFlags.AIFlags.DRONE_MOTHERSHIP, 100_000f, ship)

            copyBeamCombatStats(drone, damageRatio)

            val droneWeapon = drone.allWeapons.firstOrNull()
            if (droneWeapon != null) {
                configureEmitterWeaponSpec(droneWeapon, sourceWeapon)
            }

            val aimFacing = if (target != null) {
                VectorUtils.getAngle(slot.portal.position, target.location)
            } else {
                slot.portal.facingDeg
            }
            drone.location.set(slot.portal.position)
            drone.facing = aimFacing
            drone.velocity.set(0f, 0f)
            drone.angularVelocity = 0f
            droneWeapon?.setFacing(aimFacing)
            drone.giveCommand(ShipCommand.SELECT_GROUP, null, 0)
            engine.addEntity(drone)

            slot.drone = drone
            slot.droneWeapon = droneWeapon
        }

        private fun copyBeamCombatStats(drone: ShipAPI, damageRatio: Float) {
            val src = ship.mutableStats
            val dst = drone.mutableStats
            dst.hullDamageTakenMult.modifyMult(EMITTER_MOD_ID, 0f)
            dst.energyWeaponFluxCostMod.modifyMult(EMITTER_MOD_ID, 0f)
            dst.ballisticWeaponFluxCostMod.modifyMult(EMITTER_MOD_ID, 0f)
            dst.beamWeaponFluxCostMult.modifyMult(EMITTER_MOD_ID, 0f)

            dst.energyWeaponRangeBonus.applyMods(src.energyWeaponRangeBonus)
            dst.ballisticWeaponRangeBonus.applyMods(src.ballisticWeaponRangeBonus)
            dst.beamWeaponRangeBonus.applyMods(src.beamWeaponRangeBonus)
            dst.sightRadiusMod.applyMods(src.sightRadiusMod)

            dst.energyWeaponDamageMult.applyMods(src.energyWeaponDamageMult)
            dst.ballisticWeaponDamageMult.applyMods(src.ballisticWeaponDamageMult)
            dst.beamWeaponDamageMult.applyMods(src.beamWeaponDamageMult)
            dst.hitStrengthBonus.applyMods(src.hitStrengthBonus)
            dst.damageToCapital.applyMods(src.damageToCapital)
            dst.damageToCruisers.applyMods(src.damageToCruisers)
            dst.damageToDestroyers.applyMods(src.damageToDestroyers)
            dst.damageToFrigates.applyMods(src.damageToFrigates)
            dst.damageToFighters.applyMods(src.damageToFighters)
            dst.damageToMissiles.applyMods(src.damageToMissiles)
            dst.damageToTargetShieldsMult.applyMods(src.damageToTargetShieldsMult)
            dst.damageToTargetHullMult.applyMods(src.damageToTargetHullMult)
            dst.damageToTargetWeaponsMult.applyMods(src.damageToTargetWeaponsMult)
            dst.damageToTargetEnginesMult.applyMods(src.damageToTargetEnginesMult)

            syncEmitterDamageMult(drone, damageRatio)
        }

        private fun syncEmitterDamageMult(drone: ShipAPI, damageRatio: Float) {
            val clamped = damageRatio.coerceAtLeast(0f)
            drone.mutableStats.beamWeaponDamageMult.modifyMult(EMITTER_DAMAGE_MOD_ID, clamped)
        }

        private fun configureEmitterWeaponSpec(droneWeapon: WeaponAPI, sourceWeapon: WeaponAPI) {
            droneWeapon.ensureClonedSpec()
            val spec = droneWeapon.spec ?: return
            val hiddenOffsets = spec.hiddenFireOffsets
            val hiddenAngles = spec.hiddenAngleOffsets
            if (hiddenOffsets.isEmpty()) {
                val refAngles = if (sourceWeapon.slot?.isHardpoint == true) {
                    spec.hardpointAngleOffsets
                } else {
                    spec.turretAngleOffsets
                }
                val barrelCount = max(1, refAngles.size)
                for (i in 0 until barrelCount) {
                    hiddenOffsets.add(Vector2f(0f, 0f))
                    hiddenAngles.add(if (i < refAngles.size) refAngles[i] else 0f)
                }
            }
            while (hiddenAngles.size < hiddenOffsets.size) {
                hiddenAngles.add(0f)
            }
        }

        private fun syncEmitterPose(
            drone: ShipAPI,
            droneWeapon: WeaponAPI,
            portal: PrismPortal,
            target: ShipAPI?,
        ): Vector2f {
            val aimFacing = if (target != null) {
                VectorUtils.getAngle(portal.position, target.location)
            } else {
                portal.facingDeg
            }
            portal.facingDeg = aimFacing
            val aimPoint = if (target != null) {
                Vector2f(target.location)
            } else {
                val rad = Math.toRadians(aimFacing.toDouble())
                Vector2f(portal.position.x + cos(rad).toFloat() * 1000f, portal.position.y + sin(rad).toFloat() * 1000f)
            }
            drone.owner = ship.owner
            drone.location.set(portal.position)
            drone.facing = aimFacing
            drone.velocity.set(0f, 0f)
            drone.angularVelocity = 0f
            drone.mouseTarget.set(aimPoint)
            droneWeapon.setFacing(aimFacing)
            droneWeapon.setKeepBeamTargetWhileChargingDown(true)
            droneWeapon.updateBeamFromPoints()
            return aimPoint
        }

        private fun applyReplicaBeamFlux(droneWeapon: WeaponAPI, baseFluxPerSec: Float, amount: Float) {
            if (baseFluxPerSec <= 0f) return
            val activeBrightness = droneWeapon.beams?.maxOfOrNull { it.brightness } ?: 0f
            if (activeBrightness <= 0.02f) return
            val replicaFlux = CrystalShipMath.prismReplicaFlux(baseFluxPerSec, REPLICA_FLUX_RATIO) *
                activeBrightness.coerceIn(0f, 1f) * amount
            if (replicaFlux > 0f) {
                ship.fluxTracker.increaseFlux(replicaFlux, false)
            }
        }

        private fun advanceRetiringEmitters(amount: Float, target: ShipAPI?) {
            if (retiringEmitters.isEmpty()) return
            val it = retiringEmitters.iterator()
            while (it.hasNext()) {
                val slot = it.next()
                val drone = slot.drone
                val droneWeapon = slot.droneWeapon
                if (drone == null || !engine.isEntityInPlay(drone)) {
                    slot.drone = null
                    slot.droneWeapon = null
                    it.remove()
                    continue
                }
                slot.retireElapsed += amount
                if (droneWeapon != null) {
                    syncEmitterPose(drone, droneWeapon, slot.portal, target)
                    applyReplicaBeamFlux(droneWeapon, slot.baseFluxPerSec, amount)
                }
                val stillShowingBeam = droneWeapon != null && (
                    droneWeapon.beams?.any { it.brightness > 0.02f } == true ||
                        (droneWeapon.isBurstBeam && droneWeapon.isInBurst)
                    )
                if (!stillShowingBeam || slot.retireElapsed >= EMITTER_RETIRE_MAX_SECONDS) {
                    engine.removeEntity(drone)
                    slot.drone = null
                    slot.droneWeapon = null
                    it.remove()
                }
            }
        }

        private fun retireActiveBeamTracks() {
            for (track in activeBeamTracks.values) {
                retireTrackSlots(track)
            }
            activeBeamTracks.clear()
        }

        private fun retireTrackSlots(track: BeamMirrorTrack) {
            track.sourceActive = false
            for (slot in track.slots) {
                val drone = slot.drone
                if (drone != null && !slot.retiring) {
                    slot.retiring = true
                    slot.retireElapsed = 0f
                    retiringEmitters += slot
                }
            }
        }

        private fun destroyAllBeamEmittersImmediately() {
            for (track in activeBeamTracks.values) {
                for (slot in track.slots) {
                    slot.drone?.let { engine.removeEntity(it) }
                    slot.drone = null
                    slot.droneWeapon = null
                }
            }
            activeBeamTracks.clear()
            for (slot in retiringEmitters) {
                slot.drone?.let { engine.removeEntity(it) }
                slot.drone = null
                slot.droneWeapon = null
            }
            retiringEmitters.clear()
        }

        private fun computeAimFacing(
            portal: PrismPortal,
            target: ShipAPI?,
            projSpeed: Float,
            fallbackFacing: Float,
        ): Float {
            if (target == null) return portal.facingDeg
            val dist = MathUtils.getDistance(portal.position, target.location)
            val leadTime = if (projSpeed > 1f) (dist / projSpeed).coerceIn(0f, 0.85f) else 0f
            val aimX = target.location.x + target.velocity.x * leadTime
            val aimY = target.location.y + target.velocity.y * leadTime
            val dx = aimX - portal.position.x
            val dy = aimY - portal.position.y
            return if (dx * dx + dy * dy > 1f) {
                Misc.getAngleInDegrees(Vector2f(dx, dy))
            } else {
                fallbackFacing
            }
        }

        private fun resolveBeamFluxPerSecond(weapon: WeaponAPI): Float {
            if (!weapon.isBurstBeam) {
                return weapon.fluxCostToFire.coerceAtLeast(0f)
            }
            val beamSpec = weapon.spec as? BeamWeaponSpecAPI
            val basePerSec = (beamSpec?.fluxPerSecond?.takeIf { it > 0f }
                ?: beamSpec?.energyPerSecond?.takeIf { it > 0f }
                ?: weapon.derivedStats?.fluxPerSecond
                ?: 0f).coerceAtLeast(0f)
            if (basePerSec <= 0f) return 0f

            val stats = ship.mutableStats
            val typeMult = when (weapon.type) {
                WeaponAPI.WeaponType.BALLISTIC -> stats.ballisticWeaponFluxCostMod.computeEffective(1f)
                WeaponAPI.WeaponType.MISSILE -> stats.missileWeaponFluxCostMod.computeEffective(1f)
                else -> stats.energyWeaponFluxCostMod.computeEffective(1f)
            }
            val beamMult = stats.beamWeaponFluxCostMult.modifiedValue
            return (basePerSec * typeMult * beamMult).coerceAtLeast(0f)
        }
    }

    companion object {
        private val log = Global.getLogger(CrystalPrismRefractionStats::class.java)

        const val PORTAL_COUNT = 3
        const val REPLICA_FLUX_RATIO = 0.25f
        val REPLICA_DAMAGE_RATIO = ScalingEntry(0.40f, 0.50f, 0.80f)

        private const val FIRST_REPLICA_DELAY = 0.14f
        private const val REPLICA_STAGGER = 0.07f
        private const val SCAN_AGE_TOLERANCE = 0.12f
        private const val PORTAL_RETICLE_RADIUS = 38f
        private const val MIN_LOCK_RANGE = 1200f
        private const val EMITTER_RETIRE_MAX_SECONDS = 1.6f

        private const val EMITTER_SLOT_ID = "WS0001"
        private const val EMITTER_MOD_ID = "astd_crystal_prism_emitter"
        private const val EMITTER_DAMAGE_MOD_ID = "astd_crystal_prism_emitter_damage"

        private const val SCAN_MARK_KEY = CrystalShipIds.DATA_PRISM_REFRACTION_SCANNED
        private const val PROCESSOR_KEY = "astd_crystal_prism_refraction_processor"

        private val JITTER_CONDENSED = Color(125, 228, 255, 60)
        private val JITTER_UNDER_CONDENSED = Color(72, 185, 255, 118)
        private val JITTER_PRECIPITATE = Color(182, 128, 255, 65)
        private val JITTER_UNDER_PRECIPITATE = Color(148, 92, 255, 126)

        private fun replicaDelayFor(portalIndex: Int): Float = FIRST_REPLICA_DELAY + portalIndex * REPLICA_STAGGER

        internal fun isReplicableProjectileWeapon(weapon: WeaponAPI): Boolean =
            !weapon.isDecorative && !weapon.isBeam && weapon.type != WeaponAPI.WeaponType.MISSILE && weapon.slot?.isSystemSlot != true

        internal fun isReplicableBeamWeapon(weapon: WeaponAPI): Boolean =
            !weapon.isDecorative && weapon.isBeam && weapon.type != WeaponAPI.WeaponType.MISSILE && weapon.slot?.isSystemSlot != true

        internal fun effectiveLockRange(ship: ShipAPI): Float {
            var maxWeaponRange = 0f
            for (w in ship.allWeapons) {
                if (w.isDecorative || w.type == WeaponAPI.WeaponType.MISSILE) continue
                if (w.range > maxWeaponRange) maxWeaponRange = w.range
            }
            val baseRange = max(MIN_LOCK_RANGE, maxWeaponRange * 1.15f)
            return ship.mutableStats.systemRangeBonus.computeEffective(baseRange)
        }

        internal fun resolveValidTarget(engine: CombatEngineAPI, ship: ShipAPI, candidate: ShipAPI?): ShipAPI? {
            if (candidate == null || candidate === ship || candidate.owner == ship.owner) return null
            if (!candidate.isAlive || candidate.isHulk || !engine.isEntityInPlay(candidate)) return null
            if (MathUtils.getDistance(ship, candidate) > effectiveLockRange(ship)) return null
            return candidate
        }

        internal fun findFallbackEnemy(engine: CombatEngineAPI, ship: ShipAPI): ShipAPI? {
            val maxRange = effectiveLockRange(ship)
            var best: ShipAPI? = null
            var bestDist = maxRange
            for (other in engine.ships) {
                if (other === ship || other.owner == ship.owner) continue
                if (!other.isAlive || other.isHulk || other.isFighter || !engine.isEntityInPlay(other)) continue
                val d = MathUtils.getDistance(ship, other)
                if (d <= bestDist) {
                    bestDist = d
                    best = other
                }
            }
            return best
        }
    }
}

class CrystalPrismRefractionAI : ShipSystemAIScript {

    private var ship: ShipAPI? = null
    private var system: ShipSystemAPI? = null
    private var engine: CombatEngineAPI? = null
    private val scanInterval = IntervalUtil(0.20f, 0.20f)
    private var fireMemory: Float = 0f

    override fun init(
        ship: ShipAPI,
        system: ShipSystemAPI,
        flags: ShipwideAIFlags,
        engine: CombatEngineAPI,
    ) {
        this.ship = ship
        this.system = system
        this.engine = engine
        scanInterval.forceIntervalElapsed()
    }

    override fun advance(
        amount: Float,
        missileDangerDir: Vector2f?,
        collisionDangerDir: Vector2f?,
        target: ShipAPI?,
    ) {
        val s = ship ?: return
        val sys = system ?: return
        val eng = engine ?: return
        if (eng.isPaused || s.isHulk || !s.isAlive || s.isPhased) return

        fireMemory = (fireMemory - amount).coerceAtLeast(0f)
        if (sys.isOn || sys.state != ShipSystemAPI.SystemState.IDLE || !sys.canBeActivated()) return
        if (s.fluxTracker.isOverloadedOrVenting || s.fluxTracker.fluxLevel >= 0.72f) return

        scanInterval.advance(amount)
        if (!scanInterval.intervalElapsed()) return

        val locked = CrystalPrismRefractionStats.resolveValidTarget(eng, s, target)
            ?: CrystalPrismRefractionStats.resolveValidTarget(eng, s, s.shipTarget)
            ?: return
        if (locked.isFighter) return

        if (hasActiveNonMissileWeapon(s)) {
            fireMemory = 0.50f
        }
        if (fireMemory <= 0f) return

        if (s.shipTarget !== locked) {
            s.shipTarget = locked
        }
        s.useSystem()
    }

    private fun hasActiveNonMissileWeapon(ship: ShipAPI): Boolean =
        ship.allWeapons.any { w ->
            (CrystalPrismRefractionStats.isReplicableProjectileWeapon(w) ||
                CrystalPrismRefractionStats.isReplicableBeamWeapon(w)) &&
                !w.isDisabled &&
                (!w.usesAmmo() || w.ammo > 0) &&
                (w.isFiring || w.chargeLevel > 0f)
        }
}
