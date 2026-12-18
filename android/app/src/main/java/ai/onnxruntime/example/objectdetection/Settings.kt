package ai.onnxruntime.example.objectdetection

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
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
private fun Section(name: String, advanced: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (advanced) Color(0xFF292743) else Color(0xFF103330))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, color = if (advanced) Color(0xFFD4C7FF) else Color(0xFF7DEBD2), style = MaterialTheme.typography.titleMedium)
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
        title = { Text(tr(R.string.ui_discard_unsaved_changes)) },
        confirmButton = { TextButton({ o = s.options; vm.draft = null; confirmExit = false; back() }) { Text(tr(R.string.ui_discard)) } },
        dismissButton = { TextButton({ confirmExit = false }) { Text(tr(R.string.ui_keep_editing)) } })
    val context = androidx.compose.ui.platform.LocalContext.current
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(if (s.conversion.isNotBlank()) 4 else 0) }
    val uiPrefs = remember { context.getSharedPreferences("interface", 0) }
    val pager = rememberPagerState(initialPage =
        if (s.conversion.isNotBlank() || uiPrefs.getBoolean("allSettings", false)) 1 else 0
    ) { 2 }
    val scope = rememberCoroutineScope()
    val fullMode = pager.currentPage == 1
    LaunchedEffect(pager.settledPage) {
        uiPrefs.edit().putBoolean("allSettings", pager.settledPage == 1).apply()
    }
    fun switchMode(full: Boolean) {
        scope.launch { pager.animateScrollToPage(if (full) 1 else 0) }
    }
    var smsReady by remember(s.options) { mutableStateOf(!s.options.sms) }
    LaunchedEffect(s.options, page, fullMode, o.sms, o.simId, o.recipient, o.armed) {
        if ((!fullMode || page != 2 || !o.armed) && o.sms) {
            val lines = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SmsAlerts.lines(context) }
            smsReady = SmsAlerts.permitted(context, android.Manifest.permission.SEND_SMS) &&
                SmsAlerts.permitted(context, android.Manifest.permission.READ_PHONE_STATE) && smsRouteError(o, lines) == null
        }
    }
    var saving by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var noticeError by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        noticeError = if (granted) "" else tr(R.string.ui_allow_notifications_in_system_settings_before)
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
            TextButton({ exit() }, Modifier.tag("cancel")) { Text(tr(R.string.ui_back)) }
            Text(tr(R.string.ui_settings_alt), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(details, Modifier.tag("details")) { Text(tr(R.string.ui_logs_alt)) }
        }
        if (o != s.options) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.ui_unsaved_changes), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
            TextButton({ o = s.options; query = ""; noticeError = "" }, Modifier.tag("undo")) { Text(tr(R.string.ui_undo_all)) }
        }
        if (noticeError.isNotBlank()) {
            TextButton({ context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + context.packageName))) }) { Text(noticeError) }
        }
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (s.issue.isNotBlank()) Text(s.issue, color = MaterialTheme.colorScheme.error, maxLines = 3)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false, true).forEach { full ->
                val active = full == fullMode
                Surface(onClick = { switchMode(full) }, shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f).tag(if (full) "mode_all" else "mode_simple"),
                    color = if (!active) Color(0xFF192532) else if (full) Color(0xFF48427E) else Color(0xFF13554C)) {
                    Box(Modifier.heightIn(min = 48.dp).padding(6.dp), contentAlignment = Alignment.Center) {
                        Text((if (active) "✓  " else "") + tr(if (full) R.string.pref_all else R.string.pref_simple),
                            style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        val sections = listOf(tr(R.string.ui_scenes), tr(R.string.ui_detection), tr(R.string.ui_alerts), tr(R.string.ui_camera), tr(R.string.ui_models))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
            sections.forEachIndexed { index, title ->
                val active = page == index
                Surface(onClick = { page = index }, modifier = Modifier.widthIn(min = 68.dp).tag("section_$index"),
                    shape = MaterialTheme.shapes.medium,
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent) {
                    Box(Modifier.padding(horizontal = 9.dp).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        Text(title, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth().tag("settings_pager"),
            verticalAlignment = Alignment.Top, pageSpacing = 12.dp) { mode ->
        val all = mode == 1
        key(page) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(if (all) R.string.pref_key else R.string.pref_hint), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall)
                TextButton({
                    o = o.defaults(all)
                    query = ""
                    noticeError = ""
                }, Modifier.tag("defaults")) { Text(tr(R.string.pref_defaults)) }
            }
            if (page == 0) Section(tr(R.string.ui_quick_start)) {
                QuickStart(o, s.loading) { o = it; query = ""; noticeError = "" }
            }
            if (page == 3) Section(tr(R.string.gate_title)) {
                GateControls(o, all) { o = it }
                Text(tr(R.string.watch_black), style = MaterialTheme.typography.bodySmall)
            }
            if (all && page == 3) Section(tr(R.string.ui_camera_and_background), advanced = true) {
                Toggle(tr(R.string.ui_monitor_in_background), o.background, "background") { o = o.copy(background = it) }
                Text(tr(R.string.ui_monitoring_continues_in_settings_and_on), style = MaterialTheme.typography.bodySmall)
                Toggle(tr(R.string.gate_sleep), o.sleep, "sleep") { o = o.copy(sleep = it) }
                Text(tr(R.string.gate_sleep_hint), style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Text(if (o.front) tr(R.string.ui_front_camera_switch_in_preview) else tr(R.string.ui_rear_camera_switch_in_preview))
                Toggle(tr(R.string.ui_hd_capture_request_1080p), o.hd, "hd") { o = o.copy(hd = it) }
                Text(if (o.eco) tr(R.string.ui_eco_request_fps_allow_screen_sleep, o.cameraRate) else tr(R.string.ui_request_30_fps_see_logs_for))
                if (o.eco) {
                    Text(tr(R.string.ui_eco_camera_frame_rate))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (rate in listOf(10, 15)) FilterChip(o.cameraRate == rate,
                            { o = o.copy(ecoRate = rate) }, { Text("$rate FPS") }, Modifier.tag("camera_$rate"))
                    }
                    Text(tr(R.string.ui_with_hd_off_prefers_640_360), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (page == 1 && o.fishing) Section(tr(R.string.ui_float_tracking)) {
                Text(tr(R.string.ui_mount_your_phone_and_tap_the_alt))
                Text(tr(R.string.ui_movement_threshold_of_frame_height, o.sensitivity))
                Slider(o.sensitivity.toFloat(), { o = o.copy(sensitivity = it.toInt()) }, Modifier.tag("sense"), valueRange = 1f..12f, steps = 10)
            }
            if (page == 1 && !o.fishing) Section(tr(R.string.ui_detection_alt, o.sceneTitle)) {
                if (o.file in presets) {
                    tiers.forEachIndexed { index, title ->
                        Row(Modifier.fillMaxWidth().tag("tier_$index").clickable { o = o.profile(index) }
                            .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(o.tier == index, null)
                            Text(title, Modifier.padding(start = 12.dp))
                        }
                    }
                    Text(when (o.tier) {
                        0 -> tr(R.string.ui_128_256_request_fps_analyze_about, o.cameraRate)
                        1 -> tr(R.string.ui_640_640_real_time_detection_gpu)
                        else -> tr(R.string.ui_640_640_higher_numerical_precision_for)
                    }, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(tr(R.string.ui_this_scene_uses_a_dedicated_model))
                    Toggle(tr(R.string.ui_power_saving), o.eco, "eco") { o = o.copy(eco = it) }
                }
            }
            if (all && page == 1 && !o.fishing) Section(tr(R.string.pref_tuning), advanced = true) {
                EnginePicker(o) { o = it }
                HorizontalDivider()
                Text(tr(R.string.ui_confidence, o.threshold))
                Slider(o.threshold.toFloat(), { o = o.copy(threshold = it.toInt()) }, Modifier.tag("threshold"), valueRange = 10f..95f, steps = 16)
                TextButton({ o = o.copy(threshold = 40, threads = 3) }, Modifier.tag("reset_detect")) { Text(tr(R.string.ui_reset_threshold_and_threads)) }
            }
            if (page == 4) Section(tr(R.string.ui_manage_models)) {
                Text(tr(R.string.ui_current, o.sceneTitle))
                Text(tr(R.string.ui_select_one_onnx_file_to_read))
                if (all) Text(tr(R.string.ui_float32_nchw_raw_yolo_up_to), style = MaterialTheme.typography.bodySmall)
                val ready = !s.loading && o == s.options
                if (!ready && !s.loading) Text(tr(R.string.ui_save_or_undo_changes_before_importing))
                Button({ picker.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().tag("import"), enabled = ready) {
                    Text(if (s.loading) tr(R.string.ui_working) else tr(R.string.ui_import_onnx_ort))
                }
                if (s.conversion.isNotEmpty()) Text(s.conversion, Modifier.tag("conversion_result"))
                if (s.files.isNotEmpty()) {
                    Text(tr(R.string.ui_my_models, s.files.size))
                    Text(tr(R.string.ui_the_opt_suffix_marks_an_older), style = MaterialTheme.typography.bodySmall)
                    s.files.forEach { file ->
                        Row(Modifier.fillMaxWidth().clickable {
                            if (file != o.file) { o = o.selectFile(file); query = "" }
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(o.file == file, null)
                            Text(file.substringAfter('-').substringAfter('-'), Modifier.padding(start = 10.dp))
                        }
                    }
                }
            }
            if (all && page == 4) Section(tr(R.string.ui_export_and_convert), advanced = true) {
                val ready = !s.loading && o == s.options
                TextButton({ export.launch(o.file) }, Modifier.tag("export"), enabled = ready) { Text(tr(R.string.ui_export_current_model)) }
                if (o.file.endsWith(".onnx", true)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ vm.convert(false) }, Modifier.tag("convert_onnx"), enabled = ready) { Text(tr(R.string.ui_save_optimized_copy)) }
                        OutlinedButton({ vm.convert(true) }, Modifier.tag("convert_ort"), enabled = ready) { Text(tr(R.string.ui_save_as_ort)) }
                    }
                }
            }
            if (page == 2) Section(tr(R.string.ui_alerts_alt, o.sceneTitle)) {
                if (o.file == s.options.file || o.file in presets || o.fishing)
                    Toggle(tr(R.string.ui_enable_alerts), o.armed, "armed") { o = o.copy(armed = it) }
                else Text(tr(R.string.ui_save_to_load_the_new_model))
                if (o.armed) {
                    if (!all && (o.remote || o.sms)) {
                        TextButton({ page = 2; switchMode(true) }, Modifier.tag("external_summary")) {
                            Text(tr(R.string.pref_channels, listOfNotNull("SMS".takeIf { o.sms },
                                "Feishu".takeIf { o.remote }).joinToString(" + ")))
                        }
                    }
                    Toggle(tr(R.string.ui_vibrate), o.vibrate, "vibrate") { o = o.copy(vibrate = it) }
                    Toggle(tr(R.string.ui_heads_up_notifications), o.popup, "popup") { o = o.copy(popup = it) }
                    if (!all && !o.fishing) TextButton({ switchMode(true) }, Modifier.tag("edit_target")) {
                        Text(tr(R.string.home_target, o.reportName))
                    }
                }
            }
            if (all && page == 2 && o.armed && !o.fishing) {
                Section(tr(R.string.home_classes), advanced = true) {
                        val labels = if (o.file in presets && s.options.file !in presets) {
                            remember { context.resources.openRawResource(R.raw.classes).bufferedReader().use { it.readLines().filter(String::isNotBlank) } }
                        } else s.labels
                        val results = remember(labels, query) { searchLabels(labels, query) }
                        Text(tr(R.string.ui_model_class_alert_name, results.size, labels.size))
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().tag("search"), singleLine = true,
                            label = { Text(tr(R.string.ui_search_classes)) }, trailingIcon = {
                                if (query.isNotEmpty()) TextButton({ query = "" }) { Text(tr(R.string.ui_clear)) }
                            })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f).heightIn(max = 210.dp).verticalScroll(rememberScrollState())) {
                                if (results.isEmpty()) Text(tr(R.string.ui_no_matches))
                                results.forEach { item ->
                                    FilterChip(item == o.target, {
                                        o = o.copy(target = item, scene = if (item == o.target) o.scene else "")
                                    }, { Text(displayClass(item)) }, Modifier.tag("label_$item"))
                                }
                            }
                            Column(Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(displayClass(o.target), color = MaterialTheme.colorScheme.primary)
                                OutlinedTextField(o.alertNames[o.nameKey].orEmpty(), { o = o.renameTarget(it) },
                                    Modifier.fillMaxWidth().tag("report_name"), label = { Text(tr(R.string.ui_alert_name)) },
                                    placeholder = { Text(if (o.target == "person") tr(R.string.ui_e_g_visitor) else o.target) }, singleLine = true)
                                Text(tr(R.string.ui_detected_1, o.reportName), Modifier.tag("report_preview"), style = MaterialTheme.typography.bodySmall)
                                if (o.target == "person") TextButton({ o = o.renameTarget(tr(R.string.ui_visitor)) }, Modifier.tag("alias_person")) { Text(tr(R.string.ui_use_visitor)) }
                                if (o.nameKey in o.alertNames) TextButton({ o = o.renameTarget("") }) { Text(tr(R.string.ui_original)) }
                            }
                        }
                        Text(tr(R.string.ui_used_in_banners_feishu_sms_and), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (all && page == 2 && o.armed) {
                if (!o.fishing) Section(tr(R.string.pref_rules), advanced = true) {
                    Toggle(tr(R.string.ui_show_only_targets_in_the_zone), o.focus, "focus") { o = o.copy(focus = it) }
                    Text(tr(R.string.ui_center_zone_of_width_and_height, o.zone))
                    Slider(o.zone.toFloat(), { o = o.copy(zone = it.toInt()) }, Modifier.tag("zone"), valueRange = 30f..100f, steps = 6)
                    Text(tr(R.string.ui_at_least_at_once_consecutive_frames, o.minimum, o.confirm))
                    Slider(o.minimum.toFloat(), { o = o.copy(minimum = it.toInt()) }, Modifier.tag("minimum"), valueRange = 1f..10f, steps = 8)
                    Slider(o.confirm.toFloat(), { o = o.copy(confirm = it.toInt()) }, Modifier.tag("confirm_frames"), valueRange = 1f..10f, steps = 8)
                    TextButton({ o = o.copy(zone = 100, minimum = 1, confirm = 3, focus = false) }, Modifier.tag("reset_rules")) { Text(tr(R.string.ui_reset_to_full_frame_one_target)) }
                }
                Section(tr(R.string.pref_delivery), advanced = true) {
                    if (o.popup) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton({
                                Notices.banner(tr(R.string.ui_test_banner_only_on_this_device))
                                Notices.alert(context, tr(R.string.ui_test_banner_only_on_this_device))
                            }, Modifier.tag("test_banner")) { Text(tr(R.string.ui_test_banner)) }
                            TextButton({ Notices.openChannel(context) }, Modifier.tag("channel_settings")) { Text(tr(R.string.ui_banner_settings)) }
                        }
                        Text(tr(R.string.ui_shown_for_5_seconds_in_the), style = MaterialTheme.typography.bodySmall)
                    }
                    SmsPanel(o, { o = it }, { smsReady = it })
                    Toggle(tr(R.string.ui_send_to_feishu_group), o.remote, "remote") { o = o.copy(remote = it) }
                    if (o.remote) {
                        OutlinedTextField(o.hook, { o = o.copy(hook = it.trim()) }, Modifier.fillMaxWidth().tag("hook"),
                            label = { Text(tr(R.string.ui_feishu_bot_webhook)) }, visualTransformation = PasswordVisualTransformation(),
                            isError = !validHook(o.hook), singleLine = true)
                        Text(tr(R.string.ui_text_only_join_the_group_on))
                    }
                    if (o.background) Text(tr(R.string.ui_while_a_target_remains_in_view), style = MaterialTheme.typography.bodySmall)
                    TextButton({ o = o.copy(remote = false, sms = false, popup = true) }, Modifier.tag("local_only")) { Text(tr(R.string.ui_local_alerts_only)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (sec in listOf(15, 30, 60, 120)) FilterChip(o.cooldown == sec,
                            { o = o.copy(cooldown = sec) }, { Text("${sec}s") }, Modifier.tag("interval_$sec"))
                    }
                    Text(tr(R.string.ui_repeat_interval_s, o.cooldown))
                    Slider(o.cooldown.toFloat(), { o = o.copy(cooldown = it.toInt()) }, Modifier.tag("cooldown"), valueRange = 5f..120f, steps = 22)
                }
            }
            if (all && page == 0) Section(tr(R.string.home_controls), advanced = true) {
                Text(tr(R.string.home_hint), style = MaterialTheme.typography.bodySmall)
                HomeButton.entries.forEach { button ->
                    Toggle(tr(button.label), o.shows(button), "home_${button.name}") {
                        o = o.show(button, it)
                    }
                }
                TextButton({ o = o.copy(hiddenButtons = emptySet()) }, Modifier.tag("home_reset")) {
                    Text(tr(R.string.home_reset))
                }
            }
            if (page == 0) LanguageMenu()
            Spacer(Modifier.height(4.dp))
        }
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
                noticeError = tr(R.string.ui_enable_the_notification_channel_in_system)
            } else {
                saving = true
                vm.applyOptions(o)
            }
        }, Modifier.fillMaxWidth().padding(vertical = 10.dp).tag("save"),
            enabled = !s.loading && problem == null) {
            Text(if (s.loading) tr(R.string.ui_working) else if (o == s.options) tr(R.string.ui_return_to_preview) else tr(R.string.ui_save_and_return))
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
            Text(tr(R.string.ui_engine, chosen) + if (expanded) "▴" else "▾")
        }
    }
    if (expanded) {
        if (selectable) {
            Text(tr(R.string.ui_recommended_order_select_which_processor_runs), style = MaterialTheme.typography.bodySmall)
            engines.filterKeys { !o.smallGpuModel || it == "GPU" || it == "CPU" }.forEach { (name, info) ->
                Column(Modifier.fillMaxWidth().tag("engine_$name").clickable { update(o.engineChoice(name)); expanded = true }
                    .padding(vertical = 6.dp)) {
                    Text(if (name == chosen) "✓ $name" else name, color = if (name == chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    if (name == chosen) Text(if (o.smallGpuModel && name == "CPU") tr(R.string.ui_one_cpu_thread_on_the_same) else info, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else Text(tr(R.string.ui_this_model_runs_on_cpu_general))
        if (!o.gpu && !o.eco && chosen != "NNAPI") {
            Text(tr(R.string.ui_cpu_threads, o.cpuThreads))
            Slider(o.threads.toFloat(), { update(o.copy(threads = it.toInt())) }, Modifier.tag("threads"), valueRange = 1f..8f, steps = 6)
        }
    } else if (selectable) Text(if (o.smallGpuModel && chosen == "CPU") tr(R.string.ui_one_thread_on_the_same_small) else engines.getValue(chosen), style = MaterialTheme.typography.bodySmall)
}
