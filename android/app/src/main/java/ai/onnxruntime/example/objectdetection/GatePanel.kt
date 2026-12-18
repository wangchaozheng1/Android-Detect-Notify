package ai.onnxruntime.example.objectdetection

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun GateIndicator(state: CameraState) {
    val o = state.options
    val idle = state.waiting && !state.loading
    val color = if (idle) Color(0xFF7DEBD2) else Color(0xFFFFCA79)
    val label = when {
        state.loading || state.status.isNotBlank() -> state.status.ifBlank { tr(R.string.ui_loading_model) }
        idle -> tr(R.string.watch_idle, o.gateFps)
        state.following -> tr(R.string.watch_follow)
        else -> tr(R.string.watch_active, state.burstSeconds)
    }
    Surface(Modifier.fillMaxWidth().tag("gate_status"), shape = MaterialTheme.shapes.medium,
        color = color, contentColor = Color(0xFF081820)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.tag("gate_phase"))
            Text(tr(R.string.watch_meter, state.change, o.changePercent), style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(progress = { state.change.toFloat() / o.changePercent },
                modifier = Modifier.padding(top = 5.dp).fillMaxWidth(), color = Color(0xFF12373D),
                trackColor = Color(0x3312373D))
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
internal fun GateControls(o: Options, advanced: Boolean, update: (Options) -> Unit) {
    if (o.fishing) {
        Text(tr(R.string.gate_float))
    } else {
        Toggle(tr(R.string.gate_title), o.gate, "gate") { update(o.copy(gate = it)) }
        if (o.gate) {
            if (advanced) Text(tr(R.string.gate_hint), style = MaterialTheme.typography.bodySmall)
            if (advanced) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (fps in 1..2) FilterChip(o.gateFps == fps, { update(o.copy(gateFps = fps)) },
                    { Text("$fps FPS") }, Modifier.tag("gate_$fps"))
            }
            Text(tr(R.string.gate_change, o.changePercent))
            Slider(o.changePercent.toFloat(), { update(o.copy(changePercent = (it + .5f).toInt())) },
                Modifier.tag("gate_threshold"), valueRange = 1f..100f, steps = 98)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (value in listOf(5, 20, 40)) FilterChip(o.changePercent == value,
                    { update(o.copy(changePercent = value)) }, { Text("$value%") }, Modifier.tag("gate_preset_$value"))
            }
            Text(tr(R.string.watch_advice), style = MaterialTheme.typography.bodySmall)
            if (advanced) Text(tr(R.string.gate_mask_hint), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun MaskEditor(initial: Long, close: () -> Unit, save: (Long) -> Unit) {
    var mask by remember { mutableLongStateOf(initial) }
    BackHandler { close() }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().tag("mask_grid").pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                fun bit(p: Offset) = cellBit(p.x / size.width, p.y / size.height)
                val paint = mask and bit(down.position) == 0L
                fun apply(p: Offset) {
                    mask = if (paint) mask or bit(p) else mask and bit(p).inv()
                }
                apply(down.position)
                down.consume()
                drag(down.id) { apply(it.position); it.consume() }
            }
        }) {
            val tile = Size(size.width / 8, size.height / 8)
            for (i in 0..63) {
                val pos = Offset(i % 8 * tile.width, i / 8 * tile.height)
                if (mask and (1L shl i) != 0L) drawRect(Color(0xAAE34251), pos, tile)
                drawRect(Color.White.copy(alpha = .6f), pos, tile, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
        }
        Text(tr(R.string.gate_red, mask.countOneBits()), Modifier.align(Alignment.TopCenter)
            .background(Color(0xDD101923)).padding(8.dp).tag("mask_count"))
        Row(Modifier.align(Alignment.BottomCenter).background(Color(0xEE101923)).horizontalScroll(rememberScrollState())) {
            TextButton(close, Modifier.tag("mask_cancel")) { Text(tr(R.string.ui_cancel)) }
            TextButton({ mask = 0L }, Modifier.tag("mask_clear")) { Text(tr(R.string.ui_clear)) }
            Button({ save(mask) }, Modifier.tag("mask_save"), enabled = mask != -1L) { Text(tr(R.string.gate_save)) }
        }
    }
}

@Composable
internal fun BlackScreen(exit: () -> Unit) {
    val window = (LocalContext.current as ComponentActivity).window
    DisposableEffect(window) {
        val original = window.attributes.screenBrightness
        val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        val oldBehavior = bars.systemBarsBehavior
        val systemBars = androidx.core.view.WindowInsetsCompat.Type.systemBars()
        bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(systemBars)
        window.attributes = window.attributes.apply { screenBrightness = .01f }
        onDispose {
            bars.show(systemBars)
            bars.systemBarsBehavior = oldBehavior
            window.attributes = window.attributes.apply { screenBrightness = original }
        }
    }
    BackHandler { exit() }
    Box(Modifier.fillMaxSize().background(Color.Black).tag("black_screen").pointerInput(Unit) {
        detectTapGestures(onDoubleTap = { exit() })
    })
}
