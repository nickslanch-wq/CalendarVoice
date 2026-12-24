// Озвучь (c) Ник Сланченко · slanchenko.art
package ru.piletsky.calendarvoice

import android.content.Context
import android.util.Base64
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * PRO: 7 дней бесплатно все функции, затем — покупка. Код приходит сам: сервер (папка server)
 * проверяет оплату в Robokassa и возвращает в приложение ссылку ozvuch://pro?code=…
 * Код проверяется подписью прямо на телефоне, без интернета.
 * Формат кода: base64url("NZ1:<номер заказа или email>") . base64url(подпись ECDSA P-256)
 */
object Pro {
    const val PRICE = "299 ₽"
    const val TRIAL_DAYS = 7
    /** Free: календарь + столько источников на выбор */
    const val FREE_EXTRA = 2
    /** Адрес сервера PRO (Yandex Cloud Functions) */
    const val SERVER = "https://functions.yandexcloud.net/d4ed9dud2sntjkr1fv2f"
    const val SUPPORT_EMAIL = "nick.slanch@gmail.com"

    private const val PUB =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAESOGqUmKgfMy9jr7cMSZI5pSR+JLn2mJ+zeRu750tW5Dys++pZQMSUoqzkl6/R/OeZK2nKS+ghu02YFXLmsyUJQ=="

    private const val DAY = 86_400_000L

    private fun installed(c: Context): Long = try {
        c.packageManager.getPackageInfo(c.packageName, 0).firstInstallTime
    } catch (e: Exception) { System.currentTimeMillis() }

    /** Сколько дней пробного периода осталось (0 — закончился) */
    fun trialDaysLeft(c: Context): Int {
        val left = installed(c) + TRIAL_DAYS * DAY - System.currentTimeMillis()
        return if (left <= 0) 0 else ((left + DAY - 1) / DAY).toInt()
    }

    /** Новый заказ: номер и ключ телефона. Без ключа чужой заказ не проверить. */
    fun buyUrl(c: Context): String {
        val inv = (1 + java.security.SecureRandom().nextInt(Int.MAX_VALUE - 1)).toString()
        Prefs.setOrders(c, (listOf(inv) + Prefs.orders(c)).take(5))
        return "$SERVER?a=buy&o=$inv&t=${Prefs.orderKey(c)}"
    }

    /** Проверить последние заказы, если из банка не вернулись в приложение */
    fun checkUrl(c: Context): String? = Prefs.orders(c).takeIf { it.isNotEmpty() }
        ?.let { "$SERVER?a=check&o=${it.joinToString(",")}&t=${Prefs.orderKey(c)}" }

    /** Номер заказа или email владельца, если введён верный код */
    fun owner(c: Context): String? = Prefs.proCode(c)?.let { verify(it) }

    fun licensed(c: Context) = owner(c) != null

    /** Все функции доступны: куплен PRO или идёт пробный период */
    fun active(c: Context) = licensed(c) || trialDaysLeft(c) > 0

    /** Проверить код; вернуть email или null */
    fun verify(code: String): String? = try {
        val parts = code.trim().replace("\\s".toRegex(), "").split('.')
        if (parts.size != 2) null else {
            val flags = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            val payload = Base64.decode(parts[0], flags)
            val sig = Base64.decode(parts[1], flags)
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(PUB, Base64.DEFAULT)))
            val ok = Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(payload); verify(sig) }
            val text = String(payload, Charsets.UTF_8)
            if (ok && text.startsWith("NZ1:")) text.removePrefix("NZ1:") else null
        }
    } catch (e: Exception) { null }
}
