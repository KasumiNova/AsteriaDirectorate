package cn.kasuminova.astd.combat.effect.joint.stardust

import cn.kasuminova.astd.impl.combat.CombatGridQuery
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipCommand
import com.fs.starfarer.api.impl.combat.MoteAIScript
import com.fs.starfarer.api.util.Misc
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import kotlin.math.sin

class StardustMoteAI(missile: MissileAPI) : MoteAIScript(missile) {

    init {
        // 本 AI 不运行原版 MoteControlScript，共享光尘列表的注册与失效光尘移除由本类承担。
        if (missile.source != null) {
            data.motes.add(missile)
        }
    }

    override fun advance(amount: Float) {
        super.advance(amount)
        val current = target
        if (current != null && !isInEngageRange(current)) {
            target = null
        }
    }

    // 覆写原版 doFlocking 去掉同伴 cohesion 聚合，光尘各自环绕源舰；波动相位改用自身 elapsed，
    // 原版 SharedMoteAIData.elapsed 由 MoteControlScript 推进，本类不运行该脚本，该值不会增长。
    override fun doFlocking() {
        val source = missile.source ?: return
        val engine = Global.getCombatEngine() ?: return

        val sourceRejoin = source.collisionRadius + 200f
        val sourceRepel = source.collisionRadius + 50f
        val sourceCohesion = source.collisionRadius + 600f
        val avoidRange = MoteAIScript.AVOID_RANGE * (1f + sin(elapsed) * 0.25f)

        val total = Vector2f()

        var hardAvoiding = false
        for (other in hardAvoidList) {
            val dist = MathUtils.getDistance(missile.location, other.location)
            val hardAvoidRange = other.collisionRadius + avoidRange + 50f
            if (dist < hardAvoidRange) {
                val dir = Misc.getUnitVectorAtDegreeAngle(Misc.getAngleInDegrees(other.location, missile.location))
                val f = 1f - dist / hardAvoidRange
                dir.scale(f * 5f)
                Vector2f.add(total, dir, total)
                hardAvoiding = f > 0.5f
            }
        }

        for (otherMote in data.motes) {
            if (otherMote === missile) continue
            val dist = MathUtils.getDistance(missile.location, otherMote.location)
            if (dist < avoidRange && !hardAvoiding) {
                val dir = Misc.getUnitVectorAtDegreeAngle(Misc.getAngleInDegrees(otherMote.location, missile.location))
                dir.scale(1f - dist / avoidRange)
                Vector2f.add(total, dir, total)
            }
        }

        val distSource = MathUtils.getDistance(missile.location, source.location)
        if (distSource > sourceRejoin) {
            val dir = Misc.getUnitVectorAtDegreeAngle(Misc.getAngleInDegrees(missile.location, source.location))
            dir.scale((distSource / (sourceRejoin + 400f) - 1f) * 0.5f)
            Vector2f.add(total, dir, total)
        }
        if (distSource < sourceRepel) {
            val dir = Misc.getUnitVectorAtDegreeAngle(Misc.getAngleInDegrees(source.location, missile.location))
            dir.scale((1f - distSource / sourceRepel) * 5f)
            Vector2f.add(total, dir, total)
        }
        if (distSource < sourceCohesion && source.velocity.length() > 20f) {
            val dir = Vector2f(source.velocity)
            Misc.normalise(dir)
            dir.scale(1f - distSource / sourceCohesion)
            Vector2f.add(total, dir, total)
        }

        if (total.length() <= 0.05f) {
            val offset = if (r > 0.5f) 90f else -90f
            val dir = Misc.getUnitVectorAtDegreeAngle(Misc.getAngleInDegrees(missile.location, source.location) + offset)
            Vector2f.add(total, dir, total)
        }

        if (total.length() > 0f) {
            engine.headInDirectionWithoutTurning(missile, Misc.getAngleInDegrees(total), 10000f)
            missile.giveCommand(if (r > 0.5f) ShipCommand.TURN_LEFT else ShipCommand.TURN_RIGHT)
            missile.engineController.forceShowAccelerating()
        }
    }

