package cn.kasuminova.astd.renderer.effect.arc

import cn.kasuminova.astd.renderer.shader.base.ShaderHandle
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformValue
import cn.kasuminova.astd.renderer.shader.domain.FlowingLightningArcShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.input.InputEventAPI
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * 通用流动电弧发射器的默认实现：
 * - 静态无回调路径直通一次性 Shader 提交，零插件追踪开销；
 * - 动态实体绑定或带抵达回调路径复用引擎级单实例追踪调度器。
 */
internal object EmpArcEmitterImpl : EmpArcEmitter {

    private const val TRACKER_KEY = "astd_emp_arc_tracker"
    private const val MIN_DURATION_SECONDS = 0.05f
    private val serialGenerator = AtomicLong(0L)
    private val log = Global.getLogger(EmpArcEmitterImpl::class.java)

    override fun spawnVisual(
        engine: CombatEngineAPI,
        from: Vector2f,
        fromEntity: CombatEntityAPI?,
        to: Vector2f,
        toEntity: CombatEntityAPI?,
        spec: EmpArcSpec,
        onArrive: ((Vector2f) -> Unit)?,
    ): EmpArcHandle {
        val seed = spec.seed ?: (Random.nextFloat() * 97.3f + 0.7f)
        val coreVec = colorToVec3(spec.coreColor)
        val mainVec = colorToVec3(spec.fringeColor)
        val deepVec = colorToVec3(spec.deepColor ?: EmpArcMath.deriveDeepColor(spec.fringeColor))
        val effectiveDuration = spec.durationSeconds.coerceAtLeast(MIN_DURATION_SECONDS)
        val arrivalDelay = EmpArcMath.arrivalDelaySeconds(effectiveDuration, spec.tailChase)

        // 静态极速路径：两端未绑定实体且无抵达回调，直接 emit，零插件与零追踪开销
        if (fromEntity == null && toEntity == null && onArrive == null) {
            val geom = EmpArcMath.computeGeometry(from.x, from.y, to.x, to.y, spec.thickness)
            FlowingLightningArcShader.emit(
                engine = engine,
                center = Vector2f(geom.centerX, geom.centerY),
                facing = geom.facingDeg,
                halfWidthWorld = geom.halfWidthWorld,
                halfHeightWorld = geom.halfHeightWorld,
                aspect = geom.aspect,
                durationSeconds = spec.durationSeconds,
                seed = seed,
                arcAmp = spec.arcAmp,
                tailChase = spec.tailChase,
                branchIntensity = spec.branchIntensity,
                intensity = spec.intensity,
                coreColor = coreVec,
                mainColor = mainVec,
                deepColor = deepVec,
                layer = spec.layer,
                renderOrder = spec.renderOrder,
            )
            return StaticArcHandle(arrivalDelay)
        }

        val fromLocal = fromEntity?.takeIf { isEntityTrackable(engine, it) }?.let { entity ->
            EmpArcMath.toEntityLocalOffset(from, entity.location, entity.facing)
        }
        val toLocal = toEntity?.takeIf { isEntityTrackable(engine, it) }?.let { entity ->
            EmpArcMath.toEntityLocalOffset(to, entity.location, entity.facing)
        }

        val instanceId = "astd_emp_arc:${serialGenerator.incrementAndGet()}"
        val entry = ActiveArcEntry(
            instanceId = instanceId,
            fromEntity = fromEntity,
            fromLocal = fromLocal,
            lastFrom = Vector2f(from),
            toEntity = toEntity,
            toLocal = toLocal,
            lastTo = Vector2f(to),
            spec = spec,
            seed = seed,
            coreColor = coreVec,
            mainColor = mainVec,
            deepColor = deepVec,
            arrivalDelay = arrivalDelay,
            onArrive = onArrive,
        )

        val tracker = ensureTracker(engine)
        entry.submitFrame(engine, tracker.scratchCenter)
        tracker.register(entry)
        return TrackedArcHandle(entry, tracker)
    }

    private fun ensureTracker(engine: CombatEngineAPI): EmpArcTrackingPlugin {
        val existing = engine.customData[TRACKER_KEY] as? EmpArcTrackingPlugin
        if (existing != null) return existing
        val created = EmpArcTrackingPlugin()
        engine.customData[TRACKER_KEY] = created
        engine.addPlugin(created)
        return created
    }

    private fun isEntityTrackable(engine: CombatEngineAPI, entity: CombatEntityAPI): Boolean {
        if (!engine.isEntityInPlay(entity)) return false
        if (entity is ShipAPI && (!entity.isAlive || entity.isHulk)) return false
        return entity.location != null
    }

    private fun colorToVec3(color: Color): ShaderUniformValue.Vec3 = ShaderUniformValue.Vec3(
        color.red / 255f,
        color.green / 255f,
        color.blue / 255f,
    )

    private class StaticArcHandle(
        override val arrivalDelaySeconds: Float,
    ) : EmpArcHandle {
        override val isActive: Boolean = false

        override fun cancel(engine: CombatEngineAPI) {
            // 一次性静态提交无追踪句柄，按既定寿命自然结束
        }
    }

