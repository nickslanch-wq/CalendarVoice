// Не забыть (c) Ник Сланченко · slanchenko.art
package ru.piletsky.calendarvoice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/** Пауза «поспать днём»: молчим заданное время, потом сами включаемся. */
object Pause {
    const val ACTION = "ru.piletsky.calendarvoice.PAUSE"
    const val EXTRA_MIN = "min"           // 0 — снять паузу, -1 — до ручного выключения
    private val main = Handler(Looper.getMainLooper())
    private val end = Runnable { }        // маркер для removeCallbacks

    fun set(c: Context, minutes: Int) {
        val ctx = c.applicationContext
        val until = when {
            minutes == 0 -> 0L
            minutes < 0 -> Long.MAX_VALUE
            else -> System.currentTimeMillis() + minutes * 60_000L
        }
        Prefs.setPauseUntil(ctx, until)
        Journal.log(ctx, if (until == 0L) "Пауза снята" else "Пауза ${Prefs.pauseText(ctx)}")
        StatusNotif.update(ctx)
        main.removeCallbacksAndMessages(null)
        if (minutes > 0) main.postDelayed({
            Journal.log(ctx, "Пауза закончилась — снова слушаю")
            StatusNotif.update(ctx)
        }, minutes * 60_000L + 1000)
    }
}

/** Кнопки «Пауза 1 ч» / «Продолжить» в постоянном уведомлении */
class PauseReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Pause.ACTION) Pause.set(c, i.getIntExtra(Pause.EXTRA_MIN, 0))
    }
}
