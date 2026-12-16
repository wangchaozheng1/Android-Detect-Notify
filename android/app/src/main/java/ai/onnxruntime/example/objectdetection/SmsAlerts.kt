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
        if (!permitted(c, Manifest.permission.SEND_SMS)) return report("短信未发送 · 需要短信权限")
        val lines = lines(c)
        smsRouteError(o, lines)?.let { return report("短信未发送 · $it") }
        val slot = lines.single { it.id == o.simId }.slot + 1
        try {
            val manager = if (Build.VERSION.SDK_INT >= 31)
                requireNotNull(c.getSystemService(SmsManager::class.java)).createForSubscriptionId(o.simId)
            else SmsManager.getSmsManagerForSubscriptionId(o.simId)
            val intent = Intent(c, SmsResultReceiver::class.java).putExtra("slot", slot)
            val result = PendingIntent.getBroadcast(c, android.os.SystemClock.elapsedRealtime().toInt(), intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
            report("SIM $slot · 正在发送短信")
            manager.sendTextMessage(domesticNumber(o.recipient), null, smsBody(message), result, null)
        } catch (e: Exception) {
            report("SIM $slot · 短信未发送，请检查权限和服务")
        }
    }
}

internal class SmsResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = intent.getIntExtra("slot", 0)
        val result = when (resultCode) {
            Activity.RESULT_OK -> "短信已发出"
            SmsManager.RESULT_ERROR_NO_SERVICE -> "短信发送失败 · 无服务"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "短信发送失败 · 蜂窝网络已关闭"
            else -> "短信发送失败 · 错误码 $resultCode"
        }
        SmsAlerts.report("SIM $slot · $result")
    }
}