    private class TrackedArcHandle(
        private val entry: ActiveArcEntry,
        private val tracker: EmpArcTrackingPlugin,
    ) : EmpArcHandle {
        override val arrivalDelaySeconds: Float
            get() = entry.arrivalDelay

        override val isActive: Boolean
            get() = !entry.finished

        override fun cancel(engine: CombatEngineAPI) {
            tracker.cancelEntry(engine, entry)
        }
    }

    private class ActiveArcEntry(
        val instanceId: String,
        val fromEntity: CombatEntityAPI?,
        val fromLocal: Vector2f?,
        val lastFrom: Vector2f,
        val toEntity: CombatEntityAPI?,
        val toLocal: Vector2f?,
        val lastTo: Vector2f,
        val spec: EmpArcSpec,
        val seed: Float,
        val coreColor: ShaderUniformValue.Vec3,
        val mainColor: ShaderUniformValue.Vec3,
        val deepColor: ShaderUniformValue.Vec3,
        val arrivalDelay: Float,
        val onArrive: ((Vector2f) -> Unit)?,
    ) {
        var elapsed: Float = 0f
        var arrived: Boolean = false
        var finished: Boolean = false
        var shaderHandle: ShaderHandle? = null

        fun syncEndpoints(engine: CombatEngineAPI) {
            if (fromEntity != null && fromLocal != null && isEntityTrackable(engine, fromEntity)) {
                EmpArcMath.fromEntityLocalOffset(fromLocal, fromEntity.location, fromEntity.facing, lastFrom)
            }
            if (toEntity != null && toLocal != null && isEntityTrackable(engine, toEntity)) {
                EmpArcMath.fromEntityLocalOffset(toLocal, toEntity.location, toEntity.facing, lastTo)
            }
        }

        fun submitFrame(engine: CombatEngineAPI, scratchCenter: Vector2f) {
            val geom = EmpArcMath.computeGeometry(lastFrom.x, lastFrom.y, lastTo.x, lastTo.y, spec.thickness)
            scratchCenter.set(geom.centerX, geom.centerY)
            shaderHandle = FlowingLightningArcShader.upsert(
                engine = engine,
                instanceId = instanceId,
                center = scratchCenter,
                facing = geom.facingDeg,
                halfWidthWorld = geom.halfWidthWorld,
                halfHeightWorld = geom.halfHeightWorld,
                aspect = geom.aspect,
                durationSeconds = spec.durationSeconds,
                seed = seed,
                arcAmp = spec.arcAmp,
                tailChase = spec.tailChase,
                branchIntensity = spec.branchIntensity,
                intensity = spec.intensity,
                coreColor = coreColor,
                mainColor = mainColor,
                deepColor = deepColor,
                layer = spec.layer,
                renderOrder = spec.renderOrder,
            )
        }

        fun retireShader(engine: CombatEngineAPI) {
            shaderHandle?.let { FlowingLightningArcShader.remove(engine, it) }
            shaderHandle = null
        }
    }

    private class EmpArcTrackingPlugin : BaseEveryFrameCombatPlugin() {

        private val entries = ArrayList<ActiveArcEntry>(32)
        private var advancing: Boolean = false
        val scratchCenter = Vector2f()

        fun register(entry: ActiveArcEntry) {
            entries += entry
        }

        fun cancelEntry(engine: CombatEngineAPI, entry: ActiveArcEntry) {
            if (entry.finished) return
            entry.finished = true
            entry.retireShader(engine)
            if (!advancing) {
                val idx = entries.indexOf(entry)
                if (idx >= 0) {
                    swapRemoveAt(idx)
                }
            }
        }

        override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
            val engine = Global.getCombatEngine() ?: return
            if (engine.isPaused || entries.isEmpty()) return

            val dt = amount.coerceAtLeast(0f)
            advancing = true
            try {
                var index = 0
                while (index < entries.size) {
                    val entry = entries[index]
                    if (entry.finished) {
                        swapRemoveAt(index)
                        continue
                    }

                    entry.elapsed += dt
                    entry.syncEndpoints(engine)

                    if (!entry.arrived && entry.elapsed >= entry.arrivalDelay) {
                        entry.arrived = true
                        val callback = entry.onArrive
                        if (callback != null) {
                            try {
                                callback.invoke(Vector2f(entry.lastTo))
                            } catch (e: Throwable) {
                                log.error("[ASTD] 流动电弧抵达回调执行异常: id=${entry.instanceId}", e)
                            }
                        }
                        if (entry.finished) {
                            swapRemoveAt(index)
                            continue
                        }
                    }

                    val effectiveDuration = entry.spec.durationSeconds.coerceAtLeast(MIN_DURATION_SECONDS)
                    if (entry.elapsed >= effectiveDuration) {
                        entry.finished = true
                        entry.retireShader(engine)
                        swapRemoveAt(index)
                        continue
                    }

                    entry.submitFrame(engine, scratchCenter)
                    index++
                }
            } finally {
                advancing = false
            }
        }

        private fun swapRemoveAt(index: Int) {
            val lastIndex = entries.size - 1
            if (index != lastIndex) {
                entries[index] = entries[lastIndex]
            }
            entries.removeAt(lastIndex)
        }
    }
}
