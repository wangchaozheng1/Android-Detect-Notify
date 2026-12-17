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
    val context = androidx.compose.ui.platform.LocalContext.current
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(if (s.conversion.isNotBlank()) 4 else 0) }
    var smsReady by remember(s.options) { mutableStateOf(!s.options.sms) }
    LaunchedEffect(s.options, page, o.sms) {
        if (page != 2 && o.sms) {
            val lines = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SmsAlerts.lines(context) }
            smsReady = SmsAlerts.permitted(context, android.Manifest.permission.SEND_SMS) &&
                SmsAlerts.permitted(context, android.Manifest.permission.READ_PHONE_STATE) && smsRouteError(o, lines) == null
        }
    }
    var saving by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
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
        val sections = listOf("场景", "检测", "提醒", "相机", "模型库")
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            sections.forEachIndexed { index, title ->
                val active = page == index
                Surface(onClick = { page = index }, modifier = Modifier.weight(1f).tag("section_$index"),
                    shape = MaterialTheme.shapes.medium,
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent) {
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        Text(title, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        key(page) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (page == 0) Section("快速开始") {
                QuickStart(o, s.loading) { o = it; query = ""; noticeError = "" }
            }
            if (page == 3) Section("相机与后台") {
                Text(if (o.front) "当前前置 · 可在预览页一键切换" else "当前后置 · 可在预览页一键切换")
                Toggle("高清采集 · 请求 1080p", o.hd, "hd") { o = o.copy(hd = it) }
                Text(if (o.eco) "低功耗 · 请求 ${o.cameraRate} FPS，允许息屏" else "请求 30 FPS · 实际分辨率见运行记录")
                if (o.eco) {
                    Text("低功耗相机帧率")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (rate in listOf(10, 15)) FilterChip(o.cameraRate == rate,
                            { o = o.copy(ecoRate = rate) }, { Text("$rate FPS") }, Modifier.tag("camera_$rate"))
                    }
                    Text("关闭高清后优先 640×360。按设备支持选择相近帧率，实际速度见预览页。", style = MaterialTheme.typography.bodySmall)
                }
                Toggle("后台持续监测", o.background, "background") { o = o.copy(background = it) }
                Text("开启后进入设置或返回桌面仍会监测，点击常驻通知中的停止按钮可结束。", style = MaterialTheme.typography.bodySmall)
            }
            if (page == 1 && o.fishing) Section("浮漂跟踪") {
                Text("固定手机并点选漂尖。波浪和晃动可能引起误报。")
                Text("位移阈值 · 画面高度的 ${o.sensitivity}%")
                Slider(o.sensitivity.toFloat(), { o = o.copy(sensitivity = it.toInt()) }, Modifier.tag("sense"), valueRange = 1f..12f, steps = 10)
            }
            if (page == 1 && !o.fishing) Section("检测 · ${o.sceneTitle}") {
                if (o.file in presets) {
                    tiers.forEachIndexed { index, title ->
                        Row(Modifier.fillMaxWidth().tag("tier_$index").clickable { o = o.profile(index) }
                            .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(o.tier == index, null)
                            Text(title, Modifier.padding(start = 12.dp))
                        }
                    }
                    Text(when (o.tier) {
                        0 -> "128×256 · 相机请求 ${o.cameraRate} FPS，约每两帧检测一次。可在相机页调节。"
                        1 -> "640 × 640 · 优先实时检测，默认使用 GPU。"
                        else -> "640 × 640 · 优先保留计算精度，适合检查临界目标。"
                    }, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("当前场景使用专用权重。切换到通用检测可选择三档。")
                    Toggle("低功耗运行", o.eco, "eco") { o = o.copy(eco = it) }
                }
                EnginePicker(o) { o = it }
                HorizontalDivider()
                Text("置信度 ${o.threshold}%")
                Slider(o.threshold.toFloat(), { o = o.copy(threshold = it.toInt()) }, Modifier.tag("threshold"), valueRange = 10f..95f, steps = 16)
                TextButton({ o = o.copy(threshold = 40, threads = 3) }, Modifier.tag("reset_detect")) { Text("恢复默认阈值和线程数") }
            }
            if (page == 4) Section("导入与管理") {
                Text("当前 · ${o.sceneTitle}")
                Text("选择单个 ONNX → 自动读取类别 → 优化并试运行。成功后启用并关闭原提醒，源文件不变。")
                Text("支持 ≤64 MiB 的 Float32 NCHW raw YOLO。优先读内嵌 names，无需类别文件。缺少名称时按输出推断 COCO 或按编号显示，请核对后再设置提醒。", style = MaterialTheme.typography.bodySmall)
                val ready = !s.loading && o == s.options
                if (!ready && !s.loading) Text("先保存或撤销当前设置，再导入或导出。")
                Button({ picker.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().tag("import"), enabled = ready) {
                    Text(if (s.loading) "处理中…" else "导入 ONNX / ORT")
                }
                if (s.conversion.isNotEmpty()) Text(s.conversion, Modifier.tag("conversion_result"))
                if (s.files.isNotEmpty()) {
                    Text("我的模型 · ${s.files.size}")
                    Text("名称末尾的 -opt 表示以前生成的优化副本。", style = MaterialTheme.typography.bodySmall)
                    s.files.forEach { file ->
                        Row(Modifier.fillMaxWidth().clickable {
                            if (file != o.file) { o = o.selectFile(file); query = "" }
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(o.file == file, null)
                            Text(file.substringAfter('-').substringAfter('-'), Modifier.padding(start = 10.dp))
                        }
                    }
                }
                HorizontalDivider()
                Text("导出与转换")
                TextButton({ export.launch(o.file) }, Modifier.tag("export"), enabled = ready) { Text("导出当前模型到文件") }
                if (o.file.endsWith(".onnx", true)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ vm.convert(false) }, Modifier.tag("convert_onnx"), enabled = ready) { Text("另存优化副本") }
                        OutlinedButton({ vm.convert(true) }, Modifier.tag("convert_ort"), enabled = ready) { Text("另存 ORT") }
                    }
                }
            }
            if (page == 2) Section("监测提醒 · ${o.sceneTitle}") {
                if (o.file == s.options.file || o.file in presets || o.fishing)
                    Toggle("启用监测提醒", o.armed, "armed") { o = o.copy(armed = it) }
                else Text("保存加载新模型后可设置提醒")
                if (o.armed) {
                    if (!o.fishing) {
                        val labels = if (o.file in presets && s.options.file !in presets) {
                            remember { context.resources.openRawResource(R.raw.classes).bufferedReader().use { it.readLines().filter(String::isNotBlank) } }
                        } else s.labels
                        val results = remember(labels, query) { searchLabels(labels, query) }
                        Text("模型类别 → 通报名称 · ${results.size}/${labels.size}")
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().tag("search"), singleLine = true,
                            label = { Text("搜索模型类别") }, trailingIcon = {
                                if (query.isNotEmpty()) TextButton({ query = "" }) { Text("清除") }
                            })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f).heightIn(max = 210.dp).verticalScroll(rememberScrollState())) {
                                if (results.isEmpty()) Text("没有匹配项")
                                results.forEach { item ->
                                    FilterChip(item == o.target, {
                                        o = o.copy(target = item, scene = if (item == o.target) o.scene else "")
                                    }, { Text(item) }, Modifier.tag("label_$item"))
                                }
                            }
                            Column(Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(o.target, color = MaterialTheme.colorScheme.primary)
                                OutlinedTextField(o.alertNames[o.nameKey].orEmpty(), { o = o.renameTarget(it) },
                                    Modifier.fillMaxWidth().tag("report_name"), label = { Text("通报名称") },
                                    placeholder = { Text(if (o.target == "person") "例如 人" else o.target) }, singleLine = true)
                                Text("检测到 ${o.reportName} × 1", Modifier.tag("report_preview"), style = MaterialTheme.typography.bodySmall)
                                if (o.target == "person") TextButton({ o = o.renameTarget("人") }, Modifier.tag("alias_person")) { Text("使用「人」") }
                                if (o.nameKey in o.alertNames) TextButton({ o = o.renameTarget("") }) { Text("恢复原名") }
                            }
                        }
                        Text("名称用于横幅、飞书、短信和提醒记录，不影响识别。", style = MaterialTheme.typography.bodySmall)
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


@Composable
private fun EnginePicker(o: Options, update: (Options) -> Unit) {
    var expanded by remember(o.eco) { mutableStateOf(false) }
    val selectable = o.smallGpuModel || o.file in listOf("hd640.onnx", "yolov8n.onnx") && !o.eco
    val chosen = o.provider
    Box {
        OutlinedButton({ expanded = !expanded }, Modifier.fillMaxWidth().tag("engines")) {
            Text("推理引擎 · $chosen  " + if (expanded) "▴" else "▾")
        }
    }
    if (expanded) {
        if (selectable) {
            Text("按推荐顺序排列 · 引擎决定由哪种处理器运行模型", style = MaterialTheme.typography.bodySmall)
            engines.filterKeys { !o.smallGpuModel || it == "GPU" || it == "CPU" }.forEach { (name, info) ->
                Column(Modifier.fillMaxWidth().tag("engine_$name").clickable { update(o.engineChoice(name)); expanded = true }
                    .padding(vertical = 6.dp)) {
                    Text(if (name == chosen) "✓ $name" else name, color = if (name == chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    if (name == chosen) Text(if (o.smallGpuModel && name == "CPU") "单线程运行相同小模型，可与 GPU 对比。" else info, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else Text("当前模型使用 CPU。通用检测的均衡和高准确率档支持 GPU。")
        if (!o.gpu && !o.eco && chosen != "NNAPI") {
            Text("CPU 线程 · ${o.cpuThreads}")
            Slider(o.threads.toFloat(), { update(o.copy(threads = it.toInt())) }, Modifier.tag("threads"), valueRange = 1f..8f, steps = 6)
        }
    } else if (selectable) Text(if (o.smallGpuModel && chosen == "CPU") "单线程运行相同小模型" else engines.getValue(chosen), style = MaterialTheme.typography.bodySmall)
}
