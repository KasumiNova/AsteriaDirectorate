package cn.kasuminova.astd.combat.effect.arc.positronshockwave

import cn.kasuminova.astd.impl.combat.CombatGridQuery
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.PluginPick
import com.fs.starfarer.api.campaign.CampaignPlugin.PickPriority
import com.fs.starfarer.api.combat.AutofireAIPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.util.Misc
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.random.Random

class PositronShockwaveAutofireAI(
    private val weapon: WeaponAPI,
) : AutofireAIPlugin {

    private var shouldFire = false
    private var target: CombatEntityAPI? = null
    private val aimPoint = Vector2f()
    private var zeroSpeedWarned = false

    private var cachedRange = -1f
    private var scanTimer = SCAN_INTERVAL_MAX
    private var nextScanInterval = SCAN_INTERVAL_MIN
    private var lastClaimShip: ShipAPI? = null

    private val missiles = ArrayList<MissileAPI>(16)
    private val fighters = ArrayList<ShipAPI>(16)
    private val enemySwarm = ArrayList<CombatEntityAPI>(32)

    override fun advance(amount: Float) {
        val engine = Global.getCombatEngine() ?: return
        if (engine.isPaused) return

        val ship = weapon.ship
        if (ship == null || !ship.isAlive || weapon.isDisabled) {
            disengage(engine)
            return
        }

        val weaponLoc = weapon.location ?: run {
            disengage(engine)
            return
        }
        val owner = ship.owner
        val now = engine.getTotalElapsedTime(false)

        scanTimer += amount
        val current = target
        val needRescan = scanTimer >= nextScanInterval || cachedRange <= 0f ||
            (current != null && !isCurrentTargetValid(engine, current, weaponLoc, owner, cachedRange))

        if (!needRescan) {
            if (current != null) {
                val claims = PositronShockwaveFireControl.claimsForShip(engine, ship)
                lastClaimShip = ship
                PositronShockwaveFireControl.upsertClaim(claims, weapon, current, now)
                updateAimPoint(current, ship, weaponLoc)
                shouldFire = isAligned(current, weaponLoc)
            } else {
                shouldFire = false
            }
            return
        }

        scanTimer = 0f
        nextScanInterval = SCAN_INTERVAL_MIN + Random.nextFloat() * (SCAN_INTERVAL_MAX - SCAN_INTERVAL_MIN)
        val range = weapon.range
        cachedRange = range

        missiles.clear()
        fighters.clear()
        enemySwarm.clear()

        CombatGridQuery.forEachMissileInRange(engine, weaponLoc, range, includeCollisionRadius = true) { m ->
            if (m.owner == owner || m.isFading || m.isExpired || m.hitpoints <= 0f) return@forEachMissileInRange
            enemySwarm += m
            if (weapon.distanceFromArc(m.location) <= ARC_EPS) {
                missiles += m
            }
        }
        val collectFighters = missiles.isEmpty()
        CombatGridQuery.forEachShipInRange(engine, weaponLoc, range, includeCollisionRadius = true) { s ->
            if (s.owner == owner || !(s.isFighter || s.isDrone) || s.isHulk || !s.isAlive) return@forEachShipInRange
            enemySwarm += s
            if (collectFighters && weapon.distanceFromArc(s.location) <= ARC_EPS) {
                fighters += s
            }
        }

        val pool: List<CombatEntityAPI> = if (missiles.isNotEmpty()) missiles else fighters
        if (pool.isEmpty()) {
            disengage(engine)
            return
        }

        val claims = PositronShockwaveFireControl.claimsForShip(engine, ship)
        lastClaimShip = ship
        PositronShockwaveFireControl.purgeStale(claims, now)

        var best: CombatEntityAPI? = null
        var bestScore = Float.NEGATIVE_INFINITY
        var bestFresh: CombatEntityAPI? = null
        var bestFreshScore = Float.NEGATIVE_INFINITY
        var prevScore = Float.NEGATIVE_INFINITY
        var prevFresh = false
        val prev = target
        for (candidate in pool) {
            val score = score(candidate, weaponLoc)
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
            val needed = PositronShockwaveFireControl.neededWeapons(
                isMissile = candidate is MissileAPI,
                hitpoints = candidate.hitpoints,
            )
            val claimed = PositronShockwaveFireControl.freshClaimCount(claims, candidate, ship, weapon, now)
            val fresh = claimed < needed
            if (candidate === prev) {
                prevScore = score
                prevFresh = fresh
            }
            if (fresh && score > bestFreshScore) {
                bestFreshScore = score
                bestFresh = candidate
            }
        }

        val chosen = if (prev != null && prevScore > Float.NEGATIVE_INFINITY) {
            if (!prevFresh && bestFresh != null) {
                bestFresh
            } else {
                val challengerScore = if (prevFresh) bestFreshScore else bestScore
                if (challengerScore <= prevScore + TARGET_SWITCH_HYSTERESIS) prev else bestFresh ?: best
            }
        } else {
            bestFresh ?: best
        } ?: run {
            disengage(engine)
            return
        }

        PositronShockwaveFireControl.upsertClaim(claims, weapon, chosen, now)
        target = chosen
        updateAimPoint(chosen, ship, weaponLoc)
        shouldFire = isAligned(chosen, weaponLoc)
    }

    private fun isCurrentTargetValid(
        engine: CombatEngineAPI,
        current: CombatEntityAPI,
        weaponLoc: Vector2f,
        owner: Int,
        range: Float,
    ): Boolean {
        if (current.owner == owner) return false
        val alive = when (current) {
            is MissileAPI -> !current.isFading && !current.isExpired && current.hitpoints > 0f && engine.isMissileAlive(current)
            is ShipAPI -> (current.isFighter || current.isDrone) && current.isAlive && !current.isHulk && engine.isEntityInPlay(current)
            else -> false
        }
        if (!alive) return false
        val loc = current.location ?: return false
        if (!CombatGridQuery.isWithinRangeSq(weaponLoc, loc, range, current.collisionRadius)) return false
        return weapon.distanceFromArc(loc) <= ARC_EPS
    }

    // 原版语义下 shouldFire()=true 即立刻击发，开火前必须自行判定炮口对齐。
    private fun isAligned(targetEntity: CombatEntityAPI, weaponLoc: Vector2f): Boolean {
        if (weapon.distanceFromArc(aimPoint) > ARC_EPS) return false
        val dx = aimPoint.x - weaponLoc.x
        val dy = aimPoint.y - weaponLoc.y
        val distSq = dx * dx + dy * dy
        if (distSq <= 0f) return true
        val dist = sqrt(distSq)
        val aimAngle = Misc.getAngleInDegrees(weaponLoc, aimPoint)
        val diff = Misc.getAngleDiff(weapon.currAngle, aimAngle)
        return diff <= hitToleranceDeg(targetEntity.collisionRadius, dist)
    }

    private fun score(
        candidate: CombatEntityAPI,
        weaponLoc: Vector2f,
    ): Float {
        val loc = candidate.location
        val dx = loc.x - weaponLoc.x
        val dy = loc.y - weaponLoc.y
        val dist = sqrt(dx * dx + dy * dy)
        val arcDev = abs(Misc.getAngleDiff(Misc.getAngleInDegrees(weaponLoc, loc), weapon.arcFacing))
        val density = swarmDensity(loc)
        val hpThreat = if (candidate is MissileAPI) {
            candidate.hitpoints / PositronShockwaveDifficulty.PANEL_DAMAGE
        } else {
            0f
        }
        return density * DENSITY_WEIGHT + hpThreat * HP_WEIGHT - dist * DIST_WEIGHT - arcDev * ARC_WEIGHT
    }

    private fun swarmDensity(loc: Vector2f): Int {
        var count = 0
        val lx = loc.x
        val ly = loc.y
        for (i in 0 until enemySwarm.size) {
            val eLoc = enemySwarm[i].location ?: continue
            val dx = eLoc.x - lx
            val dy = eLoc.y - ly
            if (dx * dx + dy * dy <= DENSITY_RADIUS_SQ) count++
        }
        return count
    }

    private fun updateAimPoint(targetEntity: CombatEntityAPI, ship: ShipAPI, weaponLoc: Vector2f) {
        val speed = weapon.projectileSpeed
        if (speed.isNaN() || speed <= 0f) {
            if (!zeroSpeedWarned) {
                zeroSpeedWarned = true
                log.warn("正电子冲击波自动开火：weapon.projectileSpeed 非法（$speed），本武器退化为直瞄（一次性告警）")
            }
            aimPoint.set(targetEntity.location)
            return
        }
        val dx = targetEntity.location.x - weaponLoc.x
        val dy = targetEntity.location.y - weaponLoc.y
        val tof = sqrt(dx * dx + dy * dy) / speed
        aimPoint.set(
            targetEntity.location.x + (targetEntity.velocity.x - ship.velocity.x) * tof,
            targetEntity.location.y + (targetEntity.velocity.y - ship.velocity.y) * tof,
        )
    }

    private fun disengage(engine: CombatEngineAPI) {
        val claimShip = weapon.ship ?: lastClaimShip
        if (claimShip != null) {
            PositronShockwaveFireControl.removeClaim(engine, claimShip, weapon)
        }
        lastClaimShip = null
        target = null
        shouldFire = false
    }

    override fun shouldFire(): Boolean = shouldFire

    override fun forceOff() {
        shouldFire = false
    }

    override fun getTarget(): Vector2f {
        target ?: return MathUtils.getPointOnCircumference(weapon.location, TARGET_POINT_DISTANCE, weapon.currAngle)
        return Vector2f(aimPoint)
    }

    override fun getTargetShip(): ShipAPI? = target as? ShipAPI

    override fun getWeapon(): WeaponAPI = weapon

    override fun getTargetMissile(): MissileAPI? = target as? MissileAPI

    companion object {
        private val log = Global.getLogger(PositronShockwaveAutofireAI::class.java)

        private const val ARC_EPS = 0.5f

        private const val SCAN_INTERVAL_MIN = 0.06f
        private const val SCAN_INTERVAL_MAX = 0.10f

        private val DENSITY_RADIUS =
            PositronShockwaveDifficulty.CONE_RANGE.v2 * PositronShockwaveDifficulty.FUSE_RANGE_RATIO
        private val DENSITY_RADIUS_SQ = DENSITY_RADIUS * DENSITY_RADIUS

        private const val DENSITY_WEIGHT = 100f
        private const val HP_WEIGHT = 50f
        private const val DIST_WEIGHT = 1f
        private const val ARC_WEIGHT = 2f

        private const val TARGET_SWITCH_HYSTERESIS = 75f

        internal const val MIN_HIT_TOLERANCE_DEG = 1.5f

        internal const val MAX_HIT_TOLERANCE_DEG = 6f

        internal const val HIT_MARGIN_SU = 10f

        private const val TARGET_POINT_DISTANCE = 100f

        internal fun hitToleranceDeg(collisionRadius: Float, dist: Float): Float {
            if (dist <= 0f) return MAX_HIT_TOLERANCE_DEG
            val deg = Math.toDegrees(atan((collisionRadius + HIT_MARGIN_SU) / dist).toDouble()).toFloat()
            return deg.coerceIn(MIN_HIT_TOLERANCE_DEG, MAX_HIT_TOLERANCE_DEG)
        }
    }
}

