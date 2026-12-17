package ai.onnxruntime.example.objectdetection

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun QuickStart(o: Options, busy: Boolean, update: (Options) -> Unit) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val regular = scenes.firstOrNull { it.title == o.sceneTitle }
    val item = specialties[o.file]?.takeUnless { o.fishing }
    Text(tr(R.string.ui_scene, o.sceneTitle), Modifier.tag("scene_current"), style = MaterialTheme.typography.titleLarge)
    Text(when {
        o.fishing -> tr(R.string.ui_mount_your_phone_and_tap_the)
        regular != null -> regular.tip
        item != null -> item.tip
        else -> tr(R.string.ui_choose_a_class_in_alerts_or)
    })
    if (regular != null) Text(tr(R.string.ui_minimum_frames_center, o.target, o.minimum, o.confirm, o.zone))
    if (item != null) {
        Text(tr(R.string.ui_classes_agpl_3_0, item.classes, o.stageSize, item.source.substringBefore('/'), item.license),
            style = MaterialTheme.typography.bodySmall)
        TextButton({
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(item.origin))) }
                .onFailure { android.widget.Toast.makeText(context, tr(R.string.ui_no_browser_found), android.widget.Toast.LENGTH_SHORT).show() }
        }) { Text(tr(R.string.ui_model_source)) }
    }
    OutlinedButton({ expanded = !expanded }, Modifier.fillMaxWidth().tag("scenes"), enabled = !busy) {
        Text(if (expanded) tr(R.string.ui_hide_scenes) else tr(R.string.ui_change_scene))
    }
    if (!expanded) return
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().tag("scene_search"),
        singleLine = true, label = { Text(tr(R.string.ui_search_scenes_targets_or_authors)) })
    Text(tr(R.string.ui_save_at_the_bottom_presets_turn), style = MaterialTheme.typography.bodySmall)
    fun choose(next: Options) {
        update(next)
        query = ""
        expanded = false
    }
    val key = query.trim()
    val base = o.copy(scene = "", fishing = false, armed = false, sms = false, remote = false,
        focus = false, minimum = 1, confirm = 3, zone = 100, background = false, target = "person")
    var found = false
    if (localizedName(R.string.ui_general_detection, "通用检测").contains(key, true)) {
        found = true
        SceneRow(localizedName(R.string.ui_general_detection, "通用检测"), tr(R.string.ui_default_balanced_gpu), "general", o) { choose(base.profile(1)) }
    }
    if (tr(R.string.ui_fishing_float_bobber).contains(key, true)) {
        found = true
        SceneRow(localizedName(R.string.ui_fishing_float, "钓鱼看漂"), tr(R.string.ui_tap_the_tip_to_track_vertical), "fish", o) {
            choose(base.profile(1).copy(fishing = true, popup = true, vibrate = true, armed = true))
        }
    }
    scenes.filter { (it.title + it.target + it.tip).contains(key,true) }.forEach { scene ->
        found = true
        SceneRow(scene.title, scene.tip, scene.target, o) { choose(scene.apply(o)) }
    }
    catalog.filter { (it.name + it.tip + it.source).contains(key,true) }.forEach { model ->
        found = true
        SceneRow(model.name, model.tip, model.bundled, o) { choose(base.selectFile(model.bundled)) }
    }
    if (!found) Text(tr(R.string.ui_no_matching_scenes))
}

@Composable
private fun SceneRow(title: String, tip: String, id: String, current: Options, choose: () -> Unit) {
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().tag("scene_$id").clickable(onClick = choose).padding(vertical = 6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(tip, style = MaterialTheme.typography.bodySmall)
        }
        if (title == current.sceneTitle) Text(tr(R.string.ui_active), color = MaterialTheme.colorScheme.primary)
    }
}
