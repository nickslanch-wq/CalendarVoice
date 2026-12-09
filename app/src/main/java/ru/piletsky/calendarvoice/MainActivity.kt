// Календарь с голосом (c) Павел Пилецкий
package ru.piletsky.calendarvoice

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.Voice
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var speaker: Speaker
    private lateinit var voiceBtn: Button
    private lateinit var engineBtn: Button
    private val pad by lazy { (16 * resources.displayMetrics.density).toInt() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        // --- Статус и доступ ---
        status = TextView(this).apply { textSize = 18f }
        root.addView(status)
        root.addView(button("Дать доступ к уведомлениям") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(Switch(this).apply {
            text = "Озвучивать календарь"
            isChecked = Prefs.enabled(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Prefs.setEnabled(this@MainActivity, v); changed() }
        })

        // --- Голос ---
        root.addView(header("Голос"))
        engineBtn = button("Синтезатор") { pickEngine() }
        root.addView(engineBtn)
        voiceBtn = button("Выбрать голос") { pickVoice() }
        root.addView(voiceBtn)
        val rateLabel = TextView(this)
        fun showRate() { rateLabel.text = "Скорость речи: ×%.1f".format(Prefs.rate(this)) }
        showRate()
        root.addView(rateLabel)
        root.addView(SeekBar(this).apply {
            max = 15 // 0.5 … 2.0
            progress = ((Prefs.rate(this@MainActivity) - 0.5f) * 10).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                    Prefs.setRate(this@MainActivity, 0.5f + p / 10f); showRate()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) { test() }
            })
        })
        root.addView(button("Проверить голос") { test() })
        root.addView(button("Скачать ещё голоса") {
            try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        })

        // --- Куда выводить звук ---
        root.addView(header("Куда говорить"))
        root.addView(radios(
            listOf(
                Prefs.OUT_AUTO to "Авто — куда идёт звук телефона",
                Prefs.OUT_SPEAKER to "Всегда в динамик (даже с наушниками)",
                Prefs.OUT_HEADPHONES to "Только в наушники (без них — молчать)"
            ),
            Prefs.output(this)
        ) { Prefs.setOutput(this, it); changed() })

        // --- Если играет видео/музыка ---
        root.addView(header("Если смотрю кино или слушаю музыку"))
        root.addView(radios(
            listOf(0 to "Поставить на паузу, сказать, продолжить", 1 to "Приглушить и сказать поверх"),
            if (Prefs.duck(this)) 1 else 0
        ) { Prefs.setDuck(this, it == 1) })

        // --- Тихие часы ---
        root.addView(header("Тихие часы"))
        root.addView(Switch(this).apply {
            text = "Не говорить в тихие часы"
            isChecked = Prefs.quietOn(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Prefs.setQuietOn(this@MainActivity, v); changed() }
        })
        val fromBtn = Button(this)
        val toBtn = Button(this)
        fun refreshTimes() {
            fromBtn.text = "Тихо с ${Prefs.fmt(Prefs.quietFrom(this))}"
            toBtn.text = "Тихо до ${Prefs.fmt(Prefs.quietTo(this))}"
        }
        fromBtn.setOnClickListener {
            pickTime(Prefs.quietFrom(this)) { Prefs.setQuietFrom(this, it); refreshTimes(); changed() }
        }
        toBtn.setOnClickListener {
            pickTime(Prefs.quietTo(this)) { Prefs.setQuietTo(this, it); refreshTimes(); changed() }
        }
        refreshTimes()
        root.addView(fromBtn)
        root.addView(toBtn)

        // --- Батарея ---
        root.addView(header("Надёжность"))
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
            text = "Хорошие синтезаторы: SherpaTTS (голос Руслан) и RHVoice — бесплатно в F-Droid.\n" +
                "Молчит на беззвучном, вибро и в «Не беспокоить».\n" +
                "Озвучивает Google Календарь и Samsung Календарь.\n\n(c) Павел Пилецкий"
        })

        setContentView(ScrollView(this).apply { addView(root) })

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() {
        super.onResume()
        status.text = if (granted()) "✅ Доступ к уведомлениям есть" else "⚠️ Нет доступа к уведомлениям"
        showEngine()
        voiceBtn.text = "Голос: " + (Prefs.voice(this)?.let { shortName(it) } ?: "по умолчанию")
        changed()
    }

    private fun granted() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        ?.contains(packageName) == true

    /** Обновить постоянное уведомление после смены настроек */
    private fun changed() { if (granted()) StatusNotif.update(this) }

    private fun test() { speaker.say("Календарь. Планёрка в десять. Кабинет пять, возьми отчёт по связи.") }

    private fun showEngine() {
        val pkg = speaker.currentEngine()
        val label = speaker.engines().firstOrNull { it.name == pkg }?.label ?: pkg ?: "системный"
        engineBtn.text = "Синтезатор: " + label + if (Prefs.engine(this) == null) " (системный)" else ""
    }

    private fun pickEngine() {
        val list = speaker.engines()
        if (list.isEmpty()) { toast("Синтезатор ещё загружается, попробуй через секунду"); return }
        val labels = (listOf("Системный по умолчанию") + list.map { it.label }).toTypedArray()
        val cur = Prefs.engine(this)?.let { e -> list.indexOfFirst { it.name == e } + 1 } ?: 0
        AlertDialog.Builder(this)
            .setTitle("Синтезатор речи")
            .setSingleChoiceItems(labels, cur) { d, i ->
                Prefs.setEngine(this, if (i == 0) null else list[i - 1].name)
                speaker.checkEngine()
                d.dismiss()
                voiceBtn.text = "Голос: по умолчанию"
                engineBtn.postDelayed({ showEngine(); test() }, 1500)
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun toast(t: String) = android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_LONG).show()

    private fun pickVoice() {
        if (!speaker.ready) { toast("Синтезатор ещё загружается, попробуй через секунду"); return }
        val voices = speaker.ruVoices()
        if (voices.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("У этого синтезатора нет русских голосов. Выбери другой синтезатор или нажми «Скачать ещё голоса».")
                .setPositiveButton("ОК", null).show()
            return
        }
        val labels = voices.mapIndexed { i, v -> "Голос ${i + 1} — ${describe(v)}" }.toTypedArray()
        val cur = voices.indexOfFirst { it.name == Prefs.voice(this) }
        AlertDialog.Builder(this)
            .setTitle("Выбери голос (нажми — услышишь)")
            .setSingleChoiceItems(labels, cur) { _, i ->
                Prefs.setVoice(this, voices[i].name)
                voiceBtn.text = "Голос: " + labels[i]
                test()
            }
            .setPositiveButton("Готово", null)
            .show()
    }

    private fun describe(v: Voice) = buildString {
        append(if (v.isNetworkConnectionRequired) "через интернет" else "офлайн")
        if (v.quality >= Voice.QUALITY_HIGH) append(", высокое качество")
        val n = v.name.lowercase()
        if ("female" in n || "#f" in n) append(", женский")
        if ("male" in n && "female" !in n || "#m" in n) append(", мужской")
        append(" (").append(shortName(v.name)).append(")")
    }

    private fun shortName(n: String) = n.substringAfterLast('-').take(12)

    private fun header(t: String) = TextView(this).apply {
        text = t; textSize = 17f; setPadding(0, pad, 0, pad / 3)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun button(t: String, onClick: () -> Unit) =
        Button(this).apply { text = t; setOnClickListener { onClick() } }

    private fun radios(items: List<Pair<Int, String>>, selected: Int, onPick: (Int) -> Unit) =
        RadioGroup(this).apply {
            items.forEach { (id, label) ->
                addView(RadioButton(this@MainActivity).apply {
                    this.id = View.generateViewId(); text = label; tag = id
                    isChecked = id == selected
                })
            }
            setOnCheckedChangeListener { g, checkedId -> onPick(g.findViewById<View>(checkedId).tag as Int) }
        }

    private fun pickTime(cur: Int, done: (Int) -> Unit) =
        TimePickerDialog(this, { _, h, m -> done(h * 60 + m) }, cur / 60, cur % 60, true).show()

    override fun onDestroy() {
        speaker.release()
        super.onDestroy()
    }
}
