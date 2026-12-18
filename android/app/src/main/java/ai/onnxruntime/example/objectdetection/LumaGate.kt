package ai.onnxruntime.example.objectdetection

import java.nio.ByteBuffer
import kotlin.math.abs

internal fun cellBit(x: Float, y: Float): Long =
    1L shl ((y * 8).toInt().coerceIn(0, 7) * 8 + (x * 8).toInt().coerceIn(0, 7))

// One bit per preview tile. Sample pixel centers in display order without creating RGB images.
internal fun sampleLuma(out: IntArray, data: ByteBuffer, rowStride: Int, pixelStride: Int,
    left: Int, top: Int, width: Int, height: Int, rotation: Int, mirror: Boolean, vw: Int, vh: Int) {
    val sw = if (rotation % 180 == 0) width else height
    val sh = if (rotation % 180 == 0) height else width
    val scale = maxOf(vw.toFloat() / sw, vh.toFloat() / sh)
    val base = data.position() + top * rowStride + left * pixelStride
    for (i in out.indices) {
        val u = ((i % 64 + .5f) / 64 - .5f) * vw / scale
        val v = ((i / 64 + .5f) / 64 - .5f) * vh / scale
        val x = (sw * .5f + if (mirror) -u else u).toInt().coerceIn(0, sw - 1)
        val y = (sh * .5f + v).toInt().coerceIn(0, sh - 1)
        val sx = when (rotation) { 90 -> y; 180 -> width - 1 - x; 270 -> width - 1 - y; else -> x }
        val sy = when (rotation) { 90 -> height - 1 - x; 180 -> height - 1 - y; 270 -> x; else -> y }
        out[i] = data.get(base + sy * rowStride + sx * pixelStride).toInt() and 255
    }
}

internal class LumaGate {
    private val previous = IntArray(4096)
    private val current = IntArray(4096)
    private val histogram = IntArray(511)
    var changedPercent = 0
        private set
    var remaining = 0
        private set
    private var last = -1L
    private var until = 0L

    // A short warm-up catches objects already present. Extend the burst for confirmed targets.
    fun allow(now: Long, rate: Int, mask: Long, percent: Int, tracking: Boolean,
              sample: (IntArray) -> Unit): Boolean {
        if (tracking) until = now + 5_000_000_000L
        if (last >= 0 && now >= last && now - last < 1_000_000_000L / rate) return now < until
        sample(current)
        // A small bright object must not shift the baseline of every static pixel.
        histogram.fill(0)
        var count = 0
        for (i in current.indices) if (mask and bits[i] == 0L) {
            histogram[current[i] - previous[i] + 255]++
            count++
        }
        var mid = (count + 1) / 2
        var bin = 0
        while (mid > histogram[bin]) mid -= histogram[bin++]
        // Limit global compensation so large scene cuts can still trigger the gate.
        val shift = (bin - 255).takeIf { abs(it) <= 50 } ?: 0
        var changed = 0
        for (i in current.indices) {
            if (mask and bits[i] == 0L && abs(current[i] - previous[i] - shift) >= 22) changed++
        }
        changedPercent = if (last < 0 || now < last) 0 else changed * 100 / count.coerceAtLeast(1)
        if (last < 0 || now < last || changedPercent >= percent) until = now + 5_000_000_000L
        remaining = ((until - now).coerceAtLeast(0L) + 999_999_999L).div(1_000_000_000L).toInt()
        last = now
        current.copyInto(previous)
        return now < until
    }

    private companion object {
        val bits = LongArray(4096) { 1L shl ((it / 512) * 8 + it % 64 / 8) }
    }
}
