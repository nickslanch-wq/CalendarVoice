// Не забыть (c) Ник Сланченко · slanchenko.art
package ru.piletsky.calendarvoice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** Постоянное уведомление «приложение работает» */
object StatusNotif {
    private const val CH = "status"
    private const val ID = 1

    fun update(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "Статус работы", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
        val paused = Prefs.paused(c)
        val text = if (!Prefs.enabled(c)) "Озвучка выключена" else if (paused) "Пауза ${Prefs.pauseText(c)}, потом включусь сама" else buildString {
            val (n, list) = Sources.summary(c)
            append(if (n == 0) "Источники не выбраны" else "Слушаю: $list")
            append(" · ").append(Prefs.outputName(Prefs.output(c)))
            if (Prefs.quietOn(c)) append(" · тихо ${Prefs.fmt(Prefs.quietFrom(c))}–${Prefs.fmt(Prefs.quietTo(c))}")
        }
        val pi = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(when { !Prefs.enabled(c) -> "Озвучка выключена"; paused -> "Сплю 😴"; else -> "Я на связи" })
            .setContentText(text)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(pi)
            .apply {
                if (Prefs.enabled(c)) {
                    val min = if (paused) 0 else 60
                    val bi = PendingIntent.getBroadcast(c, 1,
                        Intent(c, PauseReceiver::class.java).setAction(Pause.ACTION).putExtra(Pause.EXTRA_MIN, min),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    addAction(Notification.Action.Builder(null, if (paused) "Продолжить" else "Пауза 1 ч", bi).build())
                }
            }
            .build()
        try { nm.notify(ID, n) } catch (_: SecurityException) { }
    }

    fun cancel(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(ID)
}
