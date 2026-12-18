package ai.onnxruntime.example.objectdetection

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.*
import java.util.Locale
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay

private val mint = Color(0xFF69F5C2)
private val panel = Color(0xDE101923)
internal fun Modifier.tag(value: String) = semantics { testTag = value }

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(Languages.localize(base))

    private var incoming by mutableStateOf<android.net.Uri?>(null)

    @Suppress("DEPRECATION")
    private fun receive(src: android.content.Intent?) {
        val uri = when (src?.action) {
            android.content.Intent.ACTION_VIEW -> src.data
            android.content.Intent.ACTION_SEND -> src.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
                ?: src.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            else -> null
        }
        if (uri?.scheme == "content") incoming = uri
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }
    @OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receive(intent)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = Color(0xFF091018))) {
                val vm: DetectorViewModel = viewModel()
                val nav = rememberNavController()
                val incomingUri = incoming
                if (incomingUri != null) {
                    val modelState by vm.state.collectAsStateWithLifecycle()
                    AlertDialog(onDismissRequest = { incoming = null },
                        title = { Text(tr(R.string.ui_import_external_model)) },
                        text = { Text(tr(R.string.ui_use_trusted_onnx_or_ort_files)) },
                        confirmButton = { TextButton({
                            incoming = null
                            vm.applyOptions(vm.state.value.options, incomingUri)
                            nav.navigate("settings") { popUpTo("camera") }
                        }, enabled = !modelState.loading) { Text(tr(R.string.ui_import_and_optimize)) } },
                        dismissButton = { TextButton({ incoming = null }) { Text(tr(R.string.ui_cancel)) } })
                }
                var dark by remember { mutableStateOf(false) }
                Scaffold(
                    modifier = Modifier.semantics { testTagsAsResourceId = true },
                    contentWindowInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).union(WindowInsets.ime)
                ) { innerPadding ->
                    Box(Modifier.fillMaxSize().padding(innerPadding)) {
                        val entry by nav.currentBackStackEntryAsState()
                        val preview = (entry?.destination?.route ?: "camera") == "camera"
                        val options by vm.options.collectAsStateWithLifecycle(vm.state.value.options)
                        var allowed by remember { mutableStateOf(false) }
                        val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
                        LifecycleResumeEffect(Unit) {
                            allowed = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            onPauseOrDispose { }
                        }
                        LifecycleStartEffect(vm) {
                            vm.inBackground = false
                            onStopOrDispose { vm.inBackground = true }
                        }
                        // Retain the same camera binding while navigating with background monitoring enabled.
                        if (allowed && (preview || options.background)) {
                            CameraFeed(vm, options, Modifier.fillMaxSize().tag("preview"))
                        }
                        NavHost(nav, "camera", Modifier.fillMaxSize()) {
                            composable("camera") {
                                CameraScreen(vm, allowed, dark, { request.launch(Manifest.permission.CAMERA) }, { dark = true }) {
                                    nav.navigate("settings")
                                }
                            }
                            composable("settings") {
                                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                    Settings(vm, { nav.navigate("details") }, { nav.popBackStack() })
                                }
                            }
                            composable("details") {
                                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                    Details(vm) { nav.popBackStack() }
                                }
                            }
                        }
                        AlertBanner()
                        PowerTrial(vm)
                    }
                }
                if (dark) Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                    BlackScreen { dark = false }
                }
            }
        }
    }
}

@Composable
private fun AlertBanner() {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var message by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                Notices.banners.collectLatest {
                    message = it
                    visible = true
                    delay(5000)
                    visible = false
                }
            } finally { visible = false }
        }
    }
    AnimatedVisibility(visible, enter = slideInVertically { -it }, exit = slideOutVertically { -it }) {
        Surface(Modifier.padding(10.dp).fillMaxWidth().tag("alert_banner"),
            shape = RoundedCornerShape(18.dp), shadowElevation = 8.dp,
            color = Color(0xFF15372F), contentColor = Color.White) {
            Row(Modifier.padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr(R.string.ui_detect_notify_target_detected), color = mint, style = MaterialTheme.typography.labelLarge)
                    Text(message, style = MaterialTheme.typography.titleMedium, maxLines = 3)
                }
                TextButton({ visible = false }) { Text(tr(R.string.ui_dismiss)) }
            }
        }
    }
}

