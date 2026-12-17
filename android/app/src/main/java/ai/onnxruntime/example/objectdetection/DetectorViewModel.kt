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
    val status: String = "正在加载模型…", val loading: Boolean = true, val issue: String = "",
    val model: String = "", val labels: List<String> = emptyList(),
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
        mutable.update { it.copy(loading = true, issue = "", boxes = emptyList(), matches = 0, mark = null, drift = null) }
        generation.incrementAndGet()
        viewModelScope.launch(Dispatchers.IO) {
            lock.withLock {
                var imported: File? = null
                try {
                    if (!::env.isInitialized) env = OrtEnvironment.getEnvironment()
                    var o = settings
                    var importStatus = ""
                    if (uri != null) {
                        require(uri.scheme == "content") { "需要系统文件授权" }
                        val name = app.contentResolver.query(uri, arrayOf("_display_name"), null, null, null)?.use {
                            if (it.moveToFirst()) it.getString(0) else null
                        } ?: uri.lastPathSegment.orEmpty()
                        require(name.endsWith(".onnx", true) || name.endsWith(".ort", true)) { "请选择 .onnx 或 .ort 文件" }
                        val safe = name.replace(Regex("[^A-Za-z0-9_.一-龥-]"), "_").takeLast(52)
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
                                    require(total <= 64 * 1024 * 1024) { "模型超过 64 MiB" }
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
                        require(expected == null || known == expected) { "专区模型校验失败，请重新下载" }
                        if (known != null) log("校验通过 · ${known.name} · ${known.source}")
                    }
                    val source = imported
                    if (source != null) {
                        importStatus = if (source.name.endsWith(".onnx", true)) {
                            mutable.update { it.copy(status = "正在优化并比对输出…") }
                            Engine.load(app, env, o).use { original ->
                                try {
                                    val optimized = ModelConverter.convert(app, env, o, original, false)
                                    try {
                                        // Both files live in private storage. Replace only the new import copy.
                                        android.system.Os.rename(optimized.path, source.path)
                                    } finally { optimized.delete() }
                                    "ONNX 已优化，试运行输出校验通过"
                                } catch (e: Exception) {
                                    log("自动优化未完成 · ${e.message?.take(100)}")
                                    "优化未通过，保留原模型"
                                }
                            }
                        } else "已加载 ORT，无需再次转换"
                    }
                    val changed = engine == null || o.file != old.file || o.cpuThreads != old.cpuThreads || o.provider != old.provider
                    val active = if (!changed) requireNotNull(engine) else try {
                        Engine.load(app, env, o)
                    } catch (e: Exception) {
                        if (o.provider == "CPU") throw e
                        log("${o.provider} 初始化失败，切回 CPU · ${e.message?.take(140)}")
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
                            " · 缺少 names，按输出推断，请核对类别" else " · 已读取 ${active.labels.size} 个类别"
                        log(importStatus)
                    }
                    draft = null
                    prefs.save(o)
                    val files = app.filesDir.list().orEmpty().filter { it.startsWith("user-") }.sortedDescending()
                    mutable.update { it.copy(options = o, labels = active.labels, model = active.details,
                        files = files, loading = false, status = "", delivery = "", conversion = importStatus) }
                } catch (e: Exception) {
                    imported?.delete()
                    val message = "加载失败 · ${e.message?.take(200)}"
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
                    log("转换与试运行通过 · ${file.name}")
                    mutable.update { it.copy(files = listOf(file.name) + it.files, conversion = "已验证并加入列表 · ${file.name.substringAfter('-').substringAfter('-')}", loading = false) }
                } catch (e: Exception) {
                    mutable.update { it.copy(loading = false, issue = "转换失败 · ${e.message?.take(160)}") }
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
                mutable.update { it.copy(conversion = "已保存到所选位置") }
            } catch (e: Exception) {
                mutable.update { it.copy(issue = "保存失败 · ${e.message}") }
            }
        }
    }

    private fun notify(o: Options, text: String, decision: AlertDecision) {
        log("$text · ${if (inBackground) "后台" else "前台"}")
        val time = java.text.SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(java.util.Date())
        mutable.update { it.copy(events = (listOf("$time  $text") + it.events).take(50)) }
        if (decision.sms) viewModelScope.launch(Dispatchers.IO) { SmsAlerts.send(app, o, text) }
        if (!decision.standard) return
        if (o.popup) {
            Notices.banner(text)
            val posted = runCatching { Notices.alert(app, text) }.getOrDefault(false)
            log(if (posted) "系统通知已提交" else "系统通知未开启或提交失败")
        }
        if (o.vibrate) runCatching { prefs.vibrate() }
        if (o.remote && validHook(o.hook)) viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { prefs.send(o.hook, text) }.getOrDefault(false)
            val msg = if (ok) "飞书已接收" else "飞书发送失败，请检查地址与机器人安全设置"
            log(msg)
            mutable.update { it.copy(delivery = msg) }
        }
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
                        notify(o, drift?.text ?: "检测到 ${o.reportName} × $matches", decision)
                    mutable.update { if (generation.get() != token) it else it.copy(status = "", drift = drift,
                        matches = matches, boxes = boxes, fps = fps, dropped = skipped, timing = timing,
                        stream = "分析 ${sensorWidth}×${sensorHeight} · 视口 $w×$h") }
                }
            } catch (e: Exception) {
                if (token == generation.get()) error("分析失败", e)
            } finally {
                staged?.let { hdSpare.compareAndSet(null, it) }
            }
        }.invokeOnCompletion { releaseImage() }
    }
}
