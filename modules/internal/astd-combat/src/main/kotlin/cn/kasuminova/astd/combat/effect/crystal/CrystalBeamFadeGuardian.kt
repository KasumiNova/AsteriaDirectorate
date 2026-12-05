package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.renderer.shader.base.ShaderHandle
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformValue
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.input.InputEventAPI
import org.lwjgl.util.vector.Vector2f

internal data class CrystalBeamMuzzleSustainSpec(
    val instanceId: String,
    val halfWidthWorld: Float,
    val intensity: Float = CrystalMuzzleFireShader.DEFAULT_SUSTAIN_INTENSITY,
    val coreColor: ShaderUniformValue.Vec3 = CrystalMuzzleFireShader.CHILL_CORE,
    val mainColor: ShaderUniformValue.Vec3 = CrystalMuzzleFireShader.CHILL_MAIN,
    val deepColor: ShaderUniformValue.Vec3 = CrystalMuzzleFireShader.CHILL_DEEP,
)

internal class CrystalBeamFadeEntry(
    val instanceId: String,
    private val muzzleSustain: CrystalBeamMuzzleSustainSpec? = null,
    private val fadeDuration: Float = DEFAULT_FADE_DURATION,
    private val upsertShader: (
        engine: CombatEngineAPI,
        instanceId: String,
        center: Vector2f,
        facing: Float,
        halfWidthWorld: Float,
        halfHeightWorld: Float,
        aspect: Float,
        beamWidth: Float,
        intensity: Float,
    ) -> ShaderHandle,
    private val removeShader: (engine: CombatEngineAPI, handle: ShaderHandle) -> Unit,
    private val onFinished: (() -> Unit)? = null,
) {
    private val lastFrom = Vector2f()
    private val lastTo = Vector2f()
    private val lastCenter = Vector2f()
    private var lastFacing: Float = 0f
    private var lastHalfWidth: Float = 0f
    private var lastHalfHeight: Float = 0f
    private var lastAspect: Float = 1f
    private var lastBeamWidth: Float = 1f
    private var lastIntensity: Float = 0f
    private var lastMuzzleAlpha: Float = 0f
    private var handle: ShaderHandle? = null
    private var muzzleHandle: ShaderHandle? = null
    private var hasValidFrame: Boolean = false
    private var touched: Boolean = true
    private var fadingOut: Boolean = false
    private var fadeElapsed: Float = 0f
    private var finished: Boolean = false

    val isActive: Boolean get() = !finished && !fadingOut

    fun updateActiveFrame(
        engine: CombatEngineAPI,
        from: Vector2f,
        to: Vector2f,
        center: Vector2f,
        facing: Float,
        halfWidthWorld: Float,
        halfHeightWorld: Float,
        aspect: Float,
        beamWidth: Float,
        intensity: Float,
        muzzleAlpha: Float,
    ) {
        if (finished || fadingOut) return
        lastFrom.set(from)
        lastTo.set(to)
        lastCenter.set(center)
        lastFacing = facing
        lastHalfWidth = halfWidthWorld
        lastHalfHeight = halfHeightWorld
        lastAspect = aspect
        lastBeamWidth = beamWidth
        lastIntensity = intensity
        lastMuzzleAlpha = muzzleAlpha.coerceIn(0f, 1f)
        hasValidFrame = true
        touched = true

        handle = upsertShader(
            engine,
            instanceId,
            lastCenter,
            facing,
            halfWidthWorld,
            halfHeightWorld,
            aspect,
            beamWidth,
            intensity,
        )
        syncMuzzleSustain(engine, lastMuzzleAlpha)
    }

    fun finishOrFadeOut(engine: CombatEngineAPI) {
        if (finished) return
        if (!hasValidFrame || lastIntensity <= IMMEDIATE_RETIRE_INTENSITY) {
            retireNow(engine)
            return
        }
        fadingOut = true
    }

    internal fun tickFromGuardian(engine: CombatEngineAPI, amount: Float): Boolean {
        if (finished) return true

        if (!fadingOut) {
            if (touched) {
                touched = false
                return false
            }
            if (!hasValidFrame || lastIntensity <= IMMEDIATE_RETIRE_INTENSITY) {
                retireNow(engine)
                return true
            }
            fadingOut = true
        }

        fadeElapsed += amount.coerceAtLeast(0f)
        val u = (fadeElapsed / fadeDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        if (u >= 1f) {
            retireNow(engine)
            return true
        }

        val fade = 1f - u
        val fadeBrightness = fade * fade
        val fadeIntensity = lastIntensity * fadeBrightness
        val fadeBeamWidth = (lastBeamWidth * (0.10f + 0.90f * fade)).coerceAtLeast(MIN_FADE_WIDTH)

        handle = upsertShader(
            engine,
            instanceId,
            lastCenter,
            lastFacing,
            lastHalfWidth,
            lastHalfHeight,
            lastAspect,
            fadeBeamWidth,
            fadeIntensity,
        )
        syncMuzzleSustain(engine, lastMuzzleAlpha * fadeBrightness)
        return false
    }

    private fun syncMuzzleSustain(engine: CombatEngineAPI, alpha: Float) {
        val spec = muzzleSustain ?: return
        muzzleHandle = CrystalMuzzleFireShader.upsertSustain(
            engine = engine,
            instanceId = spec.instanceId,
            muzzle = lastFrom,
            facingDeg = lastFacing,
            halfWidthWorld = spec.halfWidthWorld,
            alpha = alpha.coerceIn(0f, 1f),
            intensity = spec.intensity,
            coreColor = spec.coreColor,
            mainColor = spec.mainColor,
            deepColor = spec.deepColor,
        )
    }

    private fun retireNow(engine: CombatEngineAPI) {
        if (finished) return
        finished = true
        handle?.let { removeShader(engine, it) }
        handle = null
        muzzleHandle?.let { CrystalMuzzleFireShader.remove(engine, it) }
        muzzleHandle = null
        onFinished?.invoke()
    }

    companion object {
        const val DEFAULT_FADE_DURATION = 0.24f
        private const val MIN_FADE_WIDTH = 0.08f
        private const val IMMEDIATE_RETIRE_INTENSITY = 0.08f
    }
}

internal class CrystalBeamFadeGuardian private constructor() : BaseEveryFrameCombatPlugin() {

    private val entries = ArrayList<CrystalBeamFadeEntry>(16)

    fun register(entry: CrystalBeamFadeEntry) {
        entries += entry
    }

    override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
        val engine = Global.getCombatEngine() ?: return
        if (engine.isPaused || entries.isEmpty()) return

        val it = entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.tickFromGuardian(engine, amount)) {
                it.remove()
            }
        }
    }

    companion object {
        private const val ENGINE_KEY = "astd_crystal_beam_fade_guardian"

        fun ensure(engine: CombatEngineAPI): CrystalBeamFadeGuardian {
            val existing = engine.customData[ENGINE_KEY] as? CrystalBeamFadeGuardian
            if (existing != null) return existing
            val created = CrystalBeamFadeGuardian()
            engine.customData[ENGINE_KEY] = created
            engine.addPlugin(created)
            return created
        }
    }
}
