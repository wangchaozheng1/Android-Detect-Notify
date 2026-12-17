package ai.onnxruntime.example.objectdetection

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

class DetectApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Languages.refresh(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Languages.refresh(this)
    }
}

internal object Languages {
    val choices = linkedMapOf("system" to "", "zh" to "简体中文", "en" to "English", "ru" to "Русский")
    @Volatile var resources: android.content.res.Resources? = null
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("interface", Context.MODE_PRIVATE)
    fun selection(c: Context) = prefs(c).getString("language", null)?.takeIf { it in choices } ?: "system"

    fun localize(c: Context): Context {
        val selection = selection(c)
        val code = if (selection == "system") c.resources.configuration.locales[0].language else selection
        val locale = when (code) {
            "zh" -> Locale.SIMPLIFIED_CHINESE
            "ru" -> Locale.forLanguageTag("ru")
            else -> Locale.ENGLISH
        }
        return c.createConfigurationContext(Configuration(c.resources.configuration).apply { setLocale(locale) })
    }

    fun refresh(app: Application) {
        resources = localize(app).resources
        Notices.prepare(app)
        MonitorService.active.value?.let { service ->
            app.getSystemService(NotificationManager::class.java)?.notify(41, Notices.ongoing(service))
        }
    }

    fun choose(app: Application, code: String) {
        require(code in choices)
        prefs(app).edit().putString("language", code).apply()
        refresh(app)
    }
}

// Workers and the foreground service use the same resources without holding an Activity.
internal fun tr(id: Int, vararg args: Any?): String {
    val res = Languages.resources ?: return ""
    return if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
}

internal fun localizedName(id: Int, original: String) = Languages.resources?.getString(id) ?: original

@Composable
internal fun LanguageMenu() {
    val activity = LocalContext.current as? MainActivity ?: return
    var expanded by remember { mutableStateOf(false) }
    val current = Languages.selection(activity)
    fun title(code: String) = Languages.choices.getValue(code).ifEmpty { tr(R.string.system_language) }
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth().tag("language")) {
            Text(tr(R.string.language) + " · " + title(current) + "  ▾")
        }
        DropdownMenu(expanded, { expanded = false }) {
            Languages.choices.keys.forEach { code ->
                DropdownMenuItem(text = { Text(title(code)) }, onClick = {
                    expanded = false
                    if (code != current) {
                        Languages.choose(activity.application, code)
                        activity.recreate()
                    }
                }, modifier = Modifier.widthIn(min = 200.dp).tag("lang_$code"))
            }
        }
    }
}
