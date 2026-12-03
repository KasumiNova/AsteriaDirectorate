package cn.kasuminova.astd.renderer.crystal

data class CrystalTipAnchor(
    val localX: Float,
    val localY: Float,
    val pixelCount: Int,
)

object CrystalTipClusterer {

    /**
     * 对端点水晶蒙版执行四邻域连通域聚类，返回贴图局部坐标（向右 +X，向舰首 +Y，原点为贴图中心）。
     */
    fun extractAnchors(
        alphaBytes: ByteArray,
        width: Int,
        height: Int,
        alphaThreshold: Int = 64,
        minPixels: Int = 18,
    ): List<CrystalTipAnchor> {
        require(width > 0 && height > 0) { "Dimensions must be positive" }
        require(alphaBytes.size >= width * height) { "Alpha buffer shorter than width*height" }

        val visited = BooleanArray(width * height)
        val queue = IntArray(width * height)
        val anchors = ArrayList<CrystalTipAnchor>(8)
        val halfW = width * 0.5f
        val halfH = height * 0.5f

        for (y in 0 until height) {
            for (x in 0 until width) {
                val startIdx = y * width + x
                if (visited[startIdx] || (alphaBytes[startIdx].toInt() and 0xFF) < alphaThreshold) continue

                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                visited[startIdx] = true
                var sumX = 0.0
                var sumY = 0.0
                var count = 0

                while (head < tail) {
                    val cur = queue[head++]
                    val cx = cur % width
                    val cy = cur / width
                    sumX += cx + 0.5
                    sumY += cy + 0.5
                    count++

                    if (cx > 0) tail = enqueueIfLit(cur - 1, alphaBytes, alphaThreshold, visited, queue, tail)
                    if (cx + 1 < width) tail = enqueueIfLit(cur + 1, alphaBytes, alphaThreshold, visited, queue, tail)
                    if (cy > 0) tail = enqueueIfLit(cur - width, alphaBytes, alphaThreshold, visited, queue, tail)
                    if (cy + 1 < height) tail = enqueueIfLit(cur + width, alphaBytes, alphaThreshold, visited, queue, tail)
                }

                if (count >= minPixels) {
                    val imgX = (sumX / count).toFloat()
                    val imgY = (sumY / count).toFloat()
                    anchors += CrystalTipAnchor(
                        localX = imgX - halfW,
                        localY = halfH - imgY,
                        pixelCount = count,
                    )
                }
            }
        }
        return anchors
    }

    private fun enqueueIfLit(
        idx: Int,
        alphaBytes: ByteArray,
        threshold: Int,
        visited: BooleanArray,
        queue: IntArray,
        tail: Int,
    ): Int {
        if (visited[idx]) return tail
        if ((alphaBytes[idx].toInt() and 0xFF) < threshold) return tail
        visited[idx] = true
        queue[tail] = idx
        return tail + 1
    }
}