internal object PositronShockwaveFireControl {

    private const val CLAIMS_BY_SHIP_KEY = "astd_positron_af_claims_by_ship"

    const val CLAIM_STALE_AFTER = 0.5f

    class Claim(var target: CombatEntityAPI, var time: Float)

    fun neededWeapons(isMissile: Boolean, hitpoints: Float): Int {
        if (!isMissile) return 1
        return ceil(hitpoints.coerceAtLeast(0f) / PositronShockwaveDifficulty.PANEL_DAMAGE)
            .toInt()
            .coerceAtLeast(1)
    }

    fun freshClaimCount(
        claims: Map<WeaponAPI, Claim>,
        target: CombatEntityAPI,
        ship: ShipAPI,
        self: WeaponAPI,
        now: Float,
    ): Int {
        var count = 0
        for ((w, claim) in claims) {
            if (w === self) continue
            if (claim.target !== target) continue
            if (now - claim.time > CLAIM_STALE_AFTER) continue
            if (w.ship !== ship) continue
            count++
        }
        return count
    }

    fun purgeStale(claims: MutableMap<WeaponAPI, Claim>, now: Float) {
        claims.values.removeIf { now - it.time > CLAIM_STALE_AFTER }
    }

    fun upsertClaim(claims: MutableMap<WeaponAPI, Claim>, weapon: WeaponAPI, target: CombatEntityAPI, now: Float) {
        val existing = claims[weapon]
        if (existing != null) {
            existing.target = target
            existing.time = now
        } else {
            claims[weapon] = Claim(target, now)
        }
    }

