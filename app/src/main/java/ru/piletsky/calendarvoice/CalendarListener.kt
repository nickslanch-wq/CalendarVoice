// Не забыть (c) Ник Сланченко · slanchenko.art
package ru.piletsky.calendarvoice

import android.app.Notification
import android.app.NotificationManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Calendar

/**
 * Поток: уведомление → общий переключатель → источник → фильтры и дубли →
 * тихие часы и режим звука → фраза → очередь TTS.
 */
class CalendarListener : NotificationListenerService() {

    private lateinit var speaker: Speaker
    private val main = Handler(Looper.getMainLooper())
    private val spoken = LinkedHashMap<String, String>()     // key -> что уже озвучено
    private val repeats = HashMap<String, Runnable>()         // key -> запланированный повтор

    override fun onCreate() {
        super.onCreate()
        speaker = Speaker(this)
    }

    override fun onListenerConnected() { connected = true; Journal.log(this, "Служба подключена"); StatusNotif.update(this) }
    override fun onListenerDisconnected() {
        connected = false
        Journal.log(this, "Служба отключена системой — прошу переподключить")
        StatusNotif.cancel(this)
        // система отвязала службу — просим подключить заново
        try { requestRebind(ComponentName(this, CalendarListener::class.java)) } catch (_: Exception) {}
    }

    companion object {
        @Volatile var connected = false
        private val CODE_WORD = Regex("код|code|парол|подтвержд|verification", RegexOption.IGNORE_CASE)
        private val CODE_DIGITS = Regex("\\b\\d{4,8}\\b")

        /** Принудительно переподключить службу: выкл/вкл компонент + requestRebind. */
        fun rebind(ctx: Context) {
            val cn = ComponentName(ctx, CalendarListener::class.java)
            val pm = ctx.packageManager
            try {
                Journal.log(ctx, "Перезапуск службы")
            pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
                requestRebind(cn)
            } catch (_: Exception) {}
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return // сводка «3 сообщения»

        val cat = Sources.catOf(this, pkg)
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        if (ongoing && cat?.id != "taxi") return // музыка, загрузки и т.п. — молчим; такси — говорим

        val (title, body) = extract(n.extras)
        if (title.isEmpty() && body.isEmpty()) return

        // Дубли: то же уведомление с тем же текстом не повторяем.
        // У такси статус обновляется постоянно — реагируем только на смену заголовка.
        val sig = if (ongoing) title else "$title|$body"
        if (spoken[sbn.key] == sig) return
        spoken[sbn.key] = sig
        if (spoken.size > 200) spoken.remove(spoken.keys.first())

        val channel = n.channelId ?: ""
        val label = cat?.title ?: Sources.label(this, pkg) ?: "Уведомление"
        val reason = when {
            !Prefs.enabled(this) -> "озвучка выключена"
            !Sources.isEnabled(this, pkg) -> "источник выключен"
            Prefs.isMuted(this, pkg, channel, title) -> "скрыто фильтром"
            else -> silenceReason()
        }
        History.add(History.Item(System.currentTimeMillis(), pkg, label, channel, title, body,
            reason == null, reason ?: "озвучено"))
        Journal.log(this, "$label: ${reason ?: "озвучиваю"}")
        if (reason != null) return

        val phrase = Prefs.withName(this, buildPhrase(label, cat?.id, title, body))
        speaker.say(phrase)

        if (cat?.id == "calendar") scheduleRepeat(sbn.key, phrase, 1)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        spoken.remove(sbn.key)
        repeats.remove(sbn.key)?.let { main.removeCallbacks(it) } // смахнул — значит, подтвердил
    }

    /** Заголовок и текст; для мессенджеров — последнее сообщение и отправитель */
    private fun extract(ex: Bundle): Pair<String, String> {
        var title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        var body = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()

        @Suppress("DEPRECATION")
        val msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        val last = msgs?.lastOrNull() as? Bundle
        if (last != null) {
            last.getCharSequence("text")?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { body = it }
            @Suppress("DEPRECATION")
            val person = last.getParcelable<android.app.Person>("sender_person")?.name
            val sender = (person ?: last.getCharSequence("sender"))?.toString()?.trim()
            val chat = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()
            if (!sender.isNullOrEmpty()) title = if (!chat.isNullOrEmpty() && chat != sender) "$sender в чате $chat" else sender
        }
        return title to body
    }

    private fun buildPhrase(label: String, catId: String?, title: String, body0: String): String {
        var body = body0
        if (Prefs.hideCodes(this) && CODE_WORD.containsMatchIn("$title $body") && CODE_DIGITS.containsMatchIn(body)) {
            body = "пришёл код подтверждения, цифры не зачитываю"
        } else if (!Prefs.readText(this) && catId != "calendar") {
            body = ""
        }
        if (body.length > 300) body = body.take(300).substringBeforeLast(' ') + "…"
        val parts = mutableListOf(label)
        if (title.isNotEmpty() && !title.equals(label, true)) parts += title
        if (body.isNotEmpty()) parts += body
        return parts.joinToString(". ")
    }

    /** Повтор напоминаний календаря, пока уведомление не смахнут (максимум 3 раза) */
    private fun scheduleRepeat(key: String, phrase: String, n: Int) {
        val min = Prefs.repeatMin(this)
        if (min <= 0 || n > 3 || !Pro.active(this)) return
        val r = Runnable {
            repeats.remove(key)
            if (Prefs.enabled(this) && silenceReason() == null) speaker.say("Повторяю. $phrase")
            scheduleRepeat(key, phrase, n + 1)
        }
        repeats[key] = r
        main.postDelayed(r, min * 60_000L)
    }

    /** Почему молчим (беззвучный / вибро / «Не беспокоить» / тихие часы) или null */
    private fun silenceReason(): String? {
        val am = getSystemService(AudioManager::class.java)
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return "беззвучный режим"
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return "«Не беспокоить»"
        if (Prefs.paused(this)) return "пауза"
        if (Prefs.inQuietHours(this, Calendar.getInstance())) return "тихие часы"
        return null
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        speaker.release()
        StatusNotif.cancel(this)
        connected = false
        Journal.log(this, "Служба остановлена (onDestroy)")
        super.onDestroy()
    }

}