@Composable
private fun CameraScreen(vm: DetectorViewModel, allowed: Boolean, dark: Boolean, ask: () -> Unit, blackout: () -> Unit, details: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val o = state.options
    val window = (context as ComponentActivity).window
    DisposableEffect(window, o.eco, o.sleep, dark) {
        if (dark || (!o.eco && !o.sleep)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    var editing by remember(o.front, o.gated) { mutableStateOf(false) }
    var controls by remember { mutableStateOf(false) }
    if (controls) MotionPanel(vm.motion, state) { controls = false }
    var hudHeight by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize()) {
        if (allowed) {
            Overlay(state, hudHeight)
            if (o.fishing) {
                Canvas(Modifier.fillMaxSize().tag("float_target").pointerInput(Unit) {
                    detectTapGestures { vm.select(PointRatio(it.x / size.width, it.y / size.height)) }
                }) {
                    state.mark?.let { p ->
                        val center = Offset(p.x * size.width, (state.drift?.y ?: p.y) * size.height)
                        drawCircle(if (state.drift?.bite == true) Color.Yellow else mint, 18.dp.toPx(), center, style = Stroke(2.dp.toPx()))
                    }
                }
            }
        } else {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr(R.string.ui_camera_frames_stay_on_this_device))
                Spacer(Modifier.height(16.dp))
                Button(ask, Modifier.tag("grant_camera")) { Text(tr(R.string.ui_enable_camera)) }
            }
        }
        Row(Modifier.fillMaxWidth().onSizeChanged { hudHeight = it.height }.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).background(panel, RoundedCornerShape(16.dp)).padding(14.dp)) {
                if (allowed && o.gated) GateIndicator(state)
                Text(o.sceneTitle, Modifier.tag("current_scene"), color = mint, maxLines = 1)
                if (!o.fishing) Text(tr(R.string.ui_objects, o.provider, state.boxes.size), Modifier.tag("objects"), style = MaterialTheme.typography.bodySmall)
                Text((if (o.fishing) tr(R.string.ui_view_track_fps) else tr(R.string.ui_view_detect_fps)).format(Locale.US, state.previewFps, state.fps),
                    Modifier.tag("fps"), style = MaterialTheme.typography.bodySmall)
                if (!state.waiting || !o.gated) Text(if (o.eco) tr(R.string.ui_eco_ms).format(state.timing.totalMs) else tr(R.string.ui_total_ms_skips).format(state.timing.totalMs, state.dropped),
                    Modifier.tag("latency"), style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                FilledTonalButton(details, Modifier.tag("settings")) { Text(tr(R.string.ui_settings)) }
                if (allowed && o.shows(HomeButton.FLIP)) FilledTonalButton({ vm.flipCamera() }, Modifier.tag("flip_camera"), enabled = !state.loading) {
                    Text(if (o.front) tr(R.string.ui_rear) else tr(R.string.ui_front))
                }
                if (o.shows(HomeButton.USB)) FilledTonalButton({ controls = true }, Modifier.tag("motion_panel"), enabled = !state.loading) { Text(tr(R.string.ui_usb)) }
                if (allowed && o.gated && o.shows(HomeButton.MASK)) FilledTonalButton({ editing = true }, Modifier.tag("mask_edit"), enabled = !state.loading) {
                    Text(tr(R.string.gate_mask))
                }
                if (allowed && o.shows(HomeButton.BLACK)) FilledTonalButton({
                    android.widget.Toast.makeText(context, tr(R.string.gate_wake), android.widget.Toast.LENGTH_SHORT).show()
                    blackout()
                }, Modifier.tag("black")) { Text(tr(R.string.gate_black)) }
                if (o.armed && !state.loading && o.shows(HomeButton.SILENCE)) FilledTonalButton({ vm.applyOptions(o.copy(armed = false)) }, Modifier.tag("silence")) { Text(tr(R.string.ui_stop_alerts)) }
                if (o.fishing && state.mark != null && o.shows(HomeButton.FLOAT)) FilledTonalButton({ vm.select(null) }, Modifier.tag("reset_float")) { Text(tr(R.string.ui_retarget)) }
            }
        }
        val hint = when {
            state.status.isNotBlank() -> state.status
            allowed && o.fishing -> state.drift?.text ?: tr(R.string.ui_hold_steady_and_tap_the_float)
            allowed && o.armed -> (if (o.background) tr(R.string.ui_background_on) else tr(R.string.ui_alerts_on)) + " · ${o.reportName} ${state.matches}/${o.minimum}  ${state.delivery}"
            allowed && o.background -> tr(R.string.ui_background_on_alerts_off)
            else -> ""
        }
        if (hint.isNotBlank()) {
            Text(hint, Modifier.align(Alignment.BottomCenter).padding(16.dp)
                .background(panel, RoundedCornerShape(12.dp)).padding(12.dp).tag("status"))
        }
    }
    if (editing && allowed) MaskEditor(o.mask, { editing = false }) {
        vm.saveMask(it)
        editing = false
    }
}

