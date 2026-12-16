package com.mmeng.slangdictionary.data.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local on-device storage for the user's optional Gemini API key and preferred model.
 * Never hardcoded or synced to source control.
 */
interface GeminiSettingsStore {
    val apiKey: StateFlow<String>
    val modelId: StateFlow<String>

    fun setApiKey(rawKey: String)
    fun clearApiKey()
    fun setModelId(newModelId: String)
}

/** SharedPreferences-backed store for on-device persistence. */
class SharedPrefsGeminiSettingsStore(context: Context) : GeminiSettingsStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _apiKey = MutableStateFlow(sanitizeKey(prefs.getString(KEY_API_KEY, null).orEmpty()))
    override val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _modelId = MutableStateFlow(
        GeminiModel.fromId(prefs.getString(KEY_MODEL_ID, null)).id
    )
    override val modelId: StateFlow<String> = _modelId.asStateFlow()

    override fun setApiKey(rawKey: String) {
        val cleaned = sanitizeKey(rawKey)
        _apiKey.value = cleaned
        if (cleaned.isEmpty()) {
            prefs.edit().remove(KEY_API_KEY).apply()
        } else {
            prefs.edit().putString(KEY_API_KEY, cleaned).apply()
        }
    }

    override fun clearApiKey() {
        _apiKey.value = ""
        prefs.edit().remove(KEY_API_KEY).apply()
    }

    override fun setModelId(newModelId: String) {
        val resolved = GeminiModel.fromId(newModelId).id
        _modelId.value = resolved
        prefs.edit().putString(KEY_MODEL_ID, resolved).apply()
    }

    companion object {
        private const val PREFS_NAME = "gemini_ai_settings"
        private const val KEY_API_KEY = "user_api_key"
        private const val KEY_MODEL_ID = "selected_model_id"

        fun sanitizeKey(raw: String): String = raw.trim().replace("\r", "").replace("\n", "")

        /** Returns a masked display string so the full API key is not exposed casually in UI. */
        fun maskKey(raw: String): String {
            val cleaned = sanitizeKey(raw)
            if (cleaned.isEmpty()) return ""
            if (cleaned.length <= 8) return "••••" + cleaned.takeLast(2)
            return "${cleaned.take(4)}••••••${cleaned.takeLast(4)}"
        }

        /** Basic client-side validation before saving a user-supplied key. */
        fun validateKeyFormat(raw: String): String? {
            val cleaned = sanitizeKey(raw)
            if (cleaned.isEmpty()) return "Enter an API key from Google AI Studio."
            if (cleaned.any { it.isWhitespace() }) return "API keys cannot contain spaces."
            if (cleaned.length < 16) return "That key looks too short to be a valid Gemini API key."
            return null
        }
    }
}
