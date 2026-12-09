// Календарь вслух (c) Павел Пилецкий
package ru.piletsky.calendarvoice

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var status: TextView
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        status = TextView(this).apply { textSize = 18f }
        root.addView(status)

        root.addView(button("Дать доступ к уведомлениям") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })

        root.addView(Switch(this).apply {
            text = "Озвучивать календарь"
            isChecked = Prefs.enabled(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Prefs.setEnabled(this@MainActivity, v) }
        })

        root.addView(Switch(this).apply {
            text = "Тихие часы"
            isChecked = Prefs.quietOn(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Prefs.setQuietOn(this@MainActivity, v) }
        })

        val fromBtn = Button(this)
        val toBtn = Button(this)
        fun refreshTimes() {
            fromBtn.text = "Тихо с ${Prefs.fmt(Prefs.quietFrom(this))}"
            toBtn.text = "Тихо до ${Prefs.fmt(Prefs.quietTo(this))}"
        }
        fromBtn.setOnClickListener {
            pickTime(Prefs.quietFrom(this)) { Prefs.setQuietFrom(this, it); refreshTimes() }
        }
        toBtn.setOnClickListener {
            pickTime(Prefs.quietTo(this)) { Prefs.setQuietTo(this, it); refreshTimes() }
        }
        refreshTimes()
        root.addView(fromBtn)
        root.addView(toBtn)

        root.addView(button("Проверить голос") {
            tts?.speak("Календарь. Планёрка. С десяти до половины одиннадцатого.",
                TextToSpeech.QUEUE_FLUSH, null, "test")
        })

        root.addView(button("Не усыплять приложение (батарея)") {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })

        root.addView(TextView(this).apply {
            setPadding(0, pad, 0, 0)
            text = "Молчит на беззвучном, вибро, в «Не беспокоить» и в тихие часы.\n" +
                "Озвучивает Google Календарь и Samsung Календарь.\n\n(c) Павел Пилецкий"
        })

        setContentView(ScrollView(this).apply { addView(root) })
        tts = TextToSpeech(this) { if (it == TextToSpeech.SUCCESS) tts?.language = Locale("ru", "RU") }
    }

    override fun onResume() {
        super.onResume()
        val granted = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
        status.text = if (granted) "✅ Доступ к уведомлениям есть" else "⚠️ Нет доступа к уведомлениям"
    }

    private fun button(t: String, onClick: () -> Unit) =
        Button(this).apply { text = t; setOnClickListener { onClick() } }

    private fun pickTime(cur: Int, done: (Int) -> Unit) =
        TimePickerDialog(this, { _, h, m -> done(h * 60 + m) }, cur / 60, cur % 60, true).show()

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
