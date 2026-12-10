package cn.kasuminova.astd.impl.combat

import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.ShipAPI
import org.lwjgl.util.vector.Vector2f

object CombatGridQuery {

    // 引擎网格以 (int) 向零截断定位单元格，查询框附加小余量避免单元边界浮点漏检。
    private const val GRID_QUERY_MARGIN = 16f

    fun isWithinRangeSq(
        center: Vector2f,
        targetLoc: Vector2f,
        range: Float,
        extraRadius: Float,
    ): Boolean {
        if (!range.isFinite() || range < 0f) return false
        val extra = if (extraRadius.isFinite()) extraRadius.coerceAtLeast(0f) else 0f
        val limit = range + extra
        if (!limit.isFinite()) return false
        val dx = targetLoc.x - center.x
        val dy = targetLoc.y - center.y
        return dx * dx + dy * dy <= limit * limit
    }

    fun querySpan(range: Float): Float = range * 2f + GRID_QUERY_MARGIN

    inline fun forEachMissileInRange(
        engine: CombatEngineAPI,
        center: Vector2f,
        range: Float,
        includeCollisionRadius: Boolean = true,
        action: (MissileAPI) -> Unit,
    ) {
        if (!range.isFinite() || range < 0f) return
        val span = querySpan(range)
        val iter = engine.missileGrid.getCheckIterator(center, span, span)
        while (iter.hasNext()) {
            val entity = iter.next() as? MissileAPI ?: continue
            val loc = entity.location ?: continue
            val extra = if (includeCollisionRadius) entity.collisionRadius else 0f
            if (isWithinRangeSq(center, loc, range, extra)) {
                action(entity)
            }
        }
    }

    inline fun anyMissileInRange(
        engine: CombatEngineAPI,
        center: Vector2f,
        range: Float,
        includeCollisionRadius: Boolean = true,
        predicate: (MissileAPI) -> Boolean,
    ): Boolean {
        if (!range.isFinite() || range < 0f) return false
        val span = querySpan(range)
        val iter = engine.missileGrid.getCheckIterator(center, span, span)
        while (iter.hasNext()) {
            val entity = iter.next() as? MissileAPI ?: continue
            val loc = entity.location ?: continue
            val extra = if (includeCollisionRadius) entity.collisionRadius else 0f
            if (isWithinRangeSq(center, loc, range, extra) && predicate(entity)) {
                return true
            }
        }
        return false
    }

    inline fun forEachShipInRange(
        engine: CombatEngineAPI,
        center: Vector2f,
        range: Float,
        includeCollisionRadius: Boolean = true,
        includeShuttlePods: Boolean = false,
        action: (ShipAPI) -> Unit,
    ) {
        if (!range.isFinite() || range < 0f) return
        val span = querySpan(range)
        val iter = engine.shipGrid.getCheckIterator(center, span, span)
        while (iter.hasNext()) {
            val entity = iter.next() as? ShipAPI ?: continue
            if (!includeShuttlePods && entity.isShuttlePod) continue
            val loc = entity.location ?: continue
            val extra = if (includeCollisionRadius) entity.collisionRadius else 0f
            if (isWithinRangeSq(center, loc, range, extra)) {
                action(entity)
            }
        }
    }

    inline fun anyShipInRange(
        engine: CombatEngineAPI,
        center: Vector2f,
        range: Float,
        includeCollisionRadius: Boolean = true,
        includeShuttlePods: Boolean = false,
        predicate: (ShipAPI) -> Boolean,
    ): Boolean {
        if (!range.isFinite() || range < 0f) return false
        val span = querySpan(range)
        val iter = engine.shipGrid.getCheckIterator(center, span, span)
        while (iter.hasNext()) {
            val entity = iter.next() as? ShipAPI ?: continue
            if (!includeShuttlePods && entity.isShuttlePod) continue
            val loc = entity.location ?: continue
            val extra = if (includeCollisionRadius) entity.collisionRadius else 0f
            if (isWithinRangeSq(center, loc, range, extra) && predicate(entity)) {
                return true
            }
        }
        return false
    }

    fun entitiesInRange(
        engine: CombatEngineAPI,
        center: Vector2f,
        range: Float,
        includeCollisionRadius: Boolean = true,
    ): List<CombatEntityAPI> {
        if (!range.isFinite() || range < 0f) return emptyList()
        val result = ArrayList<CombatEntityAPI>()
        val span = querySpan(range)
        val iter = engine.allObjectGrid.getCheckIterator(center, span, span)
        while (iter.hasNext()) {
            val entity = iter.next() as? CombatEntityAPI ?: continue
            val loc = entity.location ?: continue
            val extra = if (includeCollisionRadius) entity.collisionRadius else 0f
            if (isWithinRangeSq(center, loc, range, extra)) {
                result += entity
            }
        }
        return result
    }

    fun shipsAndMissilesInRange(
        engine: CombatEngineAPI,
        center: Vector2f,
        range: Float,
        includeShips: Boolean = true,
        includeMissiles: Boolean = true,
    ): List<CombatEntityAPI> {
        if (!range.isFinite() || range < 0f || (!includeShips && !includeMissiles)) return emptyList()
        val result = ArrayList<CombatEntityAPI>()
        if (includeShips) {
            forEachShipInRange(engine, center, range, includeCollisionRadius = true, includeShuttlePods = true) {
                result += it
            }
        }
        if (includeMissiles) {
            forEachMissileInRange(engine, center, range, includeCollisionRadius = true) {
                result += it
            }
        }
        return result
    }
}
