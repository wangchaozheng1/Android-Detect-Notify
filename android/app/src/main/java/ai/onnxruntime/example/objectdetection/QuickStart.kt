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
    Text("当前场景 · ${o.sceneTitle}", Modifier.tag("scene_current"), style = MaterialTheme.typography.titleLarge)
    Text(when {
        o.fishing -> "固定手机，返回预览点选漂尖。持续下沉、上顶和消失会触发漂相判断。"
        regular != null -> regular.tip
        item != null -> item.tip
        else -> "在提醒中选择要检测的类别，或直接使用预设场景。"
    })
    if (regular != null) Text("${o.target} · 至少 ${o.minimum} 个 · 连续 ${o.confirm} 帧 · 中央 ${o.zone}%")
    if (item != null) {
        Text("${item.classes} 类 · ${o.stageSize}² · ${item.source.substringBefore('/')} · ${item.license} / AGPL-3.0",
            style = MaterialTheme.typography.bodySmall)
        TextButton({
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(item.origin))) }
                .onFailure { android.widget.Toast.makeText(context, "未找到浏览器", android.widget.Toast.LENGTH_SHORT).show() }
        }) { Text("查看模型出处") }
    }
    OutlinedButton({ expanded = !expanded }, Modifier.fillMaxWidth().tag("scenes"), enabled = !busy) {
        Text(if (expanded) "收起场景" else "切换场景")
    }
    if (!expanded) return
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().tag("scene_search"),
        singleLine = true, label = { Text("搜索场景、目标或作者") })
    Text("选择后点底部保存。预设会关闭短信和飞书，生活场景会开启本机提醒。", style = MaterialTheme.typography.bodySmall)
    fun choose(next: Options) {
        update(next)
        query = ""
        expanded = false
    }
    val key = query.trim()
    val base = o.copy(scene = "", fishing = false, armed = false, sms = false, remote = false,
        focus = false, minimum = 1, confirm = 3, zone = 100, background = false, target = "person")
    var found = false
    if ("通用检测".contains(key)) {
        found = true
        SceneRow("通用检测", "默认均衡 · GPU", "general", o) { choose(base.profile(1)) }
    }
    if ("钓鱼看漂浮漂".contains(key)) {
        found = true
        SceneRow("钓鱼看漂", "点选漂尖 · 跟踪上下位移", "fish", o) {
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
    if (!found) Text("未找到匹配场景")
}

@Composable
private fun SceneRow(title: String, tip: String, id: String, current: Options, choose: () -> Unit) {
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().tag("scene_$id").clickable(onClick = choose).padding(vertical = 6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(tip, style = MaterialTheme.typography.bodySmall)
        }
        if (title == current.sceneTitle) Text("当前", color = MaterialTheme.colorScheme.primary)
    }
}
