// Календарь вслух (c) Павел Пилецкий
package ru.piletsky.calendarvoice

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import java.util.Calendar
import java.util.Locale

class CalendarListener : NotificationListenerService(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val pending = mutableListOf<String>()
    private val spoken = LinkedHashMap<String, String>() // key уведомления -> озвученный текст

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        tts?.language = Locale("ru", "RU")
        ttsReady = true
        pending.forEach { speak(it) }
        pending.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (!isCalendar(sbn)) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return // сводка «3 напоминания»
        if (!Prefs.enabled(this)) return

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        val phrase = listOf(title, text).filter { it.isNotEmpty() }.joinToString(". ")
        if (phrase.isEmpty()) return

        // Повтор того же уведомления с тем же текстом — не озвучиваем
        if (spoken[sbn.key] == phrase) return
        spoken[sbn.key] = phrase
        if (spoken.size > 100) spoken.remove(spoken.keys.first())

        if (isSilenced()) return
        val full = "Календарь. $phrase"
        if (ttsReady) speak(full) else pending.add(full)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        spoken.remove(sbn.key)
    }

    private fun isCalendar(sbn: StatusBarNotification): Boolean =
        sbn.packageName in CALENDAR_PACKAGES

    /** Молчим: беззвучный / вибро / «Не беспокоить» / тихие часы */
    private fun isSilenced(): Boolean {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return true
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return true
        return Prefs.inQuietHours(this, Calendar.getInstance())
    }

    private fun speak(s: String) {
        tts?.speak(s, TextToSpeech.QUEUE_ADD, null, s.hashCode().toString())
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    companion object {
        val CALENDAR_PACKAGES = setOf(
            "com.google.android.calendar",   // Google Календарь
            "com.samsung.android.calendar",  // Samsung Календарь
        )
    }
}
