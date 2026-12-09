// Календарь с голосом (c) Павел Пилецкий
package ru.piletsky.calendarvoice

import android.content.Context
import java.util.Calendar

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun enabled(c: Context) = p(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("enabled", v).apply()

    const val OUT_AUTO = 0
    const val OUT_SPEAKER = 1
    const val OUT_HEADPHONES = 2
    fun output(c: Context) = p(c).getInt("output", OUT_AUTO)
    fun setOutput(c: Context, v: Int) = p(c).edit().putInt("output", v).apply()
    fun outputName(v: Int) = when (v) {
        OUT_SPEAKER -> "динамик"
        OUT_HEADPHONES -> "только наушники"
        else -> "авто"
    }

    /** true — приглушать видео/музыку, false — ставить на паузу */
    fun duck(c: Context) = p(c).getBoolean("duck", false)
    fun setDuck(c: Context, v: Boolean) = p(c).edit().putBoolean("duck", v).apply()

    /** пакет синтезатора; null — системный по умолчанию */
    fun engine(c: Context): String? = p(c).getString("engine", null)
    fun setEngine(c: Context, v: String?) = p(c).edit().putString("engine", v).remove("voice").apply()

    fun voice(c: Context): String? = p(c).getString("voice", null)
    fun setVoice(c: Context, v: String) = p(c).edit().putString("voice", v).apply()
    fun rate(c: Context) = p(c).getFloat("rate", 1.0f)
    fun setRate(c: Context, v: Float) = p(c).edit().putFloat("rate", v).apply()

    fun quietOn(c: Context) = p(c).getBoolean("quiet_on", true)
    fun setQuietOn(c: Context, v: Boolean) = p(c).edit().putBoolean("quiet_on", v).apply()

    /** минуты от полуночи */
    fun quietFrom(c: Context) = p(c).getInt("quiet_from", 23 * 60)
    fun quietTo(c: Context) = p(c).getInt("quiet_to", 7 * 60)
    fun setQuietFrom(c: Context, m: Int) = p(c).edit().putInt("quiet_from", m).apply()
    fun setQuietTo(c: Context, m: Int) = p(c).edit().putInt("quiet_to", m).apply()

    fun inQuietHours(c: Context, now: Calendar): Boolean {
        if (!quietOn(c)) return false
        val m = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val from = quietFrom(c)
        val to = quietTo(c)
        return if (from <= to) m in from until to else m >= from || m < to // через полночь
    }

    fun fmt(m: Int) = "%02d:%02d".format(m / 60, m % 60)
}
