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
    var o by remember(s.options) { mutableStateOf(vm.draft ?: s.options) }
    SideEffect { vm.draft = o.takeIf { it != s.options } }
    var confirmExit by remember { mutableStateOf(false) }
    fun exit() {
        if (o == s.options) back() else confirmExit = true
    }
    androidx.activity.compose.BackHandler { exit() }
    if (confirmExit) AlertDialog(onDismissRequest = { confirmExit = false },
        title = { Text("放弃未保存的修改？") },
        confirmButton = { TextButton({ o = s.options; vm.draft = null; confirmExit = false; back() }) { Text("放弃修改") } },
        dismissButton = { TextButton({ confirmExit = false }) { Text("继续编辑") } })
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
            TextButton({ exit() }, Modifier.tag("cancel")) { Text("返回") }
            Text("监测设置", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(details, Modifier.tag("details")) { Text("运行记录") }
        }
        if (o != s.options) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("尚未保存", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
            TextButton({ o = s.options; query = ""; noticeError = "" }, Modifier.tag("undo")) { Text("撤销全部") }
        }
        if (noticeError.isNotBlank()) {
            TextButton({ context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + context.packageName))) }) { Text(noticeError) }
        }
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (s.issue.isNotBlank()) Text(s.issue, color = MaterialTheme.colorScheme.error, maxLines = 3)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Section("快速开始") {
                QuickStart(o, s.loading) { o = it; query = ""; noticeError = "" }
            }
            Section("相机与模式") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(!o.fishing, { o = o.copy(fishing = false) }, { Text("目标检测") }, Modifier.tag("detect"))
                    FilterChip(o.fishing, { o = o.copy(fishing = true) }, { Text("钓鱼看漂") }, Modifier.tag("fish"))
                }
                Toggle("高清采集 · 请求 1080p", o.hd, "hd") { o = o.copy(hd = it) }
                Text("实际相机尺寸见运行记录。模型输入尺寸保持不变。", style = MaterialTheme.typography.bodySmall)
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
            if (!o.fishing) Text("下方快捷选项会关闭目标提醒、短信和飞书。保存后可重新启用。", style = MaterialTheme.typography.bodySmall)
            if (!o.fishing) Button({
                o = o.copy(file = "yolov8n.onnx", threads = 4, hd = true, eco = false, backend = "GPU",
                    armed = false, sms = false, remote = false, focus = false)
                query = ""
            }, Modifier.fillMaxWidth().tag("gpu_boost"), enabled = !s.loading) { Text("一键 GPU 加速 · 1080p / 640²") }
            if (!o.fishing) OutlinedButton({
                o = o.copy(file = "hd640.onnx", threads = 5, hd = true, eco = false, backend = "CPU",
                    armed = false, sms = false, remote = false, focus = false)
                query = ""
            }, Modifier.fillMaxWidth().tag("hd_boost"), enabled = !s.loading) { Text("CPU 高清加速 · 1080p / 640² / 5 线程") }
            if (o.fishing) Section("浮漂跟踪") {
                Text("固定手机，返回预览点选漂尖。监测持续下沉、上顶或消失，波浪和晃动可能误报。")
                Text("位移阈值 · 画面高度的 ${o.sensitivity}%")
                Slider(o.sensitivity.toFloat(), { o = o.copy(sensitivity = it.toInt()) }, Modifier.tag("sense"), valueRange = 1f..12f, steps = 10)
            } else Section("检测模型") {
                for (file in presets.keys + s.files) {
                    val title = presets[file] ?: file.substringAfter('-').substringAfter('-')
                    Row(Modifier.fillMaxWidth().clickable { if (file != o.file) { o = o.copy(file = file, threads = if (file == "hd640.onnx") 5 else o.threads, armed = false, remote = false, sms = false, focus = false); query = "" } }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(file == o.file, null, Modifier.tag(file))
                        Text(title, Modifier.padding(start = 12.dp))
                    }
                }
                if (o.file != s.options.file) Text("请先保存并加载模型，再重新选择提醒目标。")
                Text("高清加速保留 640×640 输入，半精度可能影响临界目标。精细档保留原始权重。", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ picker.launch(arrayOf("*/*")) }, Modifier.tag("import"), enabled = !s.loading && o == s.options) {
                    Text("从文件导入 ONNX / ORT")
                }
                Text("先保存修改再导入。仅选可信的单文件 raw YOLO，NCHW，动态边长默认 640，≤64 MiB。切换后重新选择提醒类别。", style = MaterialTheme.typography.bodySmall)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("置信度 ${o.threshold}%", Modifier.weight(1f))
                    TextButton({ o = o.copy(threshold = 40, threads = 3, backend = "CPU") }, Modifier.tag("reset_detect")) { Text("恢复检测参数") }
                }
                Slider(o.threshold.toFloat(), { o = o.copy(threshold = it.toInt()) }, Modifier.tag("threshold"), valueRange = 10f..95f, steps = 16)
                if (!o.eco && o.file == "yolov8n.onnx") {
                    Text("精细档推理引擎")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (name in listOf("CPU", "XNNPACK", "NNAPI", "GPU", "GPU32")) {
                            FilterChip(o.backend == name, { o = o.copy(backend = name) }, { Text(name) }, Modifier.tag("engine_$name"))
                        }
                    }
                    Text("GPU 默认允许半精度，GPU32 优先精度。NNAPI 可能仅使用系统参考实现。试跑失败切回 CPU。", style = MaterialTheme.typography.bodySmall)
                }
                Text("CPU 线程 · ${o.cpuThreads}")
                if (!o.eco) Slider(o.threads.toFloat(), { o = o.copy(threads = it.toInt()) }, Modifier.tag("threads"), valueRange = 1f..8f, steps = 6)
            }
            Section("提醒") {
                if (o.file == s.options.file || o.file in presets || o.fishing)
                    Toggle("启用监测提醒", o.armed, "armed") { o = o.copy(armed = it) }
                else Text("保存加载新模型后可设置提醒")
                if (o.armed) {
                    if (!o.fishing) {
                        val labels = if (o.file in presets && s.options.file !in presets) {
                            remember { context.resources.openRawResource(R.raw.classes).bufferedReader().use { it.readLines().filter(String::isNotBlank) } }
                        } else s.labels
                        val results = remember(labels, query) { searchLabels(labels, query) }
                        Text("指定目标 · ${o.target}  ·  ${results.size}/${labels.size}")
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().tag("search"), singleLine = true, label = { Text("搜英文或常用中文，如 猫") },
                            trailingIcon = { if (query.isNotEmpty()) TextButton({ query = "" }, Modifier.tag("clear_search")) { Text("清除") } })
                        if (results.isEmpty()) Text("没有匹配项，请清除搜索或检查模型类别")
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            results.forEach { item ->
                                FilterChip(item == o.target, { o = o.copy(target = item) }, { Text(item) }, Modifier.tag("label_$item"))
                            }
                        }
                        Toggle("只画出选中区域的目标", o.focus, "focus") { o = o.copy(focus = it) }
                        Text("中央监测范围 · 宽高各 ${o.zone}%（以目标中心为准）")
                        Slider(o.zone.toFloat(), { o = o.copy(zone = it.toInt()) }, Modifier.tag("zone"), valueRange = 30f..100f, steps = 6)
                        Text("同时至少 ${o.minimum} 个 · 连续 ${o.confirm} 帧")
                        Slider(o.minimum.toFloat(), { o = o.copy(minimum = it.toInt()) }, Modifier.tag("minimum"), valueRange = 1f..10f, steps = 8)
                        Slider(o.confirm.toFloat(), { o = o.copy(confirm = it.toInt()) }, Modifier.tag("confirm_frames"), valueRange = 1f..10f, steps = 8)
                        TextButton({ o = o.copy(zone = 100, minimum = 1, confirm = 3, focus = false) }, Modifier.tag("reset_rules")) { Text("恢复全画面 · 单目标 · 三帧") }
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
                    TextButton({ o = o.copy(remote = false, sms = false, popup = true) }, Modifier.tag("local_only")) { Text("仅本机提醒") }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (sec in listOf(15, 30, 60, 120)) FilterChip(o.cooldown == sec,
                            { o = o.copy(cooldown = sec) }, { Text("${sec}s") }, Modifier.tag("interval_$sec"))
                    }
                    Text("再次提醒间隔 · ${o.cooldown} 秒")
                    Slider(o.cooldown.toFloat(), { o = o.copy(cooldown = it.toInt()) }, Modifier.tag("cooldown"), valueRange = 5f..120f, steps = 22)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        val problem = o.problem(smsReady)
        if (problem != null) Text(problem, Modifier.tag("save_reason"), color = MaterialTheme.colorScheme.error)
        Button({
            if (o == s.options && s.issue.isEmpty()) { back(); return@Button }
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
            enabled = !s.loading && problem == null) {
            Text(if (s.loading) "处理中…" else if (o == s.options) "返回监测" else "保存并返回监测")
        }
    }
}
