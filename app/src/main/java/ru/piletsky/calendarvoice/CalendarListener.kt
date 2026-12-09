// Календарь с голосом (c) Павел Пилецкий
package ru.piletsky.calendarvoice

import android.app.Notification
import android.app.NotificationManager
import android.media.AudioManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Calendar

class CalendarListener : NotificationListenerService() {

    private lateinit var speaker: Speaker
    private val spoken = LinkedHashMap<String, String>() // key уведомления -> озвученный текст

    override fun onCreate() {
        super.onCreate()
        speaker = Speaker(this)
    }

    override fun onListenerConnected() = StatusNotif.update(this)
    override fun onListenerDisconnected() = StatusNotif.cancel(this)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in CALENDAR_PACKAGES) return
        val n = sbn.notification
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
        speaker.say("Календарь. $phrase")
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        spoken.remove(sbn.key)
    }

    /** Молчим: беззвучный / вибро / «Не беспокоить» / тихие часы */
    private fun isSilenced(): Boolean {
        val am = getSystemService(AudioManager::class.java)
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return true
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return true
        return Prefs.inQuietHours(this, Calendar.getInstance())
    }

    override fun onDestroy() {
        speaker.release()
        StatusNotif.cancel(this)
        super.onDestroy()
    }

    companion object {
        val CALENDAR_PACKAGES = setOf(
            "com.google.android.calendar",   // Google Календарь
            "com.samsung.android.calendar",  // Samsung Календарь
        )
    }
}
