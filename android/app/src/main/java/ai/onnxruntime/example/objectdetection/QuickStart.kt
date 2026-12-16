package ai.onnxruntime.example.objectdetection

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

@Composable
internal fun QuickStart(o: Options, busy: Boolean, update: (Options) -> Unit) {
    var mode by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    fun copy(url: String, message: String) {
        clipboard.setText(AnnotatedString(url))
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }
    fun open(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: android.content.ActivityNotFoundException) { copy(url, "未找到浏览器，已复制链接") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(mode == 1, { mode = if (mode == 1) 0 else 1 },
            { Text("场景 · ${scenes.size}") }, Modifier.tag("scenes"))
        FilterChip(mode == 2, { mode = if (mode == 2) 0 else 2 },
            { Text("专项模型 · ${catalog.size}") }, Modifier.tag("catalog"))
    }
    if (mode == 1) {
        Text("内置模型，无需下载。选择后关闭后台、飞书和短信，保存才生效。", style = MaterialTheme.typography.bodySmall)
        var selected by remember { mutableStateOf(scenes.first()) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            scenes.forEach { scene ->
                FilterChip(selected == scene, { selected = scene }, { Text(scene.title) }, Modifier.tag("scene_" + scene.target))
            }
        }
        Text(selected.tip)
        Text("${selected.target} · 至少 ${selected.count} 个 · ${selected.frames} 帧 · 中央 ${selected.zone}% · ${selected.cooldown} 秒")
        FilledTonalButton({ update(selected.apply(o)); mode = 0 }, Modifier.tag("apply_scene"), enabled = !busy) {
            Text("应用「${selected.title}」")
        }
    }
    if (mode == 2) {
        Text("在浏览器下载，返回后从文件导入。保留原文件名以校验完整性。", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().tag("catalog_search"),
            singleLine = true, label = { Text("按用途或作者搜索") },
            trailingIcon = { if (query.isNotEmpty()) TextButton({ query = "" }) { Text("清除") } })
        val results = catalog.filter { (it.name + it.source + it.tip).contains(query.trim(), true) }
        if (results.isEmpty()) Text("没有匹配的专项模型")
        results.forEach { model ->
            HorizontalDivider()
            Text("${model.name} · ${model.classes} 类 · ${model.size}", color = MaterialTheme.colorScheme.primary)
            Text(model.tip)
            Text("${model.source.substringBefore('/')} · ${model.license} · 文件标注 AGPL-3.0", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton({ open(model.url) }, Modifier.tag("get_" + model.file)) { Text("下载 ONNX") }
                TextButton({ open(model.origin) }) { Text("原作者") }
                TextButton({ copy(model.url, "已复制${model.name}下载链接") }) { Text("复制链接") }
            }
        }
        TextButton({ mode = 0 }) { Text("收起模型库") }
    }
}
