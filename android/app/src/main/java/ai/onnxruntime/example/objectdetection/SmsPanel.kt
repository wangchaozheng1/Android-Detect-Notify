package ai.onnxruntime.example.objectdetection

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SmsPanel(o: Options, update: (Options) -> Unit, ready: (Boolean) -> Unit) {
    val context = LocalContext.current
    val status by SmsAlerts.status.collectAsStateWithLifecycle()
    var lines by remember { mutableStateOf(emptyList<LineChoice>()) }
    var refresh by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        denied = !SmsAlerts.permitted(context, Manifest.permission.READ_PHONE_STATE) ||
            !SmsAlerts.permitted(context, Manifest.permission.SEND_SMS)
        refresh++
    }
    fun requestAccess() {
        val permissions = mutableListOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.SEND_SMS)
        if (Build.VERSION.SDK_INT >= 26) permissions.add(Manifest.permission.READ_PHONE_NUMBERS)
        permission.launch(permissions.toTypedArray())
    }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }
    val latest by rememberUpdatedState(o)
    LaunchedEffect(refresh, o.sms) {
        if (!o.sms) return@LaunchedEffect
        lines = withContext(Dispatchers.IO) { SmsAlerts.lines(context) }
        val suggested = suggestRoute(lines, latest)
        if (suggested != latest) update(suggested)
    }
    val access = SmsAlerts.permitted(context, Manifest.permission.SEND_SMS) &&
        SmsAlerts.permitted(context, Manifest.permission.READ_PHONE_STATE)
    val error = smsRouteError(o, lines)
    LaunchedEffect(o.sms, access, error) { ready(!o.sms || (access && error == null)) }

    Toggle("短信提醒", o.sms, "sms") { enabled ->
        if (enabled) pending = true else update(o.copy(sms = false))
    }
    if (pending) AlertDialog(
        onDismissRequest = { pending = false },
        title = { Text("启用自动短信提醒？") },
        text = { Text("需要读取 SIM 卡信息和发送短信权限。保存后，每次触发提醒会用指定卡发送一条短信，可能产生费用。请核对发信卡和收件号码。") },
        confirmButton = { TextButton({
            pending = false
            ready(false)
            update(o.copy(sms = true))
            requestAccess()
        }) { Text("继续设置") } },
        dismissButton = { TextButton({ pending = false }) { Text("取消") } }
    )
    if (o.sms) {
        if (!access || lines.isEmpty()) {
            Text(if (denied) "权限未开启，请在应用权限中允许电话和短信。" else "需要电话和短信权限及可用 SIM 卡。")
            TextButton({ requestAccess(); refresh++ }) { Text("授权并刷新卡槽") }
        }
        Text("发信卡", color = MaterialTheme.colorScheme.primary)
        for (line in lines) {
            FilterChip(o.simId == line.id, {
                val other = lines.singleOrNull { it.id != line.id }
                val wasSim = lines.any { it.phone.isNotBlank() && it.phone == domesticNumber(o.recipient) }
                update(o.copy(simId = line.id, recipient = if (wasSim || o.recipient.isBlank()) other?.phone.orEmpty() else o.recipient))
            }, { Text(line.title) }, Modifier.tag("send_sim_${line.slot + 1}"))
        }
        Text("优先选择可识别的 189 号码。号码未知时请按卡槽核对。", style = MaterialTheme.typography.bodySmall)
        for (line in lines.filter { it.id != o.simId && it.phone.isNotEmpty() }) {
            TextButton({ update(o.copy(recipient = line.phone)) }) { Text("收件人用 SIM ${line.slot + 1} · ${maskNumber(line.phone)}") }
        }
        OutlinedTextField(o.recipient, { if (it.length <= 22) update(o.copy(recipient = it)) },
            Modifier.fillMaxWidth().tag("sms_destination"), label = { Text("收件手机号") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            isError = error != null, supportingText = { Text(error ?: "保存后自动发送，短信按运营商资费计费") })
        if (status.isNotBlank()) Text(status, Modifier.tag("sms_status"))
    }
}
