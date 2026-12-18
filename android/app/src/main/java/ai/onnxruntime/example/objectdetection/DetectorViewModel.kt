package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.OrtEnvironment
import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.Locale

internal data class CameraState(
    val options: Options = Options(), val files: List<String> = emptyList(),
    val status: String = tr(R.string.ui_loading_model), val loading: Boolean = true, val issue: String = "",
    val model: String = "", val labels: List<String> = emptyList(),
    val waiting: Boolean = false, val change: Int = 0, val burstSeconds: Int = 0, val following: Boolean = false,
    val matches: Int = 0, val events: List<String> = emptyList(),
    val boxes: List<OverlayDetection> = emptyList(), val timing: FrameTiming = FrameTiming(0.0),
    val fps: Double = 0.0, val previewFps: Double = 0.0, val dropped: Int = 0,
    val stream: String = "", val logs: String = "", val mark: PointRatio? = null,
    val drift: Drift? = null, val conversion: String = "", val delivery: String = ""
)

internal class DetectorViewModel(private val app: Application) : AndroidViewModel(app) {
    val motion = MotionController()
    private val prefs = Preferences(app)
    private val mutable = MutableStateFlow(CameraState(options = prefs.read()))
    val state = mutable.asStateFlow()
    private val logs = AppLogBuffer(100)
    private val generation = AtomicInteger()
    private val detector = ObjectDetector()
    private val lock = Mutex()
    private var engine: Engine? = null
    @Volatile var draft: Options? = null
    private lateinit var env: OrtEnvironment
    private var buffer: FrameBuffer? = null
    private val hdSpare = java.util.concurrent.atomic.AtomicReference<FrameBuffer?>()
    private var tracker = FloatTracker()
    @Volatile var inBackground = false
    val options = state.map { it.options }.distinctUntilChanged()
    private var alerts = AlertPolicy()
    private var alertTarget: Options? = null
    private var epoch = -1
    val completed = java.util.concurrent.atomic.AtomicLong()
    val received = java.util.concurrent.atomic.AtomicLong()
    private var frames = 0
    private var start = 0L
    private var previous = 0L
    private var skipped = 0