@Composable
private fun Overlay(state: CameraState, hudHeight: Int) {
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    Canvas(Modifier.fillMaxSize().tag("detections")) {
        paint.textSize = 13.dp.toPx()
        val pad = 5.dp.toPx()
        val o = state.options
        if (!o.fishing && o.armed && o.zone < 100) {
            val edge = (100 - o.zone) / 200f
            drawRect(mint.copy(alpha = .75f), Offset(size.width*edge, size.height*edge),
                androidx.compose.ui.geometry.Size(size.width*(1-2*edge), size.height*(1-2*edge)),
                style = Stroke(1.5.dp.toPx()))
        }
        state.boxes.forEach { box ->
            val chosen = o.armed && o.matches(box, state.labels, size.width.toInt(), size.height.toInt())
            if (o.focus && o.armed && !chosen) return@forEach
            val label = "${state.labels.getOrNull(box.classIndex)}  ${(100 * box.score).toInt()}%"
            val width = paint.measureText(label) + 2 * pad
            val height = paint.textSize + 2 * pad
            val x = box.left.coerceAtMost((size.width - width).coerceAtLeast(0f))
            val y = (box.top - height).coerceAtLeast(hudHeight.toFloat())
                .coerceAtMost((size.height - height).coerceAtLeast(0f))
            drawContext.canvas.nativeCanvas.apply {
                paint.color = if (chosen) 0xFFFFD166.toInt() else 0xFF69F5C2.toInt()
                paint.style = android.graphics.Paint.Style.STROKE
                paint.strokeWidth = 2.dp.toPx()
                drawRect(box.left, box.top, box.right, box.bottom, paint)
                paint.style = android.graphics.Paint.Style.FILL
                drawRoundRect(x, y, x + width, y + height, pad, pad, paint)
                paint.color = android.graphics.Color.BLACK
                drawText(label, x + pad, y + height - pad, paint)
            }
        }
    }
}

@Composable
private fun Details(vm: DetectorViewModel, back: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val classes = remember(state.labels) { ModelDetails.formatClasses(state.labels) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.ui_model_and_logs), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(back, Modifier.tag("back")) { Text(tr(R.string.ui_back)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton({ clipboard.setText(AnnotatedString(state.model)) }, Modifier.tag("copy_model")) { Text(tr(R.string.ui_copy_model_info)) }
            TextButton({ clipboard.setText(AnnotatedString(classes)) }, Modifier.tag("copy_classes")) { Text(tr(R.string.ui_copy_labels)) }
            TextButton({ clipboard.setText(AnnotatedString(state.logs)) }, Modifier.tag("copy_logs")) { Text(tr(R.string.ui_copy_logs)) }
            TextButton(vm::clearLogs, Modifier.tag("clear_logs")) { Text(tr(R.string.ui_clear_logs)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.events.isNotEmpty()) {
                Text(tr(R.string.ui_session_alerts_latest, state.events.size), color = mint)
                Row {
                    TextButton({ clipboard.setText(AnnotatedString(state.events.joinToString("\n"))) }, Modifier.tag("copy_events")) { Text(tr(R.string.ui_copy_alerts)) }
                    TextButton(vm::clearEvents, Modifier.tag("clear_events")) { Text(tr(R.string.ui_clear_alerts)) }
                }
                Text(state.events.take(8).joinToString("\n"), Modifier.tag("events"))
            }
            val timing = state.timing
            val metrics = tr(R.string.ui_preprocess_ms_inference_ms_npostprocess_ms).format(
                timing.preprocessMs, timing.inferenceMs, timing.postprocessMs, timing.totalMs)
            for ((title, text) in listOf(tr(R.string.ui_latest_frame) to "${state.stream}\n$metrics",
                tr(R.string.ui_model) to state.model.ifBlank { state.status }, tr(R.string.ui_logs) to state.logs, tr(R.string.ui_classes) to classes)) {
                Card(Modifier.fillMaxWidth()) {
                    Text(title, Modifier.padding(14.dp), color = mint)
                    Text(text, Modifier.padding(horizontal = 14.dp).padding(bottom = 14.dp).tag(title),
                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
