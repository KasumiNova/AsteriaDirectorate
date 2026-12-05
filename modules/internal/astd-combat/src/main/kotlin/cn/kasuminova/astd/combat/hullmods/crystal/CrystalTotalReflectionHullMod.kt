package cn.kasuminova.astd.combat.hullmods.crystal

import cn.kasuminova.astd.combat.hullmods.base.unsignedPercentOf
import cn.kasuminova.astd.combat.shipsystems.crystal.CrystalLatticePhaseSubsystem
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.renderer.projectile.driver.ProjectileVfxDriverPlugin
import cn.kasuminova.astd.ui.dsl.HullmodThemes
import cn.kasuminova.astd.ui.dsl.HullmodTone
import cn.kasuminova.astd.ui.dsl.hl
import cn.kasuminova.astd.ui.dsl.hullmodCard
import cn.kasuminova.astd.ui.dsl.v
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseHullMod
import com.fs.starfarer.api.combat.BoundsAPI
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.listeners.AdvanceableListener
import com.fs.starfarer.api.loading.ProjectileSpawnType
import com.fs.starfarer.api.ui.TooltipMakerAPI
import com.fs.starfarer.api.util.Misc
import org.lazywizard.lazylib.CollisionUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.hypot
import kotlin.math.max
import kotlin.random.Random

class CrystalTotalReflectionHullMod : BaseHullMod() {

    companion object {
        const val BEAM_DAMAGE_REDUCTION = 0.50f
        const val PROJECTILE_REFLECT_CHANCE = 0.50f
        const val REFLECTED_SPEED_MULT = 2.0f

        private const val MAX_REFLECT_BOUNCES = 3
        private const val TARGET_SEARCH_RANGE = 2200f
        private const val SPAWN_SURFACE_OFFSET = 8f
        private const val DISTORTION_MIN_INTERVAL = 0.09f
        private const val SOUND_MIN_INTERVAL = 0.08f
        private const val REFLECT_SOUND_ID = "hit_shield_solid_energy"
        private const val ROLLED_SHIPS_KEY = "astd_crystal_reflection_rolled_ships"
        private const val REFLECT_COUNT_KEY = "astd_crystal_reflection_count"

        private val THEME = HullmodThemes.CRYSTAL
    }

    override fun applyEffectsBeforeShipCreation(hullSize: ShipAPI.HullSize, stats: MutableShipStatsAPI, id: String) {
        stats.beamDamageTakenMult.modifyMult(id, 1f - BEAM_DAMAGE_REDUCTION)
    }

    override fun applyEffectsAfterShipCreation(ship: ShipAPI, id: String) {
        CrystalLatticePhaseSubsystem.installIfAbsent(ship)
    }