    init {
        applyOptions(state.value.options)
        viewModelScope.coroutineContext.job.invokeOnCompletion {
            motion.close()
            Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable {
                try { engine?.close() } finally { if (::env.isInitialized) env.close() }
            })
        }
    }

    fun applyOptions(settings: Options, uri: Uri? = null) {
        motion.disconnect()
        mutable.update { it.copy(loading = true, waiting = false, issue = "", boxes = emptyList(), matches = 0, mark = null, drift = null) }
        generation.incrementAndGet()
        viewModelScope.launch(Dispatchers.IO) {
            lock.withLock {
                var imported: File? = null
                try {
                    if (!::env.isInitialized) env = OrtEnvironment.getEnvironment()
                    var o = settings
                    var importStatus = ""
                    if (uri != null) {
                        require(uri.scheme == "content") { tr(R.string.ui_grant_file_access_in_the_system) }
                        val name = app.contentResolver.query(uri, arrayOf("_display_name"), null, null, null)?.use {
                            if (it.moveToFirst()) it.getString(0) else null
                        } ?: uri.lastPathSegment.orEmpty()
                        require(name.endsWith(".onnx", true) || name.endsWith(".ort", true)) { tr(R.string.ui_choose_an_onnx_or_ort_file) }
                        val safe = name.replace(Regex("[^\\p{L}\\p{N}_.-]"), "_").takeLast(52)
                        val file = File(app.filesDir, "user-${System.currentTimeMillis()}-$safe")
                        imported = file
                        requireNotNull(app.contentResolver.openInputStream(uri)).use { input ->
                            file.outputStream().use { out ->
                                val chunk = ByteArray(65536)
                                var total = 0
                                while (true) {
                                    val n = input.read(chunk)
                                    if (n < 0) break
                                    total += n
                                    require(total <= 64 * 1024 * 1024) { tr(R.string.ui_model_exceeds_64_mib) }
                                    out.write(chunk, 0, n)
                                }
                            }
                        }
                        o = o.selectFile(file.name)
                    }
                    val old = state.value.options
                    if (imported != null) {
                        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(imported.readBytes())
                            .joinToString("") { "%02x".format(it) }
                        val known = catalog.firstOrNull { it.sha == digest }
                        val expected = catalog.firstOrNull { imported!!.name.endsWith("-" + it.file, ignoreCase = true) }
                        require(expected == null || known == expected) { tr(R.string.ui_model_verification_failed_download_it_again) }
                        if (known != null) log(tr(R.string.ui_verified, known.name, known.source))
                    }
                    val source = imported
                    if (source != null) {
                        importStatus = if (source.name.endsWith(".onnx", true)) {
                            mutable.update { it.copy(status = tr(R.string.ui_optimizing_and_comparing_outputs)) }
                            Engine.load(app, env, o).use { original ->
                                try {
                                    val optimized = ModelConverter.convert(app, env, o, original, false)
                                    try {
                                        // Both files live in private storage. Replace only the new import copy.
                                        android.system.Os.rename(optimized.path, source.path)
                                    } finally { optimized.delete() }
                                    tr(R.string.ui_onnx_optimized_and_test_output_verified)
                                } catch (e: Exception) {
                                    log(tr(R.string.ui_optimization_incomplete, e.message?.take(100)))
                                    tr(R.string.ui_optimization_failed_keeping_the_original)
                                }
                            }
                        } else tr(R.string.ui_ort_loaded_no_conversion_needed)
                    }
                    val changed = engine == null || o.file != old.file || o.cpuThreads != old.cpuThreads || o.provider != old.provider
                    val active = if (!changed) requireNotNull(engine) else try {
                        Engine.load(app, env, o)
                    } catch (e: Exception) {
                        if (o.provider == "CPU") throw e
                        log(tr(R.string.ui_failed_to_start_using_cpu, o.provider, e.message?.take(140)))
                        o = o.copy(backend = "CPU")
                        Engine.load(app, env, o)
                    }
                    if (changed) {
                        val prior = engine
                        engine = active
                        imported = null
                        prior?.close()
                        log(active.details)
                    }
                    if (uri != null) o = o.copy(armed = false, sms = false, remote = false, fishing = false, focus = false, minimum = 1, zone = 100, confirm = 3)
                    if (o.target !in active.labels) o = o.copy(target = active.labels.first(), armed = false)
                    if (source != null) {
                        importStatus += if (ModelClassMetadataParser.fromMetadata(active.session.metadata.customMetadata).isEmpty())
                            tr(R.string.ui_no_names_metadata_check_inferred_classes) else tr(R.string.ui_classes_loaded, active.labels.size)
                        log(importStatus)
                    }
                    draft = null
                    prefs.save(o)
                    val files = app.filesDir.list().orEmpty().filter { it.startsWith("user-") }.sortedDescending()
                    mutable.update { it.copy(options = o, labels = active.labels, model = active.details,
                        files = files, loading = false, status = "", delivery = "", conversion = importStatus) }
                } catch (e: Exception) {
                    imported?.delete()
                    val message = tr(R.string.ui_load_failed, e.message?.take(200))
                    mutable.update { it.copy(loading = false, issue = message, status = if (engine == null) message else "") }
                    log(message)
                }
            }
        }
    }

    fun log(message: String) {
        Log.i("ORTObjectDetection", message)
        logs.add(message)
        mutable.update { it.copy(logs = logs.copyText()) }
    }
    fun clearEvents() { mutable.update { it.copy(events = emptyList()) } }
    fun clearLogs() { logs.clear(); mutable.update { it.copy(logs = "") } }
    fun error(stage: String, e: Exception) {
        motion.disconnect()
        val message = "$stage · ${e.message ?: e.javaClass.simpleName}"
        log(message)
        mutable.update { it.copy(status = message, boxes = emptyList()) }
    }
    fun stopPreview() {
        motion.disconnect()
        generation.incrementAndGet()
        mutable.update { it.copy(boxes = emptyList(), matches = 0, fps = 0.0, previewFps = 0.0, mark = null, drift = null) }
    }
    fun select(p: PointRatio?) {
        mutable.update { it.copy(mark = p, drift = null) }
        generation.incrementAndGet()
    }
    fun previewRate(rate: Double) = mutable.update { it.copy(previewFps = rate) }
    fun saveMask(mask: Long) {
        if (mask == -1L || state.value.loading) return
        val o = state.value.options
        if (o.mask == mask) return
        val next = if (o.front) o.copy(frontMask = mask) else o.copy(rearMask = mask)
        generation.incrementAndGet()
        prefs.save(next)
        mutable.update { it.copy(options = next, boxes = emptyList(), matches = 0, waiting = false) }
    }

    fun flipCamera() {
        val current = state.value
        if (current.loading) return
        val next = current.options.copy(front = !current.options.front)
        motion.disconnect()
        generation.incrementAndGet()
        prefs.save(next)
        mutable.update { it.copy(options = next, boxes = emptyList(), matches = 0, mark = null, drift = null) }
    }
    fun stopBackground() {
        draft = draft?.copy(background = false)
        val options = state.value.options.copy(background = false)
        prefs.save(options)
        mutable.update { it.copy(options = options) }
    }

    fun convert(ort: Boolean) {
        if (state.value.loading) return
        mutable.update { it.copy(loading = true, issue = "", conversion = "") }
        viewModelScope.launch(Dispatchers.IO) {
            lock.withLock {
                try {
                    val file = ModelConverter.convert(app, env, state.value.options, requireNotNull(engine), ort)
                    log(tr(R.string.ui_conversion_and_test_passed, file.name))
                    mutable.update { it.copy(files = listOf(file.name) + it.files, conversion = tr(R.string.ui_verified_and_added, file.name.substringAfter('-').substringAfter('-')), loading = false) }
                } catch (e: Exception) {
                    mutable.update { it.copy(loading = false, issue = tr(R.string.ui_conversion_failed, e.message?.take(160))) }
                }
            }
        }
    }

    fun export(uri: Uri) {
        val file = state.value.options.file
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val input = if (isBundled(file)) app.assets.open(file) else File(app.filesDir, file).inputStream()
                input.use { source -> requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).use { source.copyTo(it) } }
                mutable.update { it.copy(conversion = tr(R.string.ui_saved_to_the_selected_location)) }
            } catch (e: Exception) {
                mutable.update { it.copy(issue = tr(R.string.ui_save_failed, e.message)) }
            }
        }
    }

    private fun notify(o: Options, text: String, decision: AlertDecision) {
        log("$text · " + (if (inBackground) tr(R.string.ui_background) else tr(R.string.ui_foreground)))
        val time = java.text.SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(java.util.Date())
        mutable.update { it.copy(events = (listOf("$time  $text") + it.events).take(50)) }
        if (decision.sms) viewModelScope.launch(Dispatchers.IO) { SmsAlerts.send(app, o, text) }
        if (!decision.standard) return
        if (o.popup) {
            Notices.banner(text)
            val posted = runCatching { Notices.alert(app, text) }.getOrDefault(false)
            log(if (posted) tr(R.string.ui_notification_sent_to_android) else tr(R.string.ui_notifications_off_or_posting_failed))
        }
        if (o.vibrate) runCatching { prefs.vibrate() }
        if (o.remote && validHook(o.hook)) viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { prefs.send(o.hook, text) }.getOrDefault(false)
            val msg = if (ok) tr(R.string.ui_feishu_accepted_the_message) else tr(R.string.ui_feishu_failed_check_the_url_and)
            log(msg)
            mutable.update { it.copy(delivery = msg) }
        }
    }

    private var gateEpoch = -1
    private var lumaGate = LumaGate()

    // Called before releasing the CameraX proxy, so samples cannot overlap.
    private fun shouldAnalyze(image: ImageProxy, snapshot: CameraState, token: Int, w: Int, h: Int, mirrored: Boolean): Boolean {
        val o = snapshot.options
        if (!o.gated) return true
        if (gateEpoch != token) {
            gateEpoch = token
            lumaGate = LumaGate()
        }
        val track = (o.armed && snapshot.matches >= o.minimum) || motion.state.value.armed
        val allowed = lumaGate.allow(image.imageInfo.timestamp, o.gateFps, o.mask, o.changePercent, track) { out ->
            val crop = image.cropRect
            val y = image.planes[0]
            sampleLuma(out, y.buffer, y.rowStride, y.pixelStride, crop.left, crop.top,
                crop.width(), crop.height(), image.imageInfo.rotationDegrees, mirrored, w, h)
        }
        val change = lumaGate.changedPercent
        val seconds = lumaGate.remaining
        if (change != snapshot.change || seconds != snapshot.burstSeconds || track != snapshot.following) {
            mutable.update { if (generation.get() != token) it else it.copy(
                change = change, burstSeconds = seconds, following = track) }
        }
        return allowed
    }

    // CameraX retains only the latest pending frame until the current proxy is closed.
    fun analyze(image: ImageProxy, w: Int, h: Int, mirrored: Boolean) {
        val token = generation.get()
        val released = java.util.concurrent.atomic.AtomicBoolean()
        fun releaseImage() { if (released.compareAndSet(false, true)) image.close() }
        viewModelScope.launch(Dispatchers.Default) {
            var staged: FrameBuffer? = null
            try {
                val initial = state.value
                if (initial.loading || token != generation.get()) return@launch
                received.incrementAndGet()
                if (!shouldAnalyze(image, initial, token, w, h, mirrored)) {
                    // Let the last pipelined result finish before clearing the HUD or target count.
                    if (!initial.waiting && !lock.isLocked) {
                        mutable.update { if (generation.get() != token) it else it.copy(
                            waiting = true, fps = 0.0, boxes = emptyList(), matches = 0, timing = FrameTiming(0.0)) }
                        log("Motion gate idle")
                    }
                    return@launch
                }
                val stamp = image.imageInfo.timestamp
                val sensorWidth = image.width
                val sensorHeight = image.height
                // Stage one frame while the previous frame runs on the accelerator or CPU. Keep the proxy
                // until the mutex is acquired so CameraX cannot build a queue of old frames.
                val stageStart = System.nanoTime()
                val stagedTransform = if (initial.options.pipeline) {
                    val side = initial.options.stageSize
                    val next = hdSpare.getAndSet(null)?.takeIf { it.w == side && it.h == side } ?: FrameBuffer(side, side)
                    staged = next
                    next.prepare(image, w, h, mirrored, false, initial.options.gpu)
                } else null
                val stageNs = System.nanoTime() - stageStart
                lock.withLock {
                    val snapshot = state.value
                    if (snapshot.loading || token != generation.get()) return@launch
                    val o = snapshot.options
                    val active = engine ?: return@launch
                    val t = System.nanoTime()
                    if (epoch != token) {
                        epoch = token
                        frames = 0; start = t; previous = 0; skipped = 0
                        tracker = FloatTracker()
                        val target = o.copy(background = false, eco = false, threads = 1, focus = false)
                        if (target != alertTarget) {
                            alerts = AlertPolicy()
                            alertTarget = target
                        }
                    }
                    if (snapshot.waiting) {
                        frames = 0; start = t; previous = 0
                        log("Motion gate active")
                    }
                    val timestamp = stamp
                    if (o.eco && timestamp > previous && timestamp-previous < o.intervalNs) return@launch
                    val width = if (o.fishing) 256 else active.width
                    val height = if (o.fishing) 512 else active.height
                    val frame = staged ?: buffer?.takeIf { it.w == width && it.h == height }
                        ?: FrameBuffer(width, height).also { buffer = it }
                    val transform = stagedTransform ?: frame.prepare(image, w, h, mirrored, o.fishing, o.gpu)
                    if (staged != null) releaseImage()
                    val prepared = System.nanoTime()
                    var drift: Drift? = null
                    var inference = 0.0
                    val boxes = if (o.fishing) {
                        val p = snapshot.mark
                        if (p != null) {
                            val sx = (p.x*w-transform.previewOffsetX)/transform.previewScale
                            val sy = (p.y*h-transform.previewOffsetY)/transform.previewScale
                            val point = PointRatio((sx*transform.letterboxScale+transform.letterboxPadX)/width,
                                (sy*transform.letterboxScale+transform.letterboxPadY)/height)
                            val d = tracker.track(frame.pixels, width, height, point, o.sensitivity)
                            val y = (d.y*height-transform.letterboxPadY)/transform.letterboxScale
                            drift = d.copy(y = (y*transform.previewScale+transform.previewOffsetY)/h)
                        }
                        emptyList()
                    } else {
                        val config = YoloPostProcessor.Config(width, height, active.labels.size, o.threshold/100f, .45f)
                        val result = active.gpu?.detect(frame.tensor, config) ?: detector.detect(frame.tensor, env, active, config)
                        inference = result.inferenceMs
                        result.detections.map { CoordinateMapper.map(it, transform) }
                            .filter { it.right > it.left && it.bottom > it.top }
                            .filterNot { o.gated && o.mask != 0L &&
                                (o.mask and cellBit((it.left + it.right) / (2 * w), (it.top + it.bottom) / (2 * h))) != 0L }
                    }
                    if (generation.get() != token) return@launch
                    val now = System.nanoTime()
                    val timing = FrameTiming((if (staged != null) stageNs else prepared-t)/1e6, inference, (now-prepared)/1e6-inference)
                    if (!o.eco && previous > 0) skipped += (((timestamp-previous+16_666_666)/33_333_333).toInt()-1).coerceAtLeast(0)
                    previous = timestamp
                    frames++
                    completed.incrementAndGet()
                    var fps = snapshot.fps
                    if (now-start >= 1_000_000_000L) {
                        fps = frames * 1e9 / (now-start)
                        log("mode=%s preview=%.2f fps=%.3f frames=%d elapsedNs=%d objects=%d skipped=%d prep=%.2f inference=%.2f post=%.2f total=%.2f".format(
                            Locale.US, if (o.fishing) "float" else o.file, snapshot.previewFps, fps, frames,
                            now-start, boxes.size, skipped, timing.preprocessMs, inference, timing.postprocessMs, timing.totalMs))
                        frames = 0; start = now
                    }
                    val matches = boxes.count { o.matches(it, active.labels, w, h) }
                    val hit = if (o.fishing) drift?.bite == true else matches >= o.minimum
                    if (!inBackground && motion.state.value.armed) {
                        motion.observe(o, boxes, active.labels, w, h, hit)
                    }
                    val decision = alerts.decide(o, hit, SystemClock.elapsedRealtime(), inBackground)
                    if (decision.standard || decision.sms)
                        notify(o, drift?.text ?: tr(R.string.ui_detected, o.reportName, matches), decision)
                    mutable.update { if (generation.get() != token) it else it.copy(status = "", waiting = false, drift = drift,
                        matches = matches, boxes = boxes, fps = fps, dropped = skipped, timing = timing,
                        stream = tr(R.string.ui_analysis_view, sensorWidth, sensorHeight, w, h)) }
                }
            } catch (e: Exception) {
                if (token == generation.get()) error(tr(R.string.ui_analysis_failed), e)
            } finally {
                staged?.let { hdSpare.compareAndSet(null, it) }
            }
        }.invokeOnCompletion { releaseImage() }
    }
}
