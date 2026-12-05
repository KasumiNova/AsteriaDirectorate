package cn.kasuminova.astd.renderer.crystal

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.SettingsAPI
import org.boxutil.manager.ShaderCore
import org.boxutil.manager.TextureManager
import org.boxutil.util.CalculateUtil
import org.boxutil.util.ShaderUtil
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import java.io.BufferedInputStream
import javax.imageio.ImageIO

data class CrystalGlTexture(
    val texId: Int,
    val width: Int,
    val height: Int,
    val uEnd: Float,
    val vEnd: Float,
)

data class CrystalHullRenderAssets(
    val baseSpritePath: String,
    val sdfTexture: CrystalGlTexture,
    val sdfPadPx: Int,
    val sdfMaxDistPx: Float,
    val glowTexture: CrystalGlTexture?,
    val crystalTexture: CrystalGlTexture?,
    val tipAnchors: List<CrystalTipAnchor>,
)

object CrystalShipAssetCache {

    const val TEX_PLATING_PACK = "graphics/fx/astd_crystal_plating_pack.png"
    const val TEX_VEIN_FLOW = "graphics/fx/astd_crystal_vein_flow.png"
    const val TEX_FLASH_STAR = "graphics/fx/astd_crystal_flash_star.png"
    const val TEX_FLASH_IMPACT = "graphics/fx/astd_crystal_flash_impact.png"
    const val TEX_SHATTER_RING = "graphics/fx/astd_crystal_shatter_ring.png"
    const val TEX_TRAIL_SIPHON = "graphics/fx/astd_crystal_trail_siphon.png"
    const val TEX_LATTICE_PHASE_ICON = "graphics/icons/hullsys/astd_hy_lattice_phase.png"

    const val SDF_PAD_PX = 24
    private const val SDF_MAX_DIST_PX = 24f
    private const val SDF_OUTSIDE_THRESHOLD = 0.11f

    private val log = Global.getLogger(CrystalShipAssetCache::class.java)
    private val hullAssets = HashMap<String, CrystalHullRenderAssets>()
    private val failedHulls = HashSet<String>()
    private val fxTextures = HashMap<String, CrystalGlTexture>()

    fun preloadSharedTextures() {
        val paths = listOf(
            TEX_PLATING_PACK,
            TEX_VEIN_FLOW,
            TEX_FLASH_STAR,
            TEX_FLASH_IMPACT,
            TEX_SHATTER_RING,
            TEX_TRAIL_SIPHON,
            TEX_LATTICE_PHASE_ICON,
        )
        val settings = Global.getSettings()
        for (path in paths) {
            try {
                settings.loadTexture(path)
            } catch (t: Throwable) {
                log.warn("[ASTD] 寒曜舰船共享贴图预加载失败：$path", t)
            }
        }
        preloadCrystalHullMasks(settings)
    }

    private fun preloadCrystalHullMasks(settings: SettingsAPI) {
        val hullSpecs = try {
            settings.allShipHullSpecs
        } catch (t: Throwable) {
            log.warn("[ASTD] 读取寒曜舰体规格列表失败，跳过战斗遮罩预加载", t)
            return
        }
        val maskPaths = LinkedHashSet<String>()
        for (spec in hullSpecs) {
            val hullId = spec.hullId ?: continue
            val isCrystal = hullId.startsWith("astd_hy_") || spec.builtInMods.contains("astd_hy_celestial_crystal")
            if (!isCrystal) continue
            val baseSprite = spec.spriteName ?: continue
            if (!baseSprite.startsWith("graphics/ships/") || !baseSprite.endsWith(".png")) continue
            val prefix = baseSprite.removeSuffix(".png")
            maskPaths += "${prefix}_glow.png"
            maskPaths += "${prefix}_crystal.png"
        }
        for (path in maskPaths) {
            try {
                settings.loadTexture(path)
            } catch (t: Throwable) {
                log.warn("[ASTD] 寒曜舰体战斗遮罩预加载失败：$path", t)
            }
        }
    }

    fun sharedFxTexture(path: String): CrystalGlTexture? {
        if (path.isBlank()) return null
        fxTextures[path]?.let { return it }
        val loaded = loadViaBoxUtil(path, repeatWrap = true) ?: return null
        fxTextures[path] = loaded
        return loaded
    }

    fun assetsFor(hullId: String, paths: CrystalShipLayerPaths): CrystalHullRenderAssets? {
        hullAssets[hullId]?.let { return it }
        if (hullId in failedHulls || paths.baseSpritePath.isBlank()) return null

        var sdfTexture: CrystalGlTexture? = null
        return try {
            sdfTexture = generateBoxUtilSdf(hullId, paths.baseSpritePath) ?: run {
                failedHulls += hullId
                return null
            }
            val glowTex = if (paths.glowSpritePath.isNotBlank()) {
                loadViaBoxUtil(paths.glowSpritePath, repeatWrap = false)
            } else {
                null
            }
            val crystalTex = if (paths.crystalSpritePath.isNotBlank()) {
                loadViaBoxUtil(paths.crystalSpritePath, repeatWrap = false)
            } else {
                null
            }
            val tipAnchors = if (paths.crystalSpritePath.isNotBlank()) {
                readAlphaChannel(paths.crystalSpritePath)?.let { crysAlpha ->
                    CrystalTipClusterer.extractAnchors(crysAlpha.alpha, crysAlpha.width, crysAlpha.height)
                }.orEmpty()
            } else {
                emptyList()
            }

            val created = CrystalHullRenderAssets(
                baseSpritePath = paths.baseSpritePath,
                sdfTexture = sdfTexture,
                sdfPadPx = SDF_PAD_PX,
                sdfMaxDistPx = SDF_MAX_DIST_PX,
                glowTexture = glowTex,
                crystalTexture = crystalTex,
                tipAnchors = tipAnchors,
            )
            hullAssets[hullId] = created
            log.info(
                "[ASTD] 寒曜舰体渲染资产初始化完成：hull=$hullId sdf=${sdfTexture.width}x${sdfTexture.height} " +
                    "tips=${tipAnchors.size}",
            )
            created
        } catch (t: Throwable) {
            sdfTexture?.let { GL11.glDeleteTextures(it.texId) }
            failedHulls += hullId
            log.warn("[ASTD] 寒曜舰体渲染资产初始化失败（hull=$hullId）", t)
            null
        }
    }

