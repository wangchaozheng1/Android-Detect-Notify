package ai.onnxruntime.example.objectdetection

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun Toggle(name: String, enabled: Boolean, id: String, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f))
        Switch(enabled, change, Modifier.tag(id))
    }
}

@Composable
private fun Section(name: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF15212B))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun Settings(vm: DetectorViewModel, details: () -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var o by remember(s.options) { mutableStateOf(s.options) }
    var smsReady by remember(s.options) { mutableStateOf(!s.options.sms) }
    var saving by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    var noticeError by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        noticeError = if (granted) "" else "请在系统设置中允许通知，再保存监测设置"
        if (granted) {
            saving = true
            vm.applyOptions(o)
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.export(uri)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.applyOptions(s.options, uri)
    }
    LaunchedEffect(s.loading, saving) {
        if (saving && !vm.state.value.loading) {
            saving = false
            if (vm.state.value.issue.isBlank()) back()
        }
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(back, Modifier.tag("cancel")) { Text("返回") }
            Text("监测设置", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(details, Modifier.tag("details")) { Text("运行记录") }
        }
        if (noticeError.isNotBlank()) {
            TextButton({ context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + context.packageName))) }) { Text(noticeError) }
        }
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (s.issue.isNotBlank()) Text(s.issue, color = MaterialTheme.colorScheme.error, maxLines = 3)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Section("相机与模式") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(!o.fishing, { o = o.copy(fishing = false) }, { Text("目标检测") }, Modifier.tag("detect"))
                    FilterChip(o.fishing, { o = o.copy(fishing = true) }, { Text("钓鱼看漂") }, Modifier.tag("fish"))
                }
                Toggle("前置摄像头", o.front, "front") { o = o.copy(front = it) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(!o.eco, { o = o.copy(eco = false) }, { Text("性能") }, Modifier.tag("performance"))
                    FilterChip(o.eco, { o = o.copy(eco = true) }, { Text("低功耗") }, Modifier.tag("eco"))
                }
                Text(if (o.eco) "请求 15 FPS 预览，约 7.5 次分析/秒，单线程，允许息屏。"
                    else "请求 30 FPS 预览，逐帧分析，预览时保持亮屏。", style = MaterialTheme.typography.bodySmall)
                Toggle("后台持续监测", o.background, "background") { o = o.copy(background = it) }
                Text("开启后进入设置或返回桌面仍会监测，退出任务或点常驻通知中的停止按钮可结束后台监测。", style = MaterialTheme.typography.bodySmall)
            }
            if (o.fishing) Section("浮漂跟踪") {
                Text("固定手机，返回预览点选漂尖。监测持续下沉、上顶或消失，波浪和晃动可能误报。")
                Text("位移阈值 · 画面高度的 ${o.sensitivity}%")
                Slider(o.sensitivity.toFloat(), { o = o.copy(sensitivity = it.toInt()) }, Modifier.tag("sense"), valueRange = 1f..12f, steps = 10)
            } else Section("检测模型") {
                for (file in presets.keys + s.files) {
                    val title = presets[file] ?: file.substringAfter('-').substringAfter('-')
                    Row(Modifier.fillMaxWidth().clickable { o = o.copy(file = file) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(file == o.file, null, Modifier.tag(file))
                        Text(title, Modifier.padding(start = 12.dp))
                    }
                }
                Text("三档共用 YOLOv8n 权重。输入越小，越容易漏掉远处目标。", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ picker.launch(arrayOf("*/*")) }, Modifier.tag("import"), enabled = !s.loading && o == s.options) {
                    Text("从文件导入 ONNX / ORT")
                }
                Text("先保存修改再导入。仅选可信的单文件 raw YOLO，静态 NCHW，≤64 MiB。切换后重新选择提醒类别。", style = MaterialTheme.typography.bodySmall)
                Text("本机模型转换", color = MaterialTheme.colorScheme.primary)
                val ready = !s.loading && o == s.options
                val canConvert = ready && o.file.endsWith(".onnx", true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ vm.convert(false) }, Modifier.tag("convert_onnx"), enabled = canConvert) { Text("优化 ONNX") }
                    OutlinedButton({ vm.convert(true) }, Modifier.tag("convert_ort"), enabled = canConvert) { Text("转 ORT") }
                }
                Text("对当前已保存的模型进行图优化。转换成功后在列表中选择并保存，原文件保留。", style = MaterialTheme.typography.bodySmall)
                if (s.conversion.isNotEmpty()) Text(s.conversion, Modifier.tag("conversion_result"))
                TextButton({ export.launch(o.file) }, Modifier.tag("export"), enabled = ready) { Text("导出当前模型到文件") }
                Text("置信度 ${o.threshold}%")
                Slider(o.threshold.toFloat(), { o = o.copy(threshold = it.toInt()) }, Modifier.tag("threshold"), valueRange = 10f..95f, steps = 16)
                Text("CPU 线程 · ${o.cpuThreads}")
                if (!o.eco) Slider(o.threads.toFloat(), { o = o.copy(threads = it.toInt()) }, Modifier.tag("threads"), valueRange = 1f..6f, steps = 4)
            }
            Section("提醒") {
                Toggle("启用监测提醒", o.armed, "armed") { o = o.copy(armed = it) }
                if (o.armed) {
                    if (!o.fishing) {
                        Text("指定目标 · ${o.target}")
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().tag("search"), singleLine = true, label = { Text("搜索模型类别") })
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            s.labels.filter { it.contains(query, true) }.forEach { item ->
                                FilterChip(item == o.target, { o = o.copy(target = item) }, { Text(item) })
                            }
                        }
                    }
                    Toggle("振动", o.vibrate, "vibrate") { o = o.copy(vibrate = it) }
                    Toggle("通知栏横幅", o.popup, "popup") { o = o.copy(popup = it) }
                    if (o.popup) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton({
                                Notices.banner("横幅测试 · 仅本机可见")
                                Notices.alert(context, "横幅测试 · 仅本机可见")
                            }, Modifier.tag("test_banner")) { Text("测试横幅") }
                            TextButton({ Notices.openChannel(context) }, Modifier.tag("channel_settings")) { Text("悬浮通知设置") }
                        }
                        Text("前台顶部显示 5 秒。后台请允许「目标与鱼情提醒」的悬浮通知。", style = MaterialTheme.typography.bodySmall)
                    }
                    SmsPanel(o, { o = it }, { smsReady = it })
                    Toggle("发送到飞书群", o.remote, "remote") { o = o.copy(remote = it) }
                    if (o.remote) {
                        OutlinedTextField(o.hook, { o = o.copy(hook = it.trim()) }, Modifier.fillMaxWidth().tag("hook"),
                            label = { Text("飞书机器人 Webhook") }, visualTransformation = PasswordVisualTransformation(),
                            isError = !validHook(o.hook), singleLine = true)
                        Text("只发文字。另一台手机需加入该群并开启通知。机器人关键词可设为 ONNX 视觉。")
                    }
                    if (o.background) Text("后台持续命中时，横幅和飞书按间隔重复提醒。短信在目标持续出现时只发一次。", style = MaterialTheme.typography.bodySmall)
                    Text("再次提醒间隔 · ${o.cooldown} 秒")
                    Slider(o.cooldown.toFloat(), { o = o.copy(cooldown = it.toInt()) }, Modifier.tag("cooldown"), valueRange = 5f..120f, steps = 22)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Button({
            val alerts = o.armed && o.popup
            if ((o.background || alerts) && android.os.Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else if ((o.background && !Notices.allowed(context, Notices.SERVICE)) ||
                (alerts && !Notices.allowed(context, Notices.EVENTS))) {
                noticeError = "请在系统设置中开启对应通知渠道"
            } else {
                saving = true
                vm.applyOptions(o)
            }
        }, Modifier.fillMaxWidth().padding(vertical = 10.dp).tag("save"),
            enabled = !s.loading && (!o.armed || ((o.vibrate || o.popup || o.remote || o.sms) && (!o.sms || smsReady) && (!o.remote || validHook(o.hook))))) {
            Text("保存并返回监测")
        }
    }
}