    override fun advanceInCombat(ship: ShipAPI, amount: Float) {
        val engine = Global.getCombatEngine() ?: return
        if (ship.isHulk || !ship.isAlive) return
        CrystalLatticePhaseSubsystem.installIfAbsent(ship)
        if (!ship.hasListenerOfClass(TotalReflectionListener::class.java)) {
            ship.addListener(TotalReflectionListener(ship, engine))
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
        val beamDrPct = unsignedPercentOf(BEAM_DAMAGE_REDUCTION)
        val reflectPct = unsignedPercentOf(PROJECTILE_REFLECT_CHANCE)
        val speedPct = unsignedPercentOf(REFLECTED_SPEED_MULT)
        val phaseCharges = CrystalLatticePhaseSubsystem.MAX_CHARGES.toString()
        val phaseDuration = "${CrystalLatticePhaseSubsystem.TOTAL_DURATION_SECONDS.toInt()}s"
        val phaseRecharge = "${CrystalLatticePhaseSubsystem.CHARGE_RECHARGE_SECONDS.toInt()}s"
        val subsystemName = I18n[I18n.Categories.MOD, "subsystem.crystal_lattice_phase.name"]

        tooltip.hullmodCard(width, THEME, spec?.displayName) {
            para("ui.hullmod.crystal_total_reflection.desc")
            heading("ui.hullmod.export.section.effect")
            table {
                row(
                    "ui.hullmod.crystal_total_reflection.row.beam_dr.label",
                    "ui.hullmod.crystal_total_reflection.row.beam_dr.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", beamDrPct),
                )
                row(
                    "ui.hullmod.crystal_total_reflection.row.reflect.label",
                    "ui.hullmod.crystal_total_reflection.row.reflect.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("pct", reflectPct),
                )
                row(
                    "ui.hullmod.crystal_total_reflection.row.speed.label",
                    "ui.hullmod.crystal_total_reflection.row.speed.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", speedPct),
                )
            }
            para(
                "ui.hullmod.crystal_total_reflection.line.reflect_rule",
                v("reflect", reflectPct),
                v("speed", speedPct),
                hl(reflectPct, HullmodTone.HIGHLIGHT),
                hl(speedPct, HullmodTone.POSITIVE),
            )
            heading("ui.hullmod.crystal_total_reflection.section.subsystem")
            para(
                "ui.hullmod.crystal_total_reflection.line.subsystem",
                v("charges", phaseCharges),
                v("dur", phaseDuration),
                v("regen", phaseRecharge),
                hl(subsystemName, HullmodTone.HIGHLIGHT),
                hl(phaseCharges, HullmodTone.HIGHLIGHT),
                hl(phaseDuration, HullmodTone.HIGHLIGHT),
                hl(phaseRecharge, HullmodTone.HIGHLIGHT),
            )
        }
    }

    override fun getBorderColor(): Color = THEME.borderColor

    override fun getNameColor(): Color = THEME.nameColor

    private class TrackedBoostProjectile(
        val projectile: DamagingProjectileAPI,
        val dirX: Float,
        val dirY: Float,
        val extraSpeed: Float,
    )

    private class ImpactHit(
        val point: Vector2f,
        val segment: BoundsAPI.SegmentAPI?,
    )

    private class TotalReflectionListener(
        private val ship: ShipAPI,
        private val engine: CombatEngineAPI,
    ) : AdvanceableListener {

        private val boostedRays = ArrayList<TrackedBoostProjectile>(8)
        private var distortionCooldown: Float = 0f
        private var soundCooldown: Float = 0f

        override fun advance(amount: Float) {
            if (!engine.isEntityInPlay(ship) || ship.isHulk || !ship.isAlive) {
                boostedRays.clear()
                ship.removeListener(this)
                return
            }
            if (engine.isPaused || amount <= 0f) return

            if (distortionCooldown > 0f) distortionCooldown = (distortionCooldown - amount).coerceAtLeast(0f)
            if (soundCooldown > 0f) soundCooldown = (soundCooldown - amount).coerceAtLeast(0f)

            val worldDt = engine.elapsedInLastFrame.coerceAtLeast(0f)
            if (worldDt > 0f) {
                advanceBoostedRays(worldDt)
            }
            if (ship.isPhased) return

            val bounds = ship.exactBounds
            bounds?.update(ship.location, ship.facing)

            val predictDt = (amount * 1.45f).coerceIn(0.018f, 0.06f)
            val snapshot = ArrayList(engine.projectiles)
            for (proj in snapshot) {
                if (proj is MissileAPI) continue
                if (proj.owner == ship.owner) continue
                if (proj.isFading || proj.isExpired || proj.didDamage()) continue
                if (!engine.isEntityInPlay(proj)) continue

                val bounceCount = (proj.customData[REFLECT_COUNT_KEY] as? Int) ?: 0
                if (bounceCount >= MAX_REFLECT_BOUNCES) continue

                val rolled = getOrCreateRolledSet(proj)
                if (ship.id in rolled) continue

                val impact = detectImminentImpact(proj, bounds, predictDt) ?: continue
                rolled += ship.id
                if (Random.nextFloat() >= PROJECTILE_REFLECT_CHANCE) continue

                reflectProjectile(proj, impact, bounds, bounceCount + 1)
            }
        }

        private fun advanceBoostedRays(amount: Float) {
            if (boostedRays.isEmpty()) return
            val it = boostedRays.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                val p = entry.projectile
                if (p.isExpired || p.isFading || p.didDamage() || !engine.isEntityInPlay(p)) {
                    it.remove()
                    continue
                }
                p.location.x += entry.dirX * entry.extraSpeed * amount
                p.location.y += entry.dirY * entry.extraSpeed * amount
            }
        }

        private fun detectImminentImpact(
            proj: DamagingProjectileAPI,
            bounds: BoundsAPI?,
            predictDt: Float,
        ): ImpactHit? {
            val pos = proj.location
            val vel = resolveProjectileVelocity(proj)
            val relVx = vel.x - ship.velocity.x
            val relVy = vel.y - ship.velocity.y
            val relStep = hypot(relVx.toDouble(), relVy.toDouble()).toFloat() * predictDt
            val roughRange = ship.collisionRadius + relStep + 26f
            val dx0 = pos.x - ship.location.x
            val dy0 = pos.y - ship.location.y
            if (dx0 * dx0 + dy0 * dy0 > roughRange * roughRange) return null

            val segStart = Vector2f(pos.x - relVx * (predictDt * 0.25f), pos.y - relVy * (predictDt * 0.25f))
            val segEnd = Vector2f(pos.x + relVx * predictDt, pos.y + relVy * predictDt)

            val segments = bounds?.segments
            if (segments != null && segments.isNotEmpty()) {
                var bestDistSq = Float.MAX_VALUE
                var bestHit: Vector2f? = null
                var bestSeg: BoundsAPI.SegmentAPI? = null
                for (seg in segments) {
                    val inter = CollisionUtils.getCollisionPoint(segStart, segEnd, seg.p1, seg.p2) ?: continue
                    val ddx = inter.x - segStart.x
                    val ddy = inter.y - segStart.y
                    val d2 = ddx * ddx + ddy * ddy
                    if (d2 < bestDistSq) {
                        bestDistSq = d2
                        bestHit = inter
                        bestSeg = seg
                    }
                }
                if (bestHit != null) {
                    return ImpactHit(bestHit, bestSeg)
                }
                if (CollisionUtils.isPointWithinBounds(pos, ship)) {
                    var nearestSeg: BoundsAPI.SegmentAPI? = null
                    var nearestPt: Vector2f? = null
                    var nearestSq = Float.MAX_VALUE
                    for (seg in segments) {
                        val cp = closestPointOnSegment(pos, seg.p1, seg.p2)
                        val d2 = (cp.x - pos.x) * (cp.x - pos.x) + (cp.y - pos.y) * (cp.y - pos.y)
                        if (d2 < nearestSq) {
                            nearestSq = d2
                            nearestPt = cp
                            nearestSeg = seg
                        }
                    }
                    if (nearestPt != null) {
                        return ImpactHit(nearestPt, nearestSeg)
                    }
                }
                return null
            }

            val hitDist = ship.collisionRadius
            return if (dx0 * dx0 + dy0 * dy0 <= hitDist * hitDist) {
                ImpactHit(Vector2f(pos), null)
            } else {
                null
            }
        }

        private fun reflectProjectile(
            proj: DamagingProjectileAPI,
            impact: ImpactHit,
            bounds: BoundsAPI?,
            nextBounceCount: Int,
        ) {
            val hit = impact.point
            val seg = impact.segment
            val normal = CrystalShipMath.computeOutwardNormal(
                shipX = ship.location.x,
                shipY = ship.location.y,
                hitX = hit.x,
                hitY = hit.y,
                segAx = seg?.p1?.x,
                segAy = seg?.p1?.y,
                segBx = seg?.p2?.x,
                segBy = seg?.p2?.y,
            )
            val spawnPos = Vector2f(
                hit.x + normal.x * SPAWN_SURFACE_OFFSET,
                hit.y + normal.y * SPAWN_SURFACE_OFFSET,
            )
            val inVel = resolveProjectileVelocity(proj)
            val candidates = collectHostileCandidates(spawnPos, bounds)
            val selection = CrystalShipMath.selectReflectionDirection(
                hitX = spawnPos.x,
                hitY = spawnPos.y,
                outwardNormalX = normal.x,
                outwardNormalY = normal.y,
                inVelX = inVel.x,
                inVelY = inVel.y,
                candidates = candidates,
            )

            val newFacing = Misc.getAngleInDegrees(Vector2f(selection.dirX, selection.dirY))
            val baseSpeed = max(inVel.length(), proj.moveSpeed).coerceAtLeast(300f)
            val targetSpeed = baseSpeed * REFLECTED_SPEED_MULT

            val weapon = proj.weapon
            val weaponId = weapon?.spec?.weaponId
            val respawned = if (weaponId != null) {
                val created = engine.spawnProjectile(
                    ship,
                    weapon,
                    weaponId,
                    Vector2f(spawnPos),
                    newFacing,
                    Vector2f(),
                )
                created as? DamagingProjectileAPI
            } else {
                null
            }

            if (respawned != null) {
                respawned.damageAmount = proj.damageAmount
                if (proj.empAmount > 0f) {
                    respawned.damage.fluxComponent = proj.empAmount
                }
                respawned.velocity.set(selection.dirX * targetSpeed, selection.dirY * targetSpeed)
                respawned.setCustomData(REFLECT_COUNT_KEY, nextBounceCount)
                respawned.setCustomData(CrystalShipIds.DATA_PRISM_REFRACTION_SCANNED, true)
                getOrCreateRolledSet(respawned) += ship.id
                ProjectileVfxDriverPlugin.track(engine, respawned, respawned.projectileSpecId)
                if (respawned.spawnType == ProjectileSpawnType.BALLISTIC_AS_BEAM) {
                    val extra = (targetSpeed - respawned.moveSpeed.coerceAtLeast(0f)).coerceAtLeast(0f)
                    if (extra > 1f) {
                        boostedRays += TrackedBoostProjectile(respawned, selection.dirX, selection.dirY, extra)
                    }
                }
                engine.removeEntity(proj)
            } else {
                proj.owner = ship.owner
                proj.source = ship
                proj.location.set(spawnPos)
                proj.facing = newFacing
                proj.velocity.set(selection.dirX * targetSpeed, selection.dirY * targetSpeed)
                proj.setCustomData(REFLECT_COUNT_KEY, nextBounceCount)
                proj.setCustomData(CrystalShipIds.DATA_PRISM_REFRACTION_SCANNED, true)
                if (proj.spawnType == ProjectileSpawnType.BALLISTIC_AS_BEAM) {
                    val extra = (targetSpeed - proj.moveSpeed.coerceAtLeast(0f)).coerceAtLeast(0f)
                    if (extra > 1f) {
                        boostedRays += TrackedBoostProjectile(proj, selection.dirX, selection.dirY, extra)
                    }
                }
            }

            spawnReflectionVfx(hit, normal.x, normal.y, newFacing)
        }

        private fun collectHostileCandidates(
            spawnPos: Vector2f,
            bounds: BoundsAPI?,
        ): List<ReflectionCandidate> {
            val result = ArrayList<ReflectionCandidate>(16)
            val maxDistSq = TARGET_SEARCH_RANGE * TARGET_SEARCH_RANGE
            val rayCheckLen = ship.collisionRadius * 2.4f
            for (other in engine.ships) {
                if (other === ship || other.owner == ship.owner) continue
                if (!other.isAlive || other.isHulk || other.isPhased || !engine.isEntityInPlay(other)) continue
                val dx = other.location.x - spawnPos.x
                val dy = other.location.y - spawnPos.y
                val distSq = dx * dx + dy * dy
                if (distSq > maxDistSq || distSq <= 1f) continue
                val obstructed = intersectsOwnBounds(spawnPos, other.location, rayCheckLen, bounds)
                result += ReflectionCandidate(
                    x = other.location.x,
                    y = other.location.y,
                    isFighter = other.isFighter || other.isDrone,
                    obstructedBySelf = obstructed,
                )
            }
            return result
        }

        private fun intersectsOwnBounds(
            origin: Vector2f,
            target: Vector2f,
            maxCheckLen: Float,
            bounds: BoundsAPI?,
        ): Boolean {
            val segments = bounds?.segments ?: return false
            if (segments.isEmpty()) return false
            val dx = target.x - origin.x
            val dy = target.y - origin.y
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist <= 1f) return false
            val len = dist.coerceAtMost(maxCheckLen)
            val end = Vector2f(origin.x + dx / dist * len, origin.y + dy / dist * len)
            for (seg in segments) {
                if (CollisionUtils.getCollisionPoint(origin, end, seg.p1, seg.p2) != null) {
                    return true
                }
            }
            return false
        }

        private fun spawnReflectionVfx(hit: Vector2f, nx: Float, ny: Float, reflectFacingDeg: Float) {
            val normalAngle = Misc.getAngleInDegrees(Vector2f(nx, ny))
            CrystalVfxPrimitives.spawnHexStarFlare(
                engine = engine,
                center = Vector2f(hit),
                baseAngleDeg = normalAngle + 90f,
                lengthStart = 28f,
                lengthEnd = 68f,
                width = 6.5f,
                duration = 0.24f,
                coreColor = CrystalPalette.CHILL_CORE_ASTD,
                fringeColor = CrystalPalette.CHILL_MAIN_ASTD,
                coreDiscSize = 20f,
                glowPower = 0.28f,
            )
            CrystalVfxPrimitives.spawnMixedShardBurst(
                engine = engine,
                center = Vector2f(hit),
                count = 4,
                speedMin = 75f,
                speedMax = 185f,
                sizeMin = 3.5f,
                sizeMax = 6.5f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.08f,
                durationFullHi = 0.16f,
                fadeOut = 0.20f,
                spreadCenterDeg = reflectFacingDeg,
                spreadHalfAngleDeg = 35f,
            )
            if (distortionCooldown <= 0f) {
                distortionCooldown = DISTORTION_MIN_INTERVAL
                CrystalVfxPrimitives.spawnDistortion(
                    engine = engine,
                    center = Vector2f(hit),
                    sizeIn = 12f,
                    sizeFull = 34f,
                    sizeOut = 54f,
                    powerIn = 0.35f,
                    powerFull = 0.45f,
                    powerOut = 0f,
                    fadeIn = 0.04f,
                    full = 0.06f,
                    fadeOut = 0.16f,
                )
            }
            if (soundCooldown <= 0f) {
                soundCooldown = SOUND_MIN_INTERVAL
                Global.getSoundPlayer().playSound(REFLECT_SOUND_ID, 1.45f, 0.55f, hit, ship.velocity)
            }
        }

        private fun resolveProjectileVelocity(proj: DamagingProjectileAPI): Vector2f =
            CrystalProjectileMotion.resolveVelocity(proj)

        private fun closestPointOnSegment(p: Vector2f, a: Vector2f, b: Vector2f): Vector2f {
            val abx = b.x - a.x
            val aby = b.y - a.y
            val lenSq = abx * abx + aby * aby
            if (lenSq <= 1e-5f) return Vector2f(a)
            val t = (((p.x - a.x) * abx + (p.y - a.y) * aby) / lenSq).coerceIn(0f, 1f)
            return Vector2f(a.x + abx * t, a.y + aby * t)
        }

        @Suppress("UNCHECKED_CAST")
        private fun getOrCreateRolledSet(proj: DamagingProjectileAPI): MutableSet<String> {
            val existing = proj.customData[ROLLED_SHIPS_KEY] as? MutableSet<String>
            if (existing != null) return existing
            val created = HashSet<String>(4)
            proj.setCustomData(ROLLED_SHIPS_KEY, created)
            return created
        }
    }
}
