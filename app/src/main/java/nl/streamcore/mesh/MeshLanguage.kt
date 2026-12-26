package nl.streamcore.mesh

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The language chosen in StreamCore or in this app; without a choice the language of the device. */
internal object MeshLanguage {
    const val EXTRA = "nl.streamcore.extra.APP_LANGUAGE"
    /** StreamCore is setting up everything in one go. */
    const val ONBOARDING = "nl.streamcore.extra.ONBOARDING"
    val codes = setOf("nl", "en")
    private var chosen by mutableStateOf<String?>(null)
    val nl get() = (chosen ?: java.util.Locale.getDefault().language) == "nl"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("mesh_language", Context.MODE_PRIVATE)
    fun attach(context: Context) { chosen = prefs(context).getString("code", null)?.takeIf { it in codes } }
    fun choose(context: Context, code: String?) {
        if (code !in codes) return
        prefs(context).edit().putString("code", code).apply(); chosen = code
    }
}
/** Dutch and English next to each other, for screens that are not handed a [MeshCopy]. */
internal fun mt(n: String, e: String) = if (MeshLanguage.nl) n else e
