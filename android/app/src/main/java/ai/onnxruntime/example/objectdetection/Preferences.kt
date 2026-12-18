package ai.onnxruntime.example.objectdetection

import android.app.Application
import android.os.*
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal class Preferences(private val app: Application) {
    private val prefs = app.getSharedPreferences("monitor", 0)
    fun read(): Options {
        val stored = prefs.getString("file", null) ?: "yolov8n.onnx"
        val backend = if (!prefs.contains("ecoRate") && stored == "swift.onnx" && prefs.getBoolean("eco", false)) "GPU"
            else prefs.getString("backend", null) ?: "GPU"
        val migrate = !prefs.contains("ui17") && stored in presets && !prefs.getBoolean("eco", false) &&
            !prefs.getBoolean("fishing", false) && backend == "CPU"
        val names = runCatching { JSONObject(prefs.getString("alertNames", "{}") ?: "{}") }.getOrNull()
        return Options(
        hiddenButtons = prefs.getStringSet("hiddenButtons", emptySet()).orEmpty().toSet(),
        gate = prefs.getBoolean("gate", false),
        gateFps = prefs.getInt("gateFps", 2).coerceIn(1, 2),
        changePercent = prefs.getInt("changePercent", 20).coerceIn(1, 100),
        frontMask = prefs.getLong("frontMask", 0L).takeUnless { it == -1L } ?: 0L,
        rearMask = prefs.getLong("rearMask", 0L).takeUnless { it == -1L } ?: 0L,
        sleep = prefs.getBoolean("sleep", false),
        ecoRate = prefs.getInt("ecoRate", 10),
        scene = prefs.getString("scene", null).orEmpty(),
        alertNames = names?.keys()?.asSequence()?.associateWith { names.optString(it) }.orEmpty(),
        sms = prefs.getBoolean("sms", false),
        simId = prefs.getInt("simId", -1),
        recipient = prefs.getString("recipient", null).orEmpty(),
        file = if (migrate) "yolov8n.onnx" else stored,
        threshold = prefs.getInt("threshold", 40),
        front = prefs.getBoolean("front", true),
        fishing = prefs.getBoolean("fishing", false),
        sensitivity = prefs.getInt("sense", 4),
        target = prefs.getString("target", null) ?: "person",
        armed = prefs.getBoolean("armed", false),
        vibrate = prefs.getBoolean("vibrate", true),
        popup = prefs.getBoolean("popup", true),
        remote = prefs.getBoolean("remote", false),
        hook = prefs.getString("hook", null).orEmpty(),
        cooldown = prefs.getInt("cooldown", 30),
        eco = prefs.getBoolean("eco", false),
        background = prefs.getBoolean("background", false),
        minimum = prefs.getInt("minimum", 1).coerceIn(1, 10),
        confirm = prefs.getInt("confirm", 3).coerceIn(1, 10),
        zone = prefs.getInt("zone", 100).coerceIn(30, 100),
        focus = prefs.getBoolean("focus", false),
        backend = if (migrate) "GPU" else backend,
        hd = prefs.getBoolean("hd", true),
        threads = prefs.getInt("threads", 3).coerceIn(1, 8)
        )
    }
    fun save(o: Options) {
        prefs.edit().putInt("ecoRate", o.ecoRate).putBoolean("ui17", true).putString("scene", o.scene)
            .putStringSet("hiddenButtons", o.hiddenButtons)
            .putBoolean("gate", o.gate).putInt("gateFps", o.gateFps).putInt("changePercent", o.changePercent)
            .putLong("frontMask", o.frontMask).putLong("rearMask", o.rearMask).putBoolean("sleep", o.sleep)
            .putString("alertNames", JSONObject(o.alertNames).toString()).putBoolean("sms", o.sms).putInt("simId", o.simId)
            .putString("recipient", o.recipient).putBoolean("eco", o.eco).putBoolean("background", o.background).putString("file", o.file).putInt("threshold", o.threshold)
            .putBoolean("front", o.front).putBoolean("fishing", o.fishing)
            .putInt("sense", o.sensitivity).putString("target", o.target)
            .putBoolean("armed", o.armed).putBoolean("vibrate", o.vibrate)
            .putBoolean("popup", o.popup).putBoolean("remote", o.remote)
            .putString("hook", o.hook).putInt("cooldown", o.cooldown)
            .putInt("minimum", o.minimum).putInt("confirm", o.confirm)
            .putInt("zone", o.zone).putBoolean("focus", o.focus)
            .putString("backend", o.backend).putBoolean("hd", o.hd)
            .putInt("threads", o.threads).apply()
    }

    @Suppress("DEPRECATION")
    fun vibrate() {
        val motor = app.getSystemService(Vibrator::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) motor.vibrate(VibrationEffect.createOneShot(450, VibrationEffect.DEFAULT_AMPLITUDE))
        else motor.vibrate(450)
    }

    fun send(hook: String, text: String): Boolean {
        require(validHook(hook))
        val request = URL(hook).openConnection() as HttpsURLConnection
        try {
            request.instanceFollowRedirects = false
            request.connectTimeout = 5000
            request.readTimeout = 5000
            request.requestMethod = "POST"
            request.doOutput = true
            request.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val body = JSONObject().put("msg_type", "text")
                .put("content", JSONObject().put("text", "ONNX 视觉 · $text"))
            request.outputStream.use { it.write(body.toString().toByteArray()) }
            if (request.responseCode !in 200..299) return false
            val reply = JSONObject(request.inputStream.bufferedReader().use { it.readText() })
            return reply.optInt("code", reply.optInt("StatusCode", -1)) == 0
        } finally { request.disconnect() }
    }
}
