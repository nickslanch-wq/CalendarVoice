// Озвучь (c) Ник Сланченко · slanchenko.art
package ru.piletsky.calendarvoice

import android.content.Context
import java.util.Calendar

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun enabled(c: Context) = p(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("enabled", v).apply()

    // --- Пауза (поспать днём): до какого времени молчим. Long.MAX_VALUE — пока не выключат ---
    fun pauseUntil(c: Context) = p(c).getLong("pause_until", 0L)
    fun setPauseUntil(c: Context, t: Long) = p(c).edit().putLong("pause_until", t).apply()
    fun paused(c: Context) = System.currentTimeMillis() < pauseUntil(c)
    fun pauseText(c: Context): String {
        val t = pauseUntil(c)
        return if (t == Long.MAX_VALUE) "пока не выключите"
        else "до " + java.text.SimpleDateFormat("HH:mm", java.util.Locale("ru")).format(java.util.Date(t))
    }

    // --- Источники ---
    fun allApps(c: Context) = p(c).getBoolean("all_apps", false)
    fun setAllApps(c: Context, v: Boolean) = p(c).edit().putBoolean("all_apps", v).apply()
    fun cats(c: Context): Set<String> = p(c).getStringSet("cats", setOf("calendar"))!!.toSet()
    fun setCat(c: Context, id: String, on: Boolean) =
        p(c).edit().putStringSet("cats", cats(c).let { if (on) it + id else it - id }).apply()
    fun custom(c: Context): Set<String> = p(c).getStringSet("custom", emptySet())!!.toSet()
    fun setCustom(c: Context, v: Set<String>) = p(c).edit().putStringSet("custom", v).apply()

    // --- Фильтры (точечное отключение) ---
    // Запись: вид \u001F пакет \u001F значение \u001F описание для экрана
    // вид: ch — тип уведомлений (канал), ti — заголовок, ap — приложение целиком
    private const val SEP = "\u001F"
    data class Mute(val kind: String, val pkg: String, val value: String, val desc: String) {
        fun raw() = listOf(kind, pkg, value, desc).joinToString(SEP)
    }
    fun mutes(c: Context): List<Mute> = p(c).getStringSet("mutes", emptySet())!!
        .mapNotNull { r -> r.split(SEP).takeIf { it.size == 4 }?.let { Mute(it[0], it[1], it[2], it[3]) } }
        .sortedBy { it.desc.lowercase() }
    fun addMute(c: Context, m: Mute) =
        p(c).edit().putStringSet("mutes", p(c).getStringSet("mutes", emptySet())!! + m.raw()).apply()
    fun removeMute(c: Context, m: Mute) =
        p(c).edit().putStringSet("mutes", p(c).getStringSet("mutes", emptySet())!! - m.raw()).apply()
    fun isMuted(c: Context, pkg: String, channel: String, title: String): Boolean = mutes(c).any {
        it.pkg == pkg && when (it.kind) {
            "ap" -> true
            "ch" -> it.value == channel
            "ti" -> it.value.equals(title, ignoreCase = true)
            else -> false
        }
    }

    // --- PRO ---
    fun proCode(c: Context): String? = p(c).getString("pro_code", null)
    fun setProCode(c: Context, v: String?) = p(c).edit().putString("pro_code", v).apply()

    fun orders(c: Context) = p(c).getString("pro_orders", "")!!.split(',').filter { it.isNotEmpty() }
    fun setOrders(c: Context, v: List<String>) = p(c).edit().putString("pro_orders", v.joinToString(",")).apply()
    fun orderKey(c: Context): String = p(c).getString("pro_order_key", null) ?: ByteArray(16)
        .also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        .also { p(c).edit().putString("pro_order_key", it).apply() }

    // --- Обращение и содержание ---
    fun name(c: Context) = p(c).getString("name", "")!!.trim()
    fun setName(c: Context, v: String) = p(c).edit().putString("name", v).apply()
    fun hideCodes(c: Context) = p(c).getBoolean("hide_codes", true)
    fun setHideCodes(c: Context, v: Boolean) = p(c).edit().putBoolean("hide_codes", v).apply()
    fun readText(c: Context) = p(c).getBoolean("read_text", true)
    fun setReadText(c: Context, v: Boolean) = p(c).edit().putBoolean("read_text", v).apply()

    /** Повтор напоминаний календаря, минут; 0 — выключено */
    fun repeatMin(c: Context) = p(c).getInt("repeat_min", 0)
    fun setRepeatMin(c: Context, v: Int) = p(c).edit().putInt("repeat_min", v).apply()

    /** Добавить обращение в начало фразы */
    fun withName(c: Context, phrase: String) =
        name(c).let { if (it.isEmpty() || !Pro.active(c)) phrase else "$it, $phrase" }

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
