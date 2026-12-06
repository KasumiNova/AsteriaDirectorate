package cn.kasuminova.astd.renderer.shader.runtime

import com.fs.starfarer.api.Global
import org.lwjgl.opengl.GL11

internal data class CachedShaderTexture(
    val textureId: Int,
    val originalWrapS: Int,
    val originalWrapT: Int,
)

internal class ShaderTextureCache {
    private val textures = HashMap<String, CachedShaderTexture>()
    private val warnedPaths = HashSet<String>()

    fun textureFor(path: String): CachedShaderTexture? {
        textures[path]?.let { return it }
        val sprite = Global.getSettings().getSprite(path)
        if (sprite == null || sprite.textureId == 0) {
            if (warnedPaths.add(path)) {
                log.warn("[ASTD] Shader 贴图未上传 GL，跳过对应绘制（path=$path，需在 onApplicationLoad 预加载）")
            }
            return null
        }
        if ((sprite.textureWidth < 1f || sprite.textureHeight < 1f) && warnedPaths.add(path)) {
            log.warn(
                "[ASTD] Shader 贴图被补齐到 2 的幂（texWidth=${sprite.textureWidth} texHeight=${sprite.textureHeight}），" +
                    "Repeat 采样会带入补齐区域（path=$path）",
            )
        }
        val textureId = sprite.textureId
        val wrapS: Int
        val wrapT: Int
        // 仅在首次缓存时读取该纹理的原始 wrap 参数，后续热路径直接内存复原。
        GL11.glPushAttrib(GL11.GL_TEXTURE_BIT)
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId)
            wrapS = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S)
            wrapT = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T)
        } finally {
            GL11.glPopAttrib()
        }
        val cached = CachedShaderTexture(textureId, wrapS, wrapT)
        textures[path] = cached
        return cached
    }

    fun clear() {
        textures.clear()
        warnedPaths.clear()
    }

    companion object {
        private val log = Global.getLogger(ShaderTextureCache::class.java)
    }
}
