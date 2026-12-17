package ai.onnxruntime.example.objectdetection

import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

// Only an isolated laboratory APK with a private marker can start this test.
@Composable
internal fun PowerTrial(vm: DetectorViewModel) {
    val activity = LocalContext.current as Activity
    if (!activity.packageName.endsWith(".motionlab")) return
    val view = LocalView.current
    val owner = LocalLifecycleOwner.current
    var message by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(false) }
    var stopped by remember { mutableStateOf(false) }
    if (active) DisposableEffect(activity) {
        val old = activity.window.attributes.screenBrightness
        val keep = view.keepScreenOn
        activity.window.attributes = activity.window.attributes.apply { screenBrightness = .30f }
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = keep
            activity.window.attributes = activity.window.attributes.apply { screenBrightness = old }
        }
    }
    LaunchedEffect(Unit) {
        val start = withContext(Dispatchers.IO) { activity.filesDir.resolve("power.start").delete() }
        if (!start) return@LaunchedEffect
        val battery = activity.getSystemService(BatteryManager::class.java)!!
        val csv = activity.filesDir.resolve("power.csv")
        val base = Options(front = true, armed = false, background = false)
        val modes = listOf("ecoGPU" to base.profile(0), "ecoCPU" to base.profile(0).engineChoice("CPU"),
            "eco15" to base.profile(0).copy(ecoRate = 15), "balanced" to base.profile(1), "quality" to base.profile(2))
        val order = modes + modes.reversed()
        fun info() = requireNotNull(activity.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        fun plugged() = info().getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) != 0
        suspend fun record(line: String) {
            withContext(Dispatchers.IO) { csv.appendText(line + "\n") }
        }
        fun guard() {
            check(!stopped && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) { "已中止或离开前台" }
            check(info().getIntExtra(BatteryManager.EXTRA_LEVEL, 0) >= 15) { "低电量" }
            check(info().getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) < 420) { "电池温度过高" }
        }
        suspend fun select(o: Options) {
            vm.applyOptions(o)
            val s = withTimeout(25000) { vm.state.first { !it.loading } }
            check(s.options.provider == o.provider && s.options.file == o.file && s.issue.isBlank()) { "引擎或模型未就绪" }
        }
        active = true
        try {
            vm.state.first { !it.loading }
            withContext(Dispatchers.IO) {
                csv.writeText("block,mode,ms,currentUa,voltageMv,chargeUah,level,tempDeciC,previewFps,received,completed,provider,objects\n")
            }
            message = "低功耗 GPU 预热中"
            select(base.profile(0))
            delay(6000)
            check(vm.state.value.fps > 0) { "未收到相机帧" }
            val ready = SystemClock.elapsedRealtime()
            while (plugged()) {
                guard()
                check(SystemClock.elapsedRealtime()-ready < 600000) { "等待超时" }
                message = "请拔下 USB 开始测量 · 约 8 分钟\n保持手机静止，完成后再接线"
                delay(500)
            }
            for ((index,pair) in order.withIndex()) {
                val (name, o) = pair
                guard()
                message = "${index+1}/10 · $name · 稳定中"
                select(o)
                repeat(9) { delay(1000); guard(); check(!plugged()) { "检测到外接电源" } }
                val startFrames = vm.completed.get()
                val startTime = SystemClock.elapsedRealtime()
                for (i in 0..36) {
                    delay((startTime + 1000L*i - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                    guard()
                    check(!plugged()) { "检测到外接电源" }
                    val status = info()
                    val s = vm.state.value
                    val current = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                    val charge = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                    val voltage = status.getIntExtra(BatteryManager.EXTRA_VOLTAGE,0)
                    val level = status.getIntExtra(BatteryManager.EXTRA_LEVEL,0)
                    val temp = status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0)
                    check(s.options.provider == o.provider && s.options.file == o.file && s.options.ecoRate == o.ecoRate &&
                        s.options.front && s.options.hd == o.hd && !s.loading && s.status.isBlank()) { "检测状态有变化" }
                    record(listOf(index+1,name,SystemClock.elapsedRealtime(),current,voltage,charge,level,temp,
                        s.previewFps,vm.received.get(),vm.completed.get(),s.options.provider,s.boxes.size).joinToString(","))
                    message = "${index+1}/10 · $name · ${36-i} 秒\n请保持画面稳定，暂勿接线"
                }
                check(vm.completed.get() > startFrames) { "推理停止" }
            }
            message = "测试完成 · 请重新接入 USB"
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            message = "测试停止 · ${e.message} · 请重新接线"
        } finally {
            active = false
        }
        vm.log(message)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) select(base.profile(0))
    }
    if (message.isNotEmpty()) Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(16.dp)) {
            Text(message, Modifier.tag("power_progress"))
            if (active) TextButton({ stopped = true }) { Text("停止测量") }
        }
    }
}
