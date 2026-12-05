package cn.kasuminova.astd.renderer.shader.base

sealed interface ShaderGeometrySpec {
    data class WorldQuad(val halfExtentWorld: Float) : ShaderGeometrySpec {
        init {
            require(halfExtentWorld.isFinite() && halfExtentWorld > 0f) {
                "Shader world quad halfExtentWorld must be a positive finite value"
            }
        }
    }

    data class OrientedQuad(val halfWidthWorld: Float, val halfHeightWorld: Float) : ShaderGeometrySpec {
        init {
            require(halfWidthWorld.isFinite() && halfWidthWorld > 0f) {
                "Shader oriented quad halfWidthWorld must be a positive finite value"
            }
            require(halfHeightWorld.isFinite() && halfHeightWorld > 0f) {
                "Shader oriented quad halfHeightWorld must be a positive finite value"
            }
        }
    }
}
