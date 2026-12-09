// Календарь вслух (c) Павел Пилецкий
package ru.piletsky.calendarvoice

import android.content.Context
import java.util.Calendar

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun enabled(c: Context) = p(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("enabled", v).apply()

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