    private fun generateBoxUtilSdf(hullId: String, baseSpritePath: String): CrystalGlTexture? {
        val srcTex = loadViaBoxUtil(baseSpritePath, repeatWrap = false) ?: run {
            log.warn("[ASTD] 寒曜 SDF 生成失败：主贴图 BoxUtil 上传失败（hull=$hullId, path=$baseSpritePath）")
            return null
        }
        val srcW = srcTex.width
        val srcH = srcTex.height
        val step = CalculateUtil.getExponentPOTMin(maxOf(srcW, srcH)).coerceIn(6, 10).toByte()
        val preMult = 1f / SDF_MAX_DIST_PX

        val texture = if (ShaderCore.isSDFGenValid()) {
            val sdf = ShaderUtil.genSDF(
                srcTex.texId, GL11.GL_ALPHA, 0, 0, srcW, srcH,
                SDF_PAD_PX, SDF_PAD_PX, SDF_OUTSIDE_THRESHOLD, step,
                preMult, preMult, false,
            )
            if (sdf[0] <= 0) {
                log.warn("[ASTD] 寒曜 GPU SDF 生成失败（hull=$hullId）")
                return null
            }
            CrystalGlTexture(
                texId = sdf[0],
                width = sdf[1],
                height = sdf[2],
                uEnd = 1f,
                vEnd = 1f,
            )
        } else {
            val sdf = ShaderUtil.genLegacySDF(
                srcTex.texId, GL11.GL_ALPHA, 0, 0, srcW, srcH,
                SDF_PAD_PX, SDF_PAD_PX, SDF_OUTSIDE_THRESHOLD, step,
                preMult, preMult,
            )
            if (sdf[0] <= 0 || sdf[3] <= 0 || sdf[4] <= 0) {
                log.warn("[ASTD] 寒曜 Legacy SDF 生成失败（hull=$hullId）")
                return null
            }
            CrystalGlTexture(
                texId = sdf[0],
                width = sdf[1],
                height = sdf[2],
                uEnd = sdf[1].toFloat() / sdf[3].toFloat(),
                vEnd = sdf[2].toFloat() / sdf[4].toFloat(),
            )
        }

        applyTextureWrap(texture.texId, repeatWrap = false)
        return texture
    }

    private data class AlphaImage(val width: Int, val height: Int, val alpha: ByteArray)

    private fun readAlphaChannel(path: String): AlphaImage? {
        if (path.isBlank()) return null
        return try {
            Global.getSettings().openStream(path).use { stream ->
                val img = ImageIO.read(BufferedInputStream(stream)) ?: return null
                val w = img.width
                val h = img.height
                val alpha = ByteArray(w * h)
                val argb = IntArray(w)
                for (y in 0 until h) {
                    img.getRGB(0, y, w, 1, argb, 0, w)
                    val row = y * w
                    for (x in 0 until w) {
                        alpha[row + x] = ((argb[x] ushr 24) and 0xFF).toByte()
                    }
                }
                AlphaImage(w, h, alpha)
            }
        } catch (t: Throwable) {
            log.warn("[ASTD] 寒曜贴图读取失败：$path", t)
            null
        }
    }

    private fun loadViaBoxUtil(path: String, repeatWrap: Boolean): CrystalGlTexture? {
        if (path.isBlank()) return null
        return try {
            Global.getSettings().loadTexture(path)
            val result = if (TextureManager.haveTexture(path)) {
                val texId = TextureManager.getTexture(path)
                val sprite = Global.getSettings().getSprite(path)
                val w = sprite?.width?.toInt()?.coerceAtLeast(1) ?: 256
                val h = sprite?.height?.toInt()?.coerceAtLeast(1) ?: 256
                val uEnd = sprite?.textureWidth?.takeIf { it > 0f } ?: 1f
                val vEnd = sprite?.textureHeight?.takeIf { it > 0f } ?: 1f
                if (texId <= 0) return null
                CrystalGlTexture(texId, w, h, uEnd, vEnd)
            } else {
                val tex = TextureManager.loadTexture(path)
                if (tex[0] <= 0 || tex[2] <= 0 || tex[3] <= 0) {
                    log.warn("[ASTD] 寒曜贴图上传失败：$path")
                    return null
                }
                CrystalGlTexture(
                    texId = tex[0],
                    width = tex[4],
                    height = tex[5],
                    uEnd = tex[4].toFloat() / tex[2].toFloat(),
                    vEnd = tex[5].toFloat() / tex[3].toFloat(),
                )
            }
            applyTextureWrap(result.texId, repeatWrap)
            result
        } catch (t: Throwable) {
            log.warn("[ASTD] 寒曜贴图加载异常：$path", t)
            null
        }
    }

    private fun applyTextureWrap(texId: Int, repeatWrap: Boolean) {
        GL11.glPushAttrib(GL11.GL_TEXTURE_BIT)
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId)
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR)
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR)
            val wrap = if (repeatWrap) GL11.GL_REPEAT else GL12.GL_CLAMP_TO_EDGE
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, wrap)
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrap)
        } finally {
            GL11.glPopAttrib()
        }
    }
}
