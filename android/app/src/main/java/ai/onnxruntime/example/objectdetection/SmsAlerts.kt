package ai.onnxruntime.example.objectdetection

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow

internal object SmsAlerts {
    val status = MutableStateFlow("")
    fun permitted(c: Context, permission: String) =
        c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION", "MissingPermission")
    fun lines(c: Context): List<LineChoice> {
        if (!permitted(c, Manifest.permission.READ_PHONE_STATE)) return emptyList()
        val manager = c.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        return runCatching {
            manager.activeSubscriptionInfoList.orEmpty().filter { it.simSlotIndex >= 0 }.map { sub ->
                val number = runCatching {
                    if (Build.VERSION.SDK_INT >= 33) manager.getPhoneNumber(sub.subscriptionId) else sub.number
                }.getOrNull().orEmpty()
                LineChoice(sub.subscriptionId, sub.simSlotIndex, sub.carrierName?.toString().orEmpty(), domesticNumber(number))
            }.sortedBy { it.slot }
        }.getOrDefault(emptyList())
    }

    fun report(message: String) {
        status.value = message
        Log.i("ORTObjectDetection", message)
    }

    @Suppress("DEPRECATION", "MissingPermission")
    fun send(c: Context, o: Options, message: String) {
        if (!o.armed || !o.sms) return
        if (!permitted(c, Manifest.permission.SEND_SMS)) return report(tr(R.string.ui_sms_not_sent_permission_required))
        val lines = lines(c)
        smsRouteError(o, lines)?.let { return report(tr(R.string.ui_sms_not_sent, it)) }
        val slot = lines.single { it.id == o.simId }.slot + 1
        try {
            val manager = if (Build.VERSION.SDK_INT >= 31)
                requireNotNull(c.getSystemService(SmsManager::class.java)).createForSubscriptionId(o.simId)
            else SmsManager.getSmsManagerForSubscriptionId(o.simId)
            val intent = Intent(c, SmsResultReceiver::class.java).putExtra("slot", slot)
            val result = PendingIntent.getBroadcast(c, android.os.SystemClock.elapsedRealtime().toInt(), intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
            report(tr(R.string.ui_sim_sending_sms, slot))
            manager.sendTextMessage(domesticNumber(o.recipient), null, smsBody(message), result, null)
        } catch (e: Exception) {
            report(tr(R.string.ui_sim_sms_not_sent_check_permissions, slot))
        }
    }
}

internal class SmsResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = intent.getIntExtra("slot", 0)
        val result = when (resultCode) {
            Activity.RESULT_OK -> tr(R.string.ui_sms_sent)
            SmsManager.RESULT_ERROR_NO_SERVICE -> tr(R.string.ui_sms_failed_no_service)
            SmsManager.RESULT_ERROR_RADIO_OFF -> tr(R.string.ui_sms_failed_cellular_radio_off)
            else -> tr(R.string.ui_sms_failed_code, resultCode)
        }
        SmsAlerts.report("SIM $slot · $result")
    }
}