    fun removeClaim(engine: CombatEngineAPI, ship: ShipAPI, weapon: WeaponAPI) {
        @Suppress("UNCHECKED_CAST")
        val byShip = engine.customData[CLAIMS_BY_SHIP_KEY] as? MutableMap<ShipAPI, MutableMap<WeaponAPI, Claim>> ?: return
        val shipClaims = byShip[ship] ?: return
        shipClaims.remove(weapon)
        if (shipClaims.isEmpty()) {
            byShip.remove(ship)
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun claimsForShip(engine: CombatEngineAPI, ship: ShipAPI): MutableMap<WeaponAPI, Claim> {
        val byShip = engine.customData.getOrPut(CLAIMS_BY_SHIP_KEY) {
            IdentityHashMap<ShipAPI, MutableMap<WeaponAPI, Claim>>()
        } as MutableMap<ShipAPI, MutableMap<WeaponAPI, Claim>>
        return byShip.getOrPut(ship) { HashMap() }
    }
}

object PositronShockwaveAutofireAiPicker {

    private const val WEAPON_ID = "astd_positron_shockwave"

    fun pick(weapon: WeaponAPI): PluginPick<AutofireAIPlugin>? {
        if (weapon.spec?.weaponId != WEAPON_ID) return null
        return PluginPick(PositronShockwaveAutofireAI(weapon), PickPriority.MOD_SPECIFIC)
    }
}
