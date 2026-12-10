package cn.kasuminova.astd.combat.hullmods.crystal

import cn.kasuminova.astd.combat.effect.crystal.CrystalStatusAccess
import cn.kasuminova.astd.impl.combat.CombatGridQuery
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLease
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLeaseKey
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLeaseSpec
import cn.kasuminova.astd.renderer.crystal.CrystalShipVisualState
import cn.kasuminova.astd.ui.dsl.HullmodThemes
import cn.kasuminova.astd.ui.dsl.HullmodTone
import cn.kasuminova.astd.ui.dsl.hl
import cn.kasuminova.astd.ui.dsl.hullmodCard
import cn.kasuminova.astd.ui.dsl.v
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseHullMod
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.listeners.AdvanceableListener
import com.fs.starfarer.api.ui.TooltipMakerAPI
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class CrystalShardFieldHullMod : BaseHullMod() {

    companion object {
        private const val MAX_SHARDS = 8
        private const val REGEN_INTERVAL = 1.35f
        private const val INTERCEPT_RANGE = 420f
        private const val SHIP_STRIKE_RANGE = 320f
        private const val SHARD_SPEED = 560f
        private const val MISSILE_DAMAGE = 260f
        private const val FIGHTER_DAMAGE = 180f
        private const val SHIP_DAMAGE = 120f
        private const val SHIP_CHILL_STACKS = 2

        private val THEME = HullmodThemes.CRYSTAL
        private val SHARD_CONDENSED_COLOR = Color(55, 195, 255)
        private val SHARD_PRECIPITATE_COLOR = Color(150, 95, 255)
    }

    override fun advanceInCombat(ship: ShipAPI, amount: Float) {
        val engine = Global.getCombatEngine() ?: return
        if (ship.isHulk || !ship.isAlive) return
        if (!ship.hasListenerOfClass(ShardOrbitListener::class.java)) {
            ship.addListener(ShardOrbitListener(ship, engine))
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
        tooltip.hullmodCard(width, THEME, spec?.displayName) {
            para("ui.hullmod.crystal_shard_field.desc")
            heading("ui.hullmod.export.section.effect")
            table {
                row(
                    "ui.hullmod.crystal_shard_field.row.max.label",
                    "ui.hullmod.crystal_shard_field.row.max.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("count", MAX_SHARDS),
                )
                row(
                    "ui.hullmod.crystal_shard_field.row.regen.label",
                    "ui.hullmod.crystal_shard_field.row.regen.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("sec", String.format(Locale.ROOT, "%.2f", REGEN_INTERVAL)),
                )
                row(
                    "ui.hullmod.crystal_shard_field.row.range.label",
                    "ui.hullmod.crystal_shard_field.row.range.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("intercept", INTERCEPT_RANGE.toInt()),
                    v("strike", SHIP_STRIKE_RANGE.toInt()),
                )
                row(
                    "ui.hullmod.crystal_shard_field.row.dmg.label",
                    "ui.hullmod.crystal_shard_field.row.dmg.value",
                    HullmodTone.DEFAULT, HullmodTone.HIGHLIGHT,
                    v("msl", MISSILE_DAMAGE.toInt()),
                    v("ftr", FIGHTER_DAMAGE.toInt()),
                    v("ship", SHIP_DAMAGE.toInt()),
                )
            }
            para(
                "ui.hullmod.crystal_shard_field.line.intercept",
                v("count", MAX_SHARDS),
                hl("${MAX_SHARDS}枚", HullmodTone.HIGHLIGHT),
            )
            para(
                "ui.hullmod.crystal_shard_field.line.close_strike",
                v("stacks", SHIP_CHILL_STACKS),
                hl("${SHIP_CHILL_STACKS}层", HullmodTone.HIGHLIGHT),
                hl("极寒", HullmodTone.HIGHLIGHT),
            )
        }
    }

    override fun getBorderColor(): Color = THEME.borderColor

    override fun getNameColor(): Color = THEME.nameColor

    private class OrbitShard(
        var orbitAngle: Float,
        val orbitRadiusScale: Float,
        val orbitSpeed: Float,
        val pos: Vector2f,
        var facingDeg: Float,
        var spinDeg: Float,
        var target: CombatEntityAPI? = null,
        var strikeTimer: Float = 0f,
        var lease: SpriteLease? = null,
    )

    private class ShardOrbitListener(
        private val ship: ShipAPI,
        private val engine: CombatEngineAPI,
    ) : AdvanceableListener {

        private val shards = ArrayList<OrbitShard>(MAX_SHARDS)
        private var regenTimer: Float = 0f
        private var scanTimer: Float = 0f
        private var initialized: Boolean = false

        override fun advance(amount: Float) {
            if (ship.isHulk || !ship.isAlive || !engine.isEntityInPlay(ship)) {
                releaseAll()
                ship.removeListener(this)
                return
            }
            if (engine.isPaused || amount <= 0f) return

            if (!initialized) {
                initialized = true
                repeat(MAX_SHARDS) { idx ->
                    spawnOrbitShard(idx * (360f / MAX_SHARDS))
                }
            }

            if (shards.size < MAX_SHARDS && !ship.fluxTracker.isOverloaded) {
                regenTimer += amount
                if (regenTimer >= REGEN_INTERVAL) {
                    regenTimer -= REGEN_INTERVAL
                    spawnOrbitShard(Random.nextFloat() * 360f)
                }
            } else {
                regenTimer = 0f
            }

            scanTimer += amount
            if (scanTimer >= 0.14f) {
                scanTimer = 0f
                assignTargets()
            }

            val visual = CrystalShipVisualState.peek(ship)
            val precipitate = (visual?.stanceBlend ?: 0f) > 0.5f
            val coreCol = if (precipitate) CrystalPalette.ENTROPY_CORE else CrystalPalette.CHILL_CORE
            val fringeCol = if (precipitate) SHARD_PRECIPITATE_COLOR else SHARD_CONDENSED_COLOR
            val baseOrbit = ship.collisionRadius + 24f

            val it = shards.iterator()
            while (it.hasNext()) {
                val shard = it.next()
                val consumed = updateShard(shard, amount, baseOrbit, precipitate, coreCol, fringeCol)
                if (consumed) {
                    shard.lease?.release(0f)
                    shard.lease = null
                    it.remove()
                }
            }
        }

        private fun spawnOrbitShard(initialAngleDeg: Float) {
            val baseOrbit = ship.collisionRadius + 24f
            val scale = 0.88f + Random.nextFloat() * 0.34f
            val rad = Math.toRadians(initialAngleDeg.toDouble())
            val pos = Vector2f(
                ship.location.x + cos(rad).toFloat() * baseOrbit * scale,
                ship.location.y + sin(rad).toFloat() * baseOrbit * scale,
            )
            val lease = PooledCombatVfx.checkoutSprite(
                engine = engine,
                key = SpriteLeaseKey(
                    layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
                    textureKey = "crystal_orbit_shard",
                    additive = true,
                    instanced = false,
                    capacity = 32,
                ),
                spec = SpriteLeaseSpec(
                    location = pos,
                    facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(initialAngleDeg),
                    spritePath = CrystalPalette.TEX_SHARD_HEX,
                    bindEmissive = true,
                    baseSizeHalfWidth = 5.0f,
                    baseSizeHalfHeight = 5.0f,
                    color = SHARD_CONDENSED_COLOR,
                    emissiveColor = CrystalPalette.CHILL_CORE,
                    glowPower = 0.24f,
                    alphaToEmissive = 1f,
                    isAdditionEmissive = true,
                    isIgnoreIllumination = true,
                ),
            )
            shards += OrbitShard(
                orbitAngle = initialAngleDeg,
                orbitRadiusScale = scale,
                orbitSpeed = (95f + Random.nextFloat() * 55f) * if (Random.nextBoolean()) 1f else -1f,
                pos = pos,
                facingDeg = initialAngleDeg,
                spinDeg = 180f + Random.nextFloat() * 140f,
                lease = lease,
            )
        }

        private fun assignTargets() {
            val idleShards = shards.filter { it.target == null }
            if (idleShards.isEmpty()) return

            val assignedEntities = shards.mapNotNullTo(HashSet()) { it.target }
            var shardIndex = 0

            val queryRange = ship.collisionRadius + INTERCEPT_RANGE
            // 优先拦截迫近导弹
            CombatGridQuery.forEachMissileInRange(engine, ship.location, queryRange, includeCollisionRadius = false) { missile ->
                if (shardIndex >= idleShards.size) return
                if (missile.owner == ship.owner || missile.isFading || missile.isExpired) return@forEachMissileInRange
                if (missile in assignedEntities) return@forEachMissileInRange
                idleShards[shardIndex++].target = missile
                assignedEntities += missile
            }

            if (shardIndex >= idleShards.size) return

            // 其次拦截近距敌方战机与贴身近战敌舰
            CombatGridQuery.forEachShipInRange(engine, ship.location, queryRange, includeCollisionRadius = true) { enemy ->
                if (shardIndex >= idleShards.size) return
                if (enemy.owner == ship.owner || !enemy.isAlive || enemy.isHulk || enemy.isPhased) return@forEachShipInRange
                val dist = MathUtils.getDistance(ship, enemy)
                if (enemy.isFighter && dist <= INTERCEPT_RANGE && enemy !in assignedEntities) {
                    idleShards[shardIndex++].target = enemy
                    assignedEntities += enemy
                } else if (!enemy.isFighter && dist <= SHIP_STRIKE_RANGE) {
                    idleShards[shardIndex++].target = enemy
                }
            }
        }

        private fun updateShard(
            shard: OrbitShard,
            amount: Float,
            baseOrbit: Float,
            precipitate: Boolean,
            coreCol: Color,
            fringeCol: Color,
        ): Boolean {
            val t = shard.target
            if (t != null) {
                if (!isTargetValid(t) || MathUtils.getDistance(ship.location, t.location) > ship.collisionRadius + INTERCEPT_RANGE + 140f) {
                    shard.target = null
                    shard.strikeTimer = 0f
                } else {
                    shard.strikeTimer += amount
                    val dx = t.location.x - shard.pos.x
                    val dy = t.location.y - shard.pos.y
                    val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                    val hitRadius = (t.collisionRadius * 0.65f).coerceAtLeast(14f)
                    if (dist <= hitRadius || shard.strikeTimer >= 1.25f) {
                        if (dist <= hitRadius + 24f) {
                            detonateOnTarget(t, shard.pos, precipitate, coreCol, fringeCol)
                        }
                        return true
                    }
                    val step = SHARD_SPEED * amount
                    shard.pos.x += (dx / dist) * step
                    shard.pos.y += (dy / dist) * step
                    shard.facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(
                        Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat(),
                    )
                }
            }

            if (shard.target == null) {
                shard.orbitAngle = (shard.orbitAngle + shard.orbitSpeed * amount) % 360f
                val rad = Math.toRadians(shard.orbitAngle.toDouble())
                val r = baseOrbit * shard.orbitRadiusScale
                val desiredX = ship.location.x + cos(rad).toFloat() * r
                val desiredY = ship.location.y + sin(rad).toFloat() * r
                val follow = (amount * 9f).coerceAtMost(1f)
                shard.pos.x += (desiredX - shard.pos.x) * follow
                shard.pos.y += (desiredY - shard.pos.y) * follow
                shard.facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(shard.facingDeg + shard.spinDeg * amount)
            }

            shard.lease?.let { lease ->
                lease.entity.setStateVanilla(shard.pos, shard.facingDeg)
                lease.entity.materialData.setColor(fringeCol)
                lease.entity.materialData.setEmissiveColor(coreCol)
                lease.entity.materialData.colorAlpha = 0.72f
                lease.entity.materialData.emissiveColorAlpha = 0.30f
            }
            return false
        }

        private fun detonateOnTarget(
            target: CombatEntityAPI,
            pos: Vector2f,
            precipitate: Boolean,
            coreCol: Color,
            fringeCol: Color,
        ) {
            when (target) {
                is MissileAPI -> {
                    engine.applyDamage(target, pos, MISSILE_DAMAGE, DamageType.ENERGY, 0f, false, false, ship, false)
                }
                is ShipAPI -> {
                    val dmg = if (target.isFighter) FIGHTER_DAMAGE else SHIP_DAMAGE
                    engine.applyDamage(target, pos, dmg, DamageType.ENERGY, 0f, false, false, ship, false)
                    if (!target.isFighter) {
                        CrystalStatusAccess.addChill(target, engine, SHIP_CHILL_STACKS)
                    }
                }
            }
            CrystalVfxPrimitives.spawnHexStarFlare(
                engine = engine,
                center = pos,
                baseAngleDeg = Random.nextFloat() * 60f,
                lengthStart = 28f,
                lengthEnd = 10f,
                width = 4.5f,
                duration = 0.22f,
                coreColor = if (precipitate) CrystalPalette.ENTROPY_CORE_ASTD else CrystalPalette.CHILL_CORE_ASTD,
                fringeColor = if (precipitate) CrystalPalette.ENTROPY_MAIN_ASTD else CrystalPalette.CHILL_MAIN_ASTD,
            )
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = pos,
                count = 4,
                speedMin = 40f,
                speedMax = 120f,
                sizeMin = 4f,
                sizeMax = 8f,
                coreColor = coreCol,
                fringeColor = fringeCol,
                fadeOut = 0.24f,
            )
        }

        private fun isTargetValid(entity: CombatEntityAPI): Boolean {
            if (!engine.isEntityInPlay(entity)) return false
            return when (entity) {
                is MissileAPI -> !entity.isExpired && !entity.isFading
                is ShipAPI -> entity.isAlive && !entity.isHulk && !entity.isPhased
                else -> false
            }
        }

        private fun releaseAll() {
            for (shard in shards) {
                shard.lease?.release(0f)
                shard.lease = null
            }
            shards.clear()
        }
    }
}
