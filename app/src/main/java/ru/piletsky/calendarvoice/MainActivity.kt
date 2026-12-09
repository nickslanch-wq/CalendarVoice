// Календарь с голосом (c) Павел Пилецкий
@file:Suppress("DEPRECATION")

package ru.piletsky.calendarvoice

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.Voice
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

class MainActivity : Activity() {

    // Палитра из концепции
    private val BG = Color.parseColor("#F5F5EF")
    private val SURFACE = Color.WHITE
    private val ACCENT = Color.parseColor("#23392F")
    private val ACTIVE = Color.parseColor("#B9D8A4")
    private val TEXT = Color.parseColor("#202420")
    private val MUTED = Color.parseColor("#5C635C")
    private val WARN = Color.parseColor("#F3E1C7")

    private lateinit var speaker: Speaker
    private lateinit var content: LinearLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var scroll: ScrollView
    private var tab = 0
    private val TABS = listOf("Главная", "Приложения", "Настройки")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = SURFACE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        speaker = Speaker(this)
        tab = savedInstanceState?.getInt("tab") ?: 0
        // Демо-настройки для скриншотов: только в отладочной сборке
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            intent.getBooleanExtra("demo", false)) {
            Prefs.setName(this, "Николай")
            listOf("calendar", "sms", "mail").forEach { Prefs.setCat(this, it, true) }
            Prefs.setRepeatMin(this, 5)
        }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        scroll = ScrollView(this).apply { addView(content); isFillViewport = true }
        root.addView(scroll,
            LinearLayout.LayoutParams(-1, 0, 1f))
        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(SURFACE)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        root.addView(tabBar, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }

    override fun onResume() { super.onResume(); render() }

    private fun render() {
        content.removeAllViews()
        when (tab) { 0 -> buildMain(); 1 -> buildApps(); else -> buildSettings() }
        tabBar.removeAllViews()
        TABS.forEachIndexed { i, t ->
            tabBar.addView(TextView(this).apply {
                text = t; textSize = 15f; gravity = Gravity.CENTER
                setTextColor(ACCENT)
                typeface = if (i == tab) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                minHeight = dp(48)
                if (i == tab) background = round(ACTIVE, 24)
                setOnClickListener { tab = i; render(); scroll.scrollTo(0, 0) }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        if (granted()) StatusNotif.update(this)
    }

    // ================= ГЛАВНАЯ =================
    private fun buildMain() {
        content.addView(h1("Не забыть"))

        val st = status()
        card(if (st.ok) ACTIVE else WARN) {
            addView(TextView(context).apply { text = st.title; textSize = 26f; setTextColor(ACCENT); typeface = Typeface.DEFAULT_BOLD })
            addView(sub(st.reason))
            st.action?.let { (label, run) -> addView(primary(label, run)) }
        }

        card {
            addView(switchRow("Озвучивание включено", null, Prefs.enabled(this@MainActivity)) {
                Prefs.setEnabled(this@MainActivity, it); render()
            })
        }

        val (n, list) = Sources.summary(this)
        card {
            addView(h2(when { n < 0 -> "Все приложения"; n == 0 -> "Источники не выбраны"; else -> "${plural(n)} активны" }))
            if (n > 0) addView(sub(list))
            addView(secondary("Выбрать приложения") { tab = 1; render() })
        }

        card {
            addView(h2("Тихие часы"))
            addView(sub(if (Prefs.quietOn(this@MainActivity))
                "${Prefs.fmt(Prefs.quietFrom(this@MainActivity))} — ${Prefs.fmt(Prefs.quietTo(this@MainActivity))}" else "Выключены"))
        }

        content.addView(primary("Проверить голос") { test() })
    }

    /** Статус: ок?, заголовок, причина, действие */
    private data class St(val ok: Boolean, val title: String, val reason: String, val action: Pair<String, () -> Unit>?)

    private fun status(): St {
        if (!granted()) return St(false, "Нет доступа", "Без доступа к уведомлениям я ничего не слышу.",
            "Дать доступ" to { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
        if (!Prefs.enabled(this)) return St(false, "Озвучка выключена", "Включите переключатель ниже.", null)
        if (Sources.summary(this).first == 0) return St(false, "Нечего слушать", "Не выбрано ни одного источника.",
            "Выбрать приложения" to { tab = 1; render() })
        if (speaker.ready && speaker.engines().isEmpty()) return St(false, "Нет синтезатора речи",
            "Установите синтезатор (Google, RHVoice, SherpaTTS).", "Открыть настройки речи" to { openTts() })
        val am = getSystemService(AudioManager::class.java)
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return St(false, "Телефон на беззвучном",
            "В беззвучном и вибро режиме я молчу.", null)
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL)
            return St(false, "Режим «Не беспокоить»", "Пока он включён, я молчу.", null)
        if (Prefs.inQuietHours(this, Calendar.getInstance())) return St(false, "Тихие часы",
            "Молчу до ${Prefs.fmt(Prefs.quietTo(this))}.", null)
        if (Prefs.output(this) == Prefs.OUT_HEADPHONES && speaker.headphones() == null)
            return St(false, "Нет наушников", "Выбрано «только в наушники» — без них молчу.", null)
        return St(true, "Я на связи", "Озвучивание включено.", null)
    }

    // ================= ПРИЛОЖЕНИЯ =================
    private fun buildApps() {
        content.addView(h1("Выберите, что озвучивать"))

        val all = Prefs.allApps(this)
        card {
            addView(switchRow("Все уведомления", "Любые приложения, кроме фоновых (музыка, загрузки)", all) {
                Prefs.setAllApps(this@MainActivity, it); render()
            })
        }

        card {
            Sources.CATS.forEach { cat ->
                val found = Sources.installed(this@MainActivity, cat)
                val subText = if (found.isEmpty()) "не найдено на телефоне — добавьте в «Другие приложения»"
                              else found.joinToString(", ")
                addView(switchRow(cat.title, subText, all || cat.id in Prefs.cats(this@MainActivity), enabled = !all) {
                    Prefs.setCat(this@MainActivity, cat.id, it)
                })
            }
        }

        card {
            addView(h2("Другие приложения"))
            val custom = Prefs.custom(this@MainActivity).mapNotNull { Sources.label(this@MainActivity, it) }
            addView(sub(if (custom.isEmpty()) "Не выбраны" else custom.joinToString(", ")))
            addView(secondary("Выбрать из установленных") { pickApps() })
        }

        card {
            addView(h2("Что зачитывать"))
            addView(switchRow("Текст сообщения", "Иначе — только приложение и отправитель", Prefs.readText(this@MainActivity)) {
                Prefs.setReadText(this@MainActivity, it)
            })
            addView(switchRow("Скрывать коды подтверждения", "Скажу «пришёл код», без цифр", Prefs.hideCodes(this@MainActivity)) {
                Prefs.setHideCodes(this@MainActivity, it)
            })
        }
    }

    private fun pickApps() {
        val apps = Sources.launchable(this)
        val sel = Prefs.custom(this).toMutableSet()
        AlertDialog.Builder(this)
            .setTitle("Другие приложения")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(),
                apps.map { it.first in sel }.toBooleanArray()) { _, i, on ->
                if (on) sel += apps[i].first else sel -= apps[i].first
            }
            .setPositiveButton("Готово") { _, _ -> Prefs.setCustom(this, sel); render() }
            .setNegativeButton("Отмена", null)
            .show()
    }

    // ================= НАСТРОЙКИ =================
    private fun buildSettings() {
        content.addView(h1("Настройки"))

        card {
            addView(h2("Как к вам обращаться"))
            addView(sub("Имя прозвучит в начале каждого уведомления"))
            addView(EditText(context).apply {
                setText(Prefs.name(this@MainActivity))
                hint = "Например: Павел"
                textSize = 18f
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(s: Editable?) { Prefs.setName(this@MainActivity, s.toString()) }
                })
            })
        }

        card {
            addView(h2("Голос"))
            addView(sub(engineLabel() + " · ${voiceLabel()} · ×%.1f".format(Prefs.rate(this@MainActivity))))
            addView(secondary("Синтезатор") { pickEngine() })
            addView(secondary("Голос") { pickVoice() })
            addView(sub("Скорость речи"))
            addView(SeekBar(context).apply {
                max = 15
                progress = ((Prefs.rate(this@MainActivity) - 0.5f) * 10).toInt()
                progressTintList = ColorStateList.valueOf(ACCENT); thumbTintList = ColorStateList.valueOf(ACCENT)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { Prefs.setRate(this@MainActivity, 0.5f + p / 10f) }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) { test(); render() }
                })
            })
            addView(primary("Проверить голос") { test() })
            addView(secondary("Скачать ещё голоса") { openTts() })
        }

        card {
            addView(h2("Куда говорить"))
            addView(radios(listOf(
                Prefs.OUT_AUTO to "Автоматически",
                Prefs.OUT_SPEAKER to "Всегда в динамик",
                Prefs.OUT_HEADPHONES to "Только в наушники (без них — молчать)"
            ), Prefs.output(this@MainActivity)) { Prefs.setOutput(this@MainActivity, it) })
        }

        card {
            addView(h2("Музыка и видео"))
            addView(radios(listOf(0 to "Пауза, озвучить, продолжить", 1 to "Приглушить и озвучить поверх"),
                if (Prefs.duck(this@MainActivity)) 1 else 0) { Prefs.setDuck(this@MainActivity, it == 1) })
        }

        card {
            addView(h2("Повтор напоминаний календаря"))
            addView(sub("Пока не смахнёте уведомление, не больше 3 раз"))
            addView(radios(listOf(0 to "Не повторять", 1 to "Через 1 минуту", 5 to "Через 5 минут", 15 to "Через 15 минут"),
                Prefs.repeatMin(this@MainActivity)) { Prefs.setRepeatMin(this@MainActivity, it) })
        }

        card {
            addView(h2("Тихие часы"))
            addView(switchRow("Молчать в тихие часы", null, Prefs.quietOn(this@MainActivity)) { Prefs.setQuietOn(this@MainActivity, it) })
            addView(secondary("С ${Prefs.fmt(Prefs.quietFrom(this@MainActivity))}") {
                pickTime(Prefs.quietFrom(this@MainActivity)) { Prefs.setQuietFrom(this@MainActivity, it); render() }
            })
            addView(secondary("До ${Prefs.fmt(Prefs.quietTo(this@MainActivity))}") {
                pickTime(Prefs.quietTo(this@MainActivity)) { Prefs.setQuietTo(this@MainActivity, it); render() }
            })
            addView(sub("Также молчу на беззвучном, вибро и в «Не беспокоить»."))
        }

        card {
            addView(h2("Надёжность"))
            addView(sub(if (granted()) "✓ Доступ к уведомлениям есть" else "✗ Нет доступа к уведомлениям"))
            addView(secondary("Доступ к уведомлениям") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
            addView(secondary("Не усыплять приложение (батарея)") {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                } catch (e: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            })
        }

        content.addView(secondary("Политика конфиденциальности") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/nickslanch-wq/CalendarVoice/blob/main/PRIVACY.md")))
        })
        content.addView(sub("Переписка никуда не отправляется. Сетевой синтезатор может передавать текст в интернет — " +
            "для полной приватности выберите офлайн-голос.\n\n(c) Павел Пилецкий"))
    }

    // ================= ГОЛОС =================
    private fun test() { speaker.say(Prefs.withName(this, "Календарь. Планёрка в десять. Кабинет пять, возьмите отчёт.")) }

    private fun openTts() {
        try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
        catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun engineLabel(): String {
        val pkg = speaker.currentEngine()
        return speaker.engines().firstOrNull { it.name == pkg }?.label ?: "Системный синтезатор"
    }

    private fun voiceLabel() = Prefs.voice(this)?.let { shortName(it) } ?: "голос по умолчанию"

    private fun pickEngine() {
        val list = speaker.engines()
        if (list.isEmpty()) { toast("Синтезатор ещё загружается, попробуйте через секунду"); return }
        val labels = (listOf("Системный по умолчанию") + list.map { it.label }).toTypedArray()
        val cur = Prefs.engine(this)?.let { e -> list.indexOfFirst { it.name == e } + 1 } ?: 0
        AlertDialog.Builder(this)
            .setTitle("Синтезатор речи")
            .setSingleChoiceItems(labels, cur) { d, i ->
                Prefs.setEngine(this, if (i == 0) null else list[i - 1].name)
                speaker.checkEngine()
                d.dismiss()
                content.postDelayed({ render(); test() }, 1500)
            }
            .setNegativeButton("Отмена", null).show()
    }

    private fun pickVoice() {
        if (!speaker.ready) { toast("Синтезатор ещё загружается, попробуйте через секунду"); return }
        val voices = speaker.ruVoices()
        if (voices.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("У этого синтезатора нет русских голосов. Выберите другой синтезатор или скачайте голоса.")
                .setPositiveButton("ОК", null).show()
            return
        }
        val labels = voices.mapIndexed { i, v -> "Голос ${i + 1} — ${describe(v)}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Выберите голос (нажмите — услышите)")
            .setSingleChoiceItems(labels, voices.indexOfFirst { it.name == Prefs.voice(this) }) { _, i ->
                Prefs.setVoice(this, voices[i].name); test()
            }
            .setPositiveButton("Готово") { _, _ -> render() }.show()
    }

    private fun describe(v: Voice) = buildString {
        append(if (v.isNetworkConnectionRequired) "через интернет" else "офлайн")
        if (v.quality >= Voice.QUALITY_HIGH) append(", высокое качество")
        val n = v.name.lowercase()
        if ("female" in n || "#f" in n) append(", женский")
        else if ("male" in n || "#m" in n) append(", мужской")
        append(" (").append(shortName(v.name)).append(")")
    }

    private fun shortName(n: String) = n.substringAfterLast('-').take(14)

    // ================= UI-ПОМОЩНИКИ =================
    private fun granted() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        ?.contains(packageName) == true

    private fun plural(n: Int) = "$n " + when {
        n % 10 == 1 && n % 100 != 11 -> "источник"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "источника"
        else -> "источников"
    }

    private fun round(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun card(color: Int = SURFACE, fill: LinearLayout.() -> Unit) {
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(color, 20)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            fill()
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }

    private fun h1(t: String) = TextView(this).apply {
        text = t; textSize = 24f; setTextColor(ACCENT); typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(4), dp(4), dp(4), dp(14))
    }

    private fun h2(t: String) = TextView(this).apply {
        text = t; textSize = 18f; setTextColor(TEXT); typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(2), 0, dp(4))
    }

    private fun sub(t: String) = TextView(this).apply {
        text = t; textSize = 15f; setTextColor(MUTED); setPadding(0, dp(2), 0, dp(6))
    }

    private fun primary(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE)
        background = round(ACCENT, 16); minHeight = dp(52); stateListAnimator = null
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }

    private fun secondary(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(ACCENT)
        background = round(Color.parseColor("#E9F1E1"), 16); minHeight = dp(48); stateListAnimator = null
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }

    private fun switchRow(title: String, subText: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            val sw = Switch(context).apply {
                text = title; textSize = 17f; setTextColor(TEXT); isChecked = checked; isEnabled = enabled
                minHeight = dp(48)
                thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(ACCENT, Color.parseColor("#BDBDB5")))
                trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(ACTIVE, Color.parseColor("#DEDED6")))
                setOnCheckedChangeListener { _, v -> onChange(v) }
            }
            addView(sw, ViewGroup.LayoutParams(-1, -2))
            subText?.let { addView(sub(it).apply { textSize = 13f; setPadding(0, 0, dp(56), 0) }) }
        }

    private fun radios(items: List<Pair<Int, String>>, selected: Int, onPick: (Int) -> Unit) =
        RadioGroup(this).apply {
            items.forEach { (id, label) ->
                addView(RadioButton(this@MainActivity).apply {
                    this.id = View.generateViewId(); text = label; tag = id; textSize = 16f; setTextColor(TEXT)
                    minHeight = dp(48); buttonTintList = ColorStateList.valueOf(ACCENT)
                    isChecked = id == selected
                })
            }
            setOnCheckedChangeListener { g, checkedId ->
                (g.findViewById<View>(checkedId)?.tag as? Int)?.let(onPick)
            }
        }

    private fun pickTime(cur: Int, done: (Int) -> Unit) =
        TimePickerDialog(this, { _, h, m -> done(h * 60 + m) }, cur / 60, cur % 60, true).show()

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        speaker.release()
        super.onDestroy()
    }
}
