package cn.kasuminova.astd.renderer.effect.arc

import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import org.lwjgl.util.vector.Vector2f

/**
 * 通用高性能流动电弧发射接口。
 */
interface EmpArcEmitter {

    fun spawnVisual(
        engine: CombatEngineAPI,
        from: Vector2f,
        fromEntity: CombatEntityAPI? = null,
        to: Vector2f,
        toEntity: CombatEntityAPI? = null,
        spec: EmpArcSpec = EmpArcSpec(),
        onArrive: ((Vector2f) -> Unit)? = null,
    ): EmpArcHandle
}
