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
                    note = "模块已断开或权限失效"
                    break
                }
            }
        }
    }
    fun connect() {
        if (!host || manager == null) { note = "此设备不支持 USB Host"; return }
        try {
            val candidates = MotionUsb.devices(manager)
            val device = candidates.singleOrNull()
            if (device == null) {
                note = if (candidates.isEmpty()) "未找到 DN1 模块，请连接支持的 USB 外设" else "请仅连接一个 DN1 模块"
                return
            }
            if (!manager.hasPermission(device)) {
                MotionUsb.request(context, manager, device)
                note = "授权后请再次点击连接 USB"
                return
            }
            note = ""
            selected = device.deviceName
            controller.connect(true) { MotionUsb.open(manager, device) }
        } catch (e: Exception) { note = "USB 不可用 · ${e.message?.take(50)}" }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("外设联动") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (host) "支持 USB Host · 供电能力待硬件验证" else "未声明 USB Host · 可模拟")
                Text("只连接带驱动和超时停机保护的模块。请勿将电机直接接到手机。", style = MaterialTheme.typography.bodySmall)
                if (!state.connected && !state.busy) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton({ note = ""; controller.connect(false) { SimPort() } }, Modifier.tag("simulate")) { Text("模拟") }
                    OutlinedButton({ connect() }, Modifier.tag("connect_usb")) { Text("连接 USB") }
                }
                Text(if (state.connected) (if (state.usb) "真机 · " else "模拟 · ") + state.status else state.status,
                    Modifier.tag("motion_status"), color = MaterialTheme.colorScheme.primary)
                if (note.isNotEmpty()) Text(note, Modifier.tag("usb_note"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(servo, { servo = true }, { Text("舵机") }, Modifier.tag("servo"), enabled = editable)
                    FilterChip(!servo, { servo = false }, { Text("马达") }, Modifier.tag("motor"), enabled = editable)
                }
                Text(if (servo) "目标角度 $angle°" else "正转占空比 $speed%")
                if (servo) Slider(angle.toFloat(), { angle = it.roundToInt() }, Modifier.tag("angle"),
                    enabled = editable, valueRange = 30f..150f)
                else Slider(speed.toFloat(), { speed = it.roundToInt() }, Modifier.tag("speed"),
                    enabled = editable, valueRange = 1f..50f)
                Text("动作时长 $duration ms")
                Slider(duration.toFloat(), { duration = it.roundToInt() }, Modifier.tag("duration"),
                    enabled = editable, valueRange = 100f..1000f, steps = 8)
                if (!o.fishing) {
                    Text("目标 · $target · 中央 ${o.zone}% · 至少 ${o.minimum} 个")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        camera.labels.forEach { label ->
                            FilterChip(label == target, { target = label }, { Text(label) }, enabled = editable)
                        }
                    }
                } else Text("漂相触发 · 先在预览上点选漂尖")
                Text("连续 $frames 帧命中只动作一次。关闭面板或离开前台即解除。", style = MaterialTheme.typography.bodySmall)
                Button({ prepare(false) }, Modifier.fillMaxWidth().tag("pulse"), enabled = state.connected && editable) { Text("试动一次") }
                OutlinedButton({ prepare(true) }, Modifier.fillMaxWidth().tag("arm_motion"),
                    enabled = state.connected && editable && !camera.loading && camera.fps > 0 &&
                        (if (o.fishing) camera.mark != null else target in camera.labels)) { Text("等待识别触发") }
                if (state.armed && !state.usb) TextButton({ repeat(frames) { controller.frame(true) } },
                    Modifier.tag("simulate_hit")) { Text("模拟连续命中") }
            }
        },
        confirmButton = {
            Button({ confirm = false; controller.disconnect() }, Modifier.tag("motion_stop"),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("停止并断开") }
        },
        dismissButton = { TextButton(dismiss, Modifier.tag("motion_exit")) { Text("关闭") } })
    if (confirm && state.connected && state.usb) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("确认外设动作") },
        text = { Text((if (automatic) "命中${if (o.fishing) "漂相" else target}后" else "立即") +
            "执行 ${pulse.command}。请确认活动范围无人、机械限位和断电保护已就绪。") },
        confirmButton = { Button({ confirm = false; execute() }) { Text("确认执行") } },
        dismissButton = { TextButton({ confirm = false }) { Text("取消") } })
}
