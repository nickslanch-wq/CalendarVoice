// Не забыть (c) Ник Сланченко · slanchenko.art
package ru.piletsky.calendarvoice

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Технический журнал работы — чтобы понять, почему приложение промолчало.
 * Хранится только на телефоне (files/journal.log). Тексты уведомлений НЕ пишутся —
 * только приложение, событие и причина.
 */
object Journal {
    private const val MAX = 1500
    private const val KEEP = 1000
    private val fmt = SimpleDateFormat("dd.MM HH:mm:ss", Locale("ru"))

    private fun file(c: Context) = File(c.applicationContext.filesDir, "journal.log")

    @Synchronized
    fun log(c: Context, msg: String) {
        try {
            val f = file(c)
            f.appendText("${fmt.format(Date())}  $msg\n")
            if (f.length() > 150_000) {
                val lines = f.readLines()
                if (lines.size > MAX) f.writeText(lines.takeLast(KEEP).joinToString("\n", postfix = "\n"))
            }
        } catch (_: Exception) { }
    }

    /** Последние строки, новые сверху */
    @Synchronized
    fun read(c: Context, n: Int = 400): List<String> =
        try { file(c).takeIf { it.exists() }?.readLines()?.takeLast(n)?.reversed() ?: emptyList() }
        catch (_: Exception) { emptyList() }

    @Synchronized
    fun clear(c: Context) { file(c).delete() }
}
