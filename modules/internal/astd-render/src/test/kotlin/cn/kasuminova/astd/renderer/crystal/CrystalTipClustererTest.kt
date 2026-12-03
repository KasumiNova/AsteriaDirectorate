package cn.kasuminova.astd.renderer.crystal

import kotlin.test.Test
import kotlin.test.assertEquals

class CrystalTipClustererTest {

    @Test
    fun `extractAnchors clusters disconnected regions and filters small noise`() {
        val w = 20
        val h = 20
        val alpha = ByteArray(w * h)
        // 区域 A：4x5 块位于左上角 x=[2..5], y=[2..6] (20 像素)
        for (y in 2..6) {
            for (x in 2..5) {
                alpha[y * w + x] = 220.toByte()
            }
        }
        // 区域 B：5x4 块位于右下角 x=[12..16], y=[14..17] (20 像素)
        for (y in 14..17) {
            for (x in 12..16) {
                alpha[y * w + x] = 240.toByte()
            }
        }
        // 噪点：仅 4 像素，应被 minPixels=18 过滤
        alpha[0] = 255.toByte()
        alpha[1] = 255.toByte()
        alpha[w] = 255.toByte()
        alpha[w + 1] = 255.toByte()

        val anchors = CrystalTipClusterer.extractAnchors(alpha, w, h, alphaThreshold = 64, minPixels = 18)
            .sortedBy { it.localX }
        assertEquals(2, anchors.size)
        assertEquals(20, anchors[0].pixelCount)
        assertEquals(-6.0f, anchors[0].localX, 1e-4f) // meanX=4.0, halfW=10
        assertEquals(5.5f, anchors[0].localY, 1e-4f)  // meanY=4.5, halfH=10 => 10 - 4.5 = 5.5

        assertEquals(20, anchors[1].pixelCount)
        assertEquals(4.5f, anchors[1].localX, 1e-4f)  // meanX=14.5, halfW=10
        assertEquals(-6.0f, anchors[1].localY, 1e-4f) // meanY=16.0, halfH=10 => 10 - 16 = -6.0
    }
}
