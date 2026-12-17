package ai.onnxruntime.example.objectdetection

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun MotionPanel(controller: MotionController, camera: CameraState, dismiss: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(Context.USB_SERVICE) as? UsbManager }
    val host = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST) }
    val state by controller.state.collectAsStateWithLifecycle()
    val o = camera.options
    var servo by remember { mutableStateOf(true) }
    var angle by remember { mutableIntStateOf(90) }
    var speed by remember { mutableIntStateOf(20) }
    var duration by remember { mutableIntStateOf(300) }
    var target by remember(o.file) { mutableStateOf(o.target) }
    var note by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var automatic by remember { mutableStateOf(false) }
    val pulse = Pulse(servo, if (servo) angle else speed, duration)
    val editable = !state.busy && !state.armed
    val frames = if (o.fishing) 3 else o.confirm
    fun execute() {
        if (automatic) controller.arm(pulse, frames, target) else controller.runOnce(pulse)
    }
    fun prepare(auto: Boolean) {
        automatic = auto
        if (state.usb) confirm = true else execute()
    }
    LifecycleResumeEffect(controller) {
        onPauseOrDispose { confirm = false; controller.disconnect() }
    }
    LaunchedEffect(state.usb, selected) {
        if (state.usb && manager != null) {
            while (true) {
                delay(300)
                if (runCatching { manager.deviceList[selected]?.let { manager.hasPermission(it) } }.getOrNull() != true) {
                    controller.disconnect()
                    note = tr(R.string.ui_module_disconnected_or_permission_lost)
                    break
                }
            }
        }
    }
    fun connect() {
        if (!host || manager == null) { note = tr(R.string.ui_usb_host_unsupported); return }
        try {
            val candidates = MotionUsb.devices(manager)
            val device = candidates.singleOrNull()
            if (device == null) {
                note = if (candidates.isEmpty()) tr(R.string.ui_no_dn1_found_connect_a_supported) else tr(R.string.ui_connect_only_one_dn1)
                return
            }
            if (!manager.hasPermission(device)) {
                MotionUsb.request(context, manager, device)
                note = tr(R.string.ui_after_granting_access_tap_connect_usb)
                return
            }
            note = ""
            selected = device.deviceName
            controller.connect(true) { MotionUsb.open(manager, device) }
        } catch (e: Exception) { note = tr(R.string.ui_usb_unavailable, e.message?.take(50)) }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(tr(R.string.ui_accessory_control)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (host) tr(R.string.ui_usb_host_available_power_output_unverified) else tr(R.string.ui_usb_host_not_declared_simulation_available))
                Text(tr(R.string.ui_only_use_modules_with_a_driver), style = MaterialTheme.typography.bodySmall)
                if (!state.connected && !state.busy) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton({ note = ""; controller.connect(false) { SimPort() } }, Modifier.tag("simulate")) { Text(tr(R.string.ui_simulate)) }
                    OutlinedButton({ connect() }, Modifier.tag("connect_usb")) { Text(tr(R.string.ui_connect_usb)) }
                }
                Text(if (state.connected) (if (state.usb) tr(R.string.ui_hardware) else tr(R.string.ui_simulation)) + state.status else state.status,
                    Modifier.tag("motion_status"), color = MaterialTheme.colorScheme.primary)
                if (note.isNotEmpty()) Text(note, Modifier.tag("usb_note"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(servo, { servo = true }, { Text(tr(R.string.ui_servo)) }, Modifier.tag("servo"), enabled = editable)
                    FilterChip(!servo, { servo = false }, { Text(tr(R.string.ui_motor)) }, Modifier.tag("motor"), enabled = editable)
                }
                Text(if (servo) tr(R.string.ui_target_angle, angle) else tr(R.string.ui_forward_duty_cycle, speed))
                if (servo) Slider(angle.toFloat(), { angle = it.roundToInt() }, Modifier.tag("angle"),
                    enabled = editable, valueRange = 30f..150f)
                else Slider(speed.toFloat(), { speed = it.roundToInt() }, Modifier.tag("speed"),
                    enabled = editable, valueRange = 1f..50f)
                Text(tr(R.string.ui_duration_ms, duration))
                Slider(duration.toFloat(), { duration = it.roundToInt() }, Modifier.tag("duration"),
                    enabled = editable, valueRange = 100f..1000f, steps = 8)
                if (!o.fishing) {
                    Text(tr(R.string.ui_target_center_minimum, target, o.zone, o.minimum))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        camera.labels.forEach { label ->
                            FilterChip(label == target, { target = label }, { Text(label) }, enabled = editable)
                        }
                    }
                } else Text(tr(R.string.ui_float_trigger_tap_the_tip_in))
                Text(tr(R.string.ui_trigger_once_after_consecutive_frames_closing, frames), style = MaterialTheme.typography.bodySmall)
                Button({ prepare(false) }, Modifier.fillMaxWidth().tag("pulse"), enabled = state.connected && editable) { Text(tr(R.string.ui_test_once)) }
                OutlinedButton({ prepare(true) }, Modifier.fillMaxWidth().tag("arm_motion"),
                    enabled = state.connected && editable && !camera.loading && camera.fps > 0 &&
                        (if (o.fishing) camera.mark != null else target in camera.labels)) { Text(tr(R.string.ui_wait_for_detection)) }
                if (state.armed && !state.usb) TextButton({ repeat(frames) { controller.frame(true) } },
                    Modifier.tag("simulate_hit")) { Text(tr(R.string.ui_simulate_hits)) }
            }
        },
        confirmButton = {
            Button({ confirm = false; controller.disconnect() }, Modifier.tag("motion_stop"),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text(tr(R.string.ui_stop_and_disconnect)) }
        },
        dismissButton = { TextButton(dismiss, Modifier.tag("motion_exit")) { Text(tr(R.string.ui_close)) } })
    if (confirm && state.connected && state.usb) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.ui_confirm_movement)) },
        text = { Text((if (automatic) (if (o.fishing) tr(R.string.ui_on_float_movement) else tr(R.string.ui_on_detecting, target)) else tr(R.string.ui_immediately)) +
            tr(R.string.ui_run_clear_the_area_and_check, pulse.command)) },
        confirmButton = { Button({ confirm = false; execute() }) { Text(tr(R.string.ui_confirm)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr(R.string.ui_cancel)) } })
}
