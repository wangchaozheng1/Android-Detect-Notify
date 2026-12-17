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

    Toggle(tr(R.string.ui_sms_alerts), o.sms, "sms") { enabled ->
        if (enabled) pending = true else update(o.copy(sms = false))
    }
    if (pending) AlertDialog(
        onDismissRequest = { pending = false },
        title = { Text(tr(R.string.ui_enable_automatic_sms)) },
        text = { Text(tr(R.string.ui_requires_sim_access_and_sms_permission)) },
        confirmButton = { TextButton({
            pending = false
            ready(false)
            update(o.copy(sms = true))
            requestAccess()
        }) { Text(tr(R.string.ui_continue)) } },
        dismissButton = { TextButton({ pending = false }) { Text(tr(R.string.ui_cancel)) } }
    )
    if (o.sms) {
        if (!access || lines.isEmpty()) {
            Text(if (denied) tr(R.string.ui_allow_phone_and_sms_in_app) else tr(R.string.ui_requires_phone_and_sms_permissions_and))
            TextButton({ requestAccess(); refresh++ }) { Text(tr(R.string.ui_grant_access_and_refresh_sims)) }
        }
        Text(tr(R.string.ui_sending_sim), color = MaterialTheme.colorScheme.primary)
        for (line in lines) {
            FilterChip(o.simId == line.id, {
                val other = lines.singleOrNull { it.id != line.id }
                val wasSim = lines.any { it.phone.isNotBlank() && it.phone == domesticNumber(o.recipient) }
                update(o.copy(simId = line.id, recipient = if (wasSim || o.recipient.isBlank()) other?.phone.orEmpty() else o.recipient))
            }, { Text(line.title) }, Modifier.tag("send_sim_${line.slot + 1}"))
        }
        Text(tr(R.string.ui_prefers_a_recognized_189_number_check), style = MaterialTheme.typography.bodySmall)
        for (line in lines.filter { it.id != o.simId && it.phone.isNotEmpty() }) {
            TextButton({ update(o.copy(recipient = line.phone)) }) { Text(tr(R.string.ui_use_sim_as_recipient, line.slot + 1, maskNumber(line.phone))) }
        }
        OutlinedTextField(o.recipient, { if (it.length <= 22) update(o.copy(recipient = it)) },
            Modifier.fillMaxWidth().tag("sms_destination"), label = { Text(tr(R.string.ui_recipient_mobile_number)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            isError = error != null, supportingText = { Text(error ?: tr(R.string.ui_automatic_after_saving_carrier_sms_rates)) })
        if (status.isNotBlank()) Text(status, Modifier.tag("sms_status"))
    }
}