    // 覆写原版逐帧调用 engine.getShips()/getMissiles().contains(target) 的全图线性扫描，改用 O(1) 状态判定。
    override fun isTargetValid(): Boolean {
        val t = target ?: return false
        if (t.owner == missile.owner) return false
        val engine = Global.getCombatEngine() ?: return false
        return when (t) {
            is ShipAPI -> !t.isPhased && !t.isHulk && t.isAlive && t.isTargetable && engine.isEntityInPlay(t)
            is MissileAPI -> !t.isExpired && engine.isMissileAlive(t)
            else -> engine.isEntityInPlay(t)
        }
    }

    override fun acquireNewTargetIfNeeded() {
        val engine = Global.getCombatEngine() ?: return
        data.motes.removeIf { !engine.isMissileAlive(it) }
        val source = missile.source ?: return
        if (source.isHulk) {
            target = null
            return
        }

        // data.motes 是同一来源舰船共享的存活光尘列表，ARC/LENS 同组计数并含自身；
        // 占用数由 getNumMotesTargeting 统计且已排除自身，避免自身占位触发切换。
        val limit = StardustMoteTuning.moteTargetLimit(data.motes.size)
        val engageRange = resolveEngageRange()
        target = pickMissile(engine, engageRange, limit) ?: pickShip(engine, engageRange, limit)
    }

    private fun pickMissile(engine: CombatEngineAPI, engageRange: Float, limit: Int): CombatEntityAPI? {
        val loc = missile.location
        val owner = missile.owner
        var closest: MissileAPI? = null
        var closestDistSq = Float.POSITIVE_INFINITY
        CombatGridQuery.forEachMissileInRange(engine, loc, engageRange, includeCollisionRadius = false) { candidate ->
            if (candidate.owner == owner || candidate.owner == 100 || candidate.isExpired) return@forEachMissileInRange
            val cLoc = candidate.location
            val dx = cLoc.x - loc.x
            val dy = cLoc.y - loc.y
            val distSq = dx * dx + dy * dy
            if (distSq >= closestDistSq) return@forEachMissileInRange
            if (getNumMotesTargeting(candidate) >= limit) return@forEachMissileInRange
            closestDistSq = distSq
            closest = candidate
        }
        return closest
    }

    private fun pickShip(engine: CombatEngineAPI, engageRange: Float, limit: Int): CombatEntityAPI? {
        val loc = missile.location
        val owner = missile.owner
        var closestFighter: ShipAPI? = null
        var closestFighterDistSq = Float.POSITIVE_INFINITY
        var closestShip: ShipAPI? = null
        var closestShipDistSq = Float.POSITIVE_INFINITY
        CombatGridQuery.forEachShipInRange(engine, loc, engageRange, includeCollisionRadius = false) { candidate ->
            if (candidate.owner == owner || candidate.owner == 100) return@forEachShipInRange
            if (!candidate.isAlive || candidate.isHulk || candidate.isPhased || !candidate.isTargetable) {
                return@forEachShipInRange
            }
            val cLoc = candidate.location
            val dx = cLoc.x - loc.x
            val dy = cLoc.y - loc.y
            val distSq = dx * dx + dy * dy
            if (candidate.isFighter) {
                if (distSq < closestFighterDistSq && getNumMotesTargeting(candidate) < limit) {
                    closestFighterDistSq = distSq
                    closestFighter = candidate
                }
            } else if (closestFighter == null && distSq < closestShipDistSq && getNumMotesTargeting(candidate) < limit) {
                closestShipDistSq = distSq
                closestShip = candidate
            }
        }
        return closestFighter ?: closestShip
    }

    private fun isInEngageRange(entity: CombatEntityAPI): Boolean {
        if (missile.source == null) return false
        return CombatGridQuery.isWithinRangeSq(missile.location, entity.location, resolveEngageRange(), 0f)
    }

    // WeaponAPI.getRange 每次调用都全量重算舰船统计（profiler 热点），接敌半径首次解析后缓存。
    private var cachedEngageRange: Float = -1f

    private fun resolveEngageRange(): Float {
        if (cachedEngageRange > 0f) return cachedEngageRange
        val weapon = missile.weapon
        if (weapon == null) {
            StardustMoteTuning.warnOnce("missingWeapon") {
                "星尘光尘 ${missile.projectileSpecId} 无武器实例可查射程（脚本生成路径？），改用缺省 800su 接敌半径"
            }
        }
        val range = weapon?.range ?: StardustMoteTuning.DEFAULT_ENGAGE_RANGE
        cachedEngageRange = range
        return range
    }
}
