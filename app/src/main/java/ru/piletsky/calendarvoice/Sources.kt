// Календарь с голосом (c) Павел Пилецкий
package ru.piletsky.calendarvoice

import android.content.Context
import android.content.Intent
import android.provider.Telephony

/** Источники уведомлений: готовые группы + любые приложения */
object Sources {
    data class Cat(val id: String, val title: String, val pkgs: List<String>)

    val CATS = listOf(
        Cat("calendar", "Календарь", listOf(
            "com.google.android.calendar", "com.samsung.android.calendar",
            "com.android.calendar", "com.xiaomi.calendar")),
        Cat("telegram", "Telegram", listOf(
            "org.telegram.messenger", "org.telegram.messenger.web",
            "org.thunderdog.challegram", "org.telegram.plus")),
        Cat("max", "MAX", listOf("ru.oneme.app")),
        Cat("whatsapp", "WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b")),
        Cat("sms", "СМС", listOf(
            "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.android.mms", "com.android.messaging")),
        Cat("banks", "Банки", listOf(
            "ru.sberbankmobile", "com.idamob.tinkoff.android", "ru.vtb24.mobilebanking.android",
            "ru.alfabank.mobile.android", "ru.raiffeisennews", "ru.gazprombank.android.mobilebank.app",
            "ru.psbank.mobile", "ru.sovcombank.app", "ru.mtsbank.mobile", "ru.pochtabank.android",
            "ru.rshb.dbo", "com.openbank", "ru.ozon.fintech.finance")),
        Cat("taxi", "Такси", listOf(
            "ru.yandex.taxi", "com.taxsee.taxsee", "com.ubercab", "ru.citymobil.app")),
        Cat("mail", "Почта", listOf(
            "com.google.android.gm", "ru.mail.mailapp", "ru.yandex.mail",
            "com.samsung.android.email.provider", "com.microsoft.office.outlook")),
    )

    fun cat(id: String) = CATS.first { it.id == id }

    fun catOf(c: Context, pkg: String): Cat? =
        CATS.firstOrNull { pkg in it.pkgs }
            ?: if (pkg == defaultSms(c)) cat("sms") else null

    private fun defaultSms(c: Context) = try { Telephony.Sms.getDefaultSmsPackage(c) } catch (e: Exception) { null }

    fun isEnabled(c: Context, pkg: String): Boolean {
        if (pkg == c.packageName) return false
        if (Prefs.allApps(c)) return true
        if (pkg in Prefs.custom(c)) return true
        return catOf(c, pkg)?.id in Prefs.cats(c)
    }

    fun label(c: Context, pkg: String): String? = try {
        val pm = c.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { null }

    /** Какие приложения группы реально стоят на телефоне */
    fun installed(c: Context, cat: Cat): List<String> {
        val pk = if (cat.id == "sms") (cat.pkgs + listOfNotNull(defaultSms(c))).distinct() else cat.pkgs
        return pk.mapNotNull { label(c, it) }.distinct()
    }

    /** Все приложения с иконкой на рабочем столе: пакет -> название */
    fun launchable(c: Context): List<Pair<String, String>> {
        val pm = c.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != c.packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }

    /** Короткое описание активных источников для главной и статуса */
    fun summary(c: Context): Pair<Int, String> {
        if (Prefs.allApps(c)) return -1 to "Все приложения"
        val names = CATS.filter { it.id in Prefs.cats(c) }.map { it.title } +
            Prefs.custom(c).mapNotNull { label(c, it) }
        return names.size to names.joinToString(", ")
    }
}
