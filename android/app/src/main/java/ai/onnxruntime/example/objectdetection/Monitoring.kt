package ai.onnxruntime.example.objectdetection

import kotlin.math.*

internal enum class HomeButton(val label: Int) {
    FLIP(R.string.home_flip), USB(R.string.ui_usb), MASK(R.string.gate_mask),
    BLACK(R.string.gate_black), SILENCE(R.string.ui_stop_alerts), FLOAT(R.string.ui_retarget)
}

internal data class Options(
    val hiddenButtons: Set<String> = emptySet(),
    val file: String = "yolov8n.onnx", val threshold: Int = 40, val front: Boolean = true,
    val fishing: Boolean = false, val sensitivity: Int = 4, val target: String = "person",
    val armed: Boolean = false, val vibrate: Boolean = true, val popup: Boolean = true,
    val remote: Boolean = false, val hook: String = "", val cooldown: Int = 30,
    val sms: Boolean = false, val simId: Int = -1, val recipient: String = "",
    val minimum: Int = 1, val confirm: Int = 3, val zone: Int = 100, val focus: Boolean = false,
    val backend: String = "GPU", val hd: Boolean = true,
    val ecoRate: Int = 10, val scene: String = "", val alertNames: Map<String, String> = emptyMap(),
    val gate: Boolean = false, val gateFps: Int = 2, val changePercent: Int = 20,
    val frontMask: Long = 0, val rearMask: Long = 0, val sleep: Boolean = false,
    val threads: Int = 3, val eco: Boolean = false, val background: Boolean = false
) {
    fun shows(button: HomeButton) = button.name !in hiddenButtons
    fun show(button: HomeButton, visible: Boolean) = copy(hiddenButtons =
        if (visible) hiddenButtons - button.name else hiddenButtons + button.name)

    val gated get() = gate && !fishing
    val mask get() = if (front) frontMask else rearMask
    val smallGpuModel get() = !fishing && eco && file == "swift.onnx"
    val gpuAsset get() = if (smallGpuModel) "gpu_swift.tflite" else "gpu640.tflite"
    val provider get() = if (smallGpuModel && backend == "GPU") "GPU"
        else if (!fishing && !eco && file == "yolov8n.onnx" && (backend == "XNNPACK" || backend == "NNAPI" || backend == "GPU" || backend == "GPU32")) backend else "CPU"
    val gpu get() = provider == "GPU" || provider == "GPU32"
    val stageSize get() = when(file) {
        "opt-chess.onnx" -> 416
        "opt-road.onnx" -> 320
        else -> 640
    }
    val pipeline get() = !eco && !fishing && (file in specialties || file == "hd640.onnx" || provider == "NNAPI" || gpu)
    val cpuThreads get() = if (eco) 1 else threads
    val cameraRate get() = if (eco) (if (ecoRate == 15) 15 else 10) else 30
    val intervalNs get() = if (eco) 1_650_000_000L / cameraRate else 0L
}

// Reset only the draft. Keep private destinations, model files and user labels intact.
internal fun Options.defaults(all: Boolean): Options {
    val base = Options(hook = hook, simId = simId, recipient = recipient, alertNames = alertNames, front = front)
    return if (all) base else base.copy(
        hiddenButtons = hiddenButtons, frontMask = frontMask, rearMask = rearMask, sleep = sleep, background = background,
        threads = threads, threshold = threshold, ecoRate = ecoRate, cooldown = cooldown,
        zone = zone, minimum = minimum, confirm = confirm, focus = focus, gateFps = gateFps
    )
}

internal fun validHook(value: String) =
    Regex("https://open\\.feishu\\.cn/open-apis/bot/v2/hook/[a-zA-Z0-9_-]{16,100}").matches(value)

internal class AlertGate {
    private var hits = 0
    private var last = -1L
    private var latched = false
    fun check(hit: Boolean, now: Long, seconds: Int, repeatWhilePresent: Boolean = false, required: Int = 3): Boolean {
        if (!hit) {
            hits = 0
            latched = false
            return false
        }
        hits = (hits + 1).coerceAtMost(required)
        if (hits < required || (latched && !repeatWhilePresent)) return false
        if (last >= 0 && now - last < seconds * 1000L) return false
        last = now
        latched = true
        return true
    }
}

internal data class AlertDecision(val standard: Boolean, val sms: Boolean)

internal class AlertPolicy {
    private val standardGate = AlertGate()
    private val smsGate = AlertGate()

    fun decide(o: Options, hit: Boolean, now: Long, inBackground: Boolean): AlertDecision {
        val active = o.armed && hit
        val frames = if (o.fishing) 3 else o.confirm
        val standard = standardGate.check(active, now, o.cooldown,
            repeatWhilePresent = o.background && inBackground && (o.popup || o.remote), required = frames)
        // Keep the charged SMS route edge-triggered, independently of periodic reminders.
        val sms = smsGate.check(active && o.sms, now, o.cooldown, required = frames)
        return AlertDecision(standard, sms)
    }
}

internal data class PointRatio(val x: Float, val y: Float)
internal data class Drift(val y: Float, val text: String, val bite: Boolean = false)

// Fixed camera. Match a small patch of the selected float along the vertical axis.
internal class FloatTracker {
    private var patch: IntArray? = null
    private var lost = 0
    private var moved = 0
    private var baseline = 0
    fun track(rgb: IntArray, w: Int, h: Int, mark: PointRatio, percent: Int): Drift {
        val x = (mark.x * w).roundToInt().coerceIn(3, w - 4)
        val y = (mark.y * h).roundToInt().coerceIn(4, h - 5)
        val reference = patch
        if (reference == null) {
            val pixels = IntArray(35) { rgb[(y + it / 5 - 3) * w + x + it % 5 - 2] }
            if (pixels.maxOf { distance(it, pixels[0]) } < 60)
                return Drift(mark.y, tr(R.string.ui_low_contrast_tap_where_the_float))
            patch = pixels
            baseline = y
            return Drift(mark.y, tr(R.string.ui_float_locked))
        }
        var best = Int.MAX_VALUE
        var pos = baseline
        for (row in max(3, baseline - h / 8)..min(h - 4, baseline + h / 5)) {
            var cost = abs(row - baseline) * 8
            for (i in reference.indices) {
                cost += distance(reference[i], rgb[(row + i / 5 - 3) * w + x + i % 5 - 2])
                if (cost >= best) break
            }
            if (cost < best) { best = cost; pos = row }
        }
        if (best > 35 * 115) {
            moved = 0
            lost++
            return Drift(mark.y, if (lost >= 8) tr(R.string.ui_float_lost_possible_submersion) else tr(R.string.ui_looking_for_float), lost >= 8)
        }
        lost = 0
        val dy = pos - baseline
        moved = if (abs(dy) * 100 >= percent * h) moved + 1 else 0
        val text = when {
            moved < 3 -> tr(R.string.ui_tracking_shift, dy * 100 / h)
            dy > 0 -> tr(R.string.ui_float_dipped_possible_bite)
            else -> tr(R.string.ui_float_rose_possible_bite)
        }
        return Drift(pos.toFloat() / h, text, moved >= 3)
    }

    private fun distance(a: Int, b: Int) = abs((a and 255) - (b and 255)) +
        abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a shr 16 and 255) - (b shr 16 and 255))
}
