package com.example.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "SmartLearnTts"

class SmartLearnTtsManager(context: Context) {
    private var tts: TextToSpeech? = null
    private var isInitialized = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _activeSpeakId = MutableStateFlow<String?>(null)
    val activeSpeakId: StateFlow<String?> = _activeSpeakId.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        _activeSpeakId.value = null
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        _activeSpeakId.value = null
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                        _activeSpeakId.value = null
                    }
                })
            } else {
                Log.w(TAG, "TextToSpeech initialization failed with status=$status")
                _statusMessage.value = "Text-to-Speech engine unavailable on this device."
            }
        }
    }

    fun speakOrStop(itemId: String, rawText: String) {
        val engine = tts ?: return
        if (!isInitialized) {
            _statusMessage.value = "Voice engine is warming up. Please try again."
            return
        }

        if (_activeSpeakId.value == itemId && _isSpeaking.value) {
            stop()
            return
        }

        val cleanedText = sanitizeForSpeech(rawText)
        if (cleanedText.isBlank()) return

        val hasTamil = cleanedText.any { ch -> ch in '\u0B80'..'\u0BFF' }
        val targetLocale = if (hasTamil) Locale("ta", "IN") else Locale.US
        val langResult = engine.setLanguage(targetLocale)
        if (hasTamil && (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED)) {
            engine.setLanguage(Locale("en", "IN"))
            _statusMessage.value = "Tamil TTS voice pack not installed on emulator; using English voice."
        } else {
            _statusMessage.value = null
        }

        _activeSpeakId.value = itemId
        _isSpeaking.value = true
        val utteranceId = UUID.randomUUID().toString()
        engine.speak(cleanedText.take(3800), TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        tts?.stop()
        _isSpeaking.value = false
        _activeSpeakId.value = null
    }

    fun clearStatus() {
        _statusMessage.value = null
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
        _isSpeaking.value = false
        _activeSpeakId.value = null
    }

    private fun sanitizeForSpeech(text: String): String {
        return text
            .replace(Regex("[*#`~_>|]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
