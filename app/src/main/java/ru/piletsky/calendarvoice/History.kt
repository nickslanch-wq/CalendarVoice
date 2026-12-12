// Не забыть (c) Ник Сланченко · slanchenko.art
package ru.piletsky.calendarvoice

import android.os.Handler
import android.os.Looper

/**
 * Последние уведомления — только в памяти телефона, на диск не пишутся
 * и пропадают при перезапуске. Можно очистить вручную.
 */
object History {
    data class Item(
        val time: Long,
        val pkg: String,
        val label: String,
        val channel: String,
        val title: String,
        val text: String,
        val spoken: Boolean,
        val status: String,
    )

    private const val MAX = 100
    private val items = ArrayDeque<Item>()
    private val main = Handler(Looper.getMainLooper())

    /** Подписка экрана «История» на обновления */
    var onChange: (() -> Unit)? = null

    @Synchronized fun add(i: Item) {
        items.addFirst(i)
        while (items.size > MAX) items.removeLast()
        main.post { onChange?.invoke() }
    }

    @Synchronized fun all(): List<Item> = items.toList()

    @Synchronized fun clear() { items.clear(); main.post { onChange?.invoke() } }
}
