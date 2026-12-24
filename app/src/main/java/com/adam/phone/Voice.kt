package com.adam.phone

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

// نطق اسم المتصل (أو الرقم لو غير محفوظ) عند المكالمة الواردة والصادرة
object Voice {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: Triple<String, Boolean, Locale>? = null

    fun say(c: Context, text: String, ringing: Boolean) {
        val app = c.applicationContext
        if (text.isBlank() || !app.prefs.getBoolean("speak", true)) return
        if (app.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val arabic = text.any { it in '\u0600'..'\u06FF' }
        val lang = when {
            arabic -> Locale("ar")
            text.all { it.isDigit() || it == ' ' || it == '+' } -> app.localized().resources.configuration.locales[0]
            else -> Locale.ENGLISH
        }
        pending = Triple(text, ringing, lang)
        if (tts == null) {
            tts = TextToSpeech(app) { status ->
                ready = status == TextToSpeech.SUCCESS
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) { Ringer.duck(true) }
                    override fun onDone(id: String?) { Ringer.duck(false) }
                    @Deprecated("deprecated in API") override fun onError(id: String?) { Ringer.duck(false) }
                })
                flush()
            }
        } else flush()
    }

    private fun flush() {
        val e = tts ?: return
        val (text, ringing, lang) = pending ?: return
        if (!ready) return
        pending = null
        try {
            if (e.setLanguage(lang) < TextToSpeech.LANG_AVAILABLE) e.setLanguage(Locale.getDefault())
            e.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(if (ringing) AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            e.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "name")
        } catch (x: Exception) { Ringer.duck(false) }
    }

    fun stop() {
        pending = null
        try { tts?.stop() } catch (e: Exception) {}
        Ringer.duck(false)
    }

    // الاسم المنطوق: اسم جهة الاتصال، وإلا الرقم رقمًا رقمًا، وإلا "رقم خاص"
    fun title(c: Context, number: String): String {
        val name = c.person(number).first
        if (name != null) return name
        val d = number.filter { it.isDigit() }
        return if (d.isEmpty()) c.localized().t("رقم خاص", "Private number") else d.toCharArray().joinToString(" ")
    }
}
