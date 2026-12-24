// Озвучь (c) Ник Сланченко · slanchenko.art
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
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.Voice
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    // Палитра под иконку: ночной индиго, лавандовое свечение, лаймовый акцент
    private val BG = Color.parseColor("#0E0F2E")
    private val SURFACE = Color.parseColor("#1A1B47")
    private val SURFACE2 = Color.parseColor("#262862")
    private val LIME = Color.parseColor("#E8F54A")
    private val ON_LIME = Color.parseColor("#14152E")
    private val LAVENDER = Color.parseColor("#C9BDFF")
    private val PURPLE = Color.parseColor("#7B5CF0")
    private val TEXT = Color.parseColor("#F2F2FA")
    private val MUTED = Color.parseColor("#A3A4C9")
    private val WARN = Color.parseColor("#3D2F52")

    private lateinit var speaker: Speaker
    private lateinit var content: LinearLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var scroll: ScrollView
    private var tab = 0
    private val TABS = listOf("Главная", "История", "Источники", "Настройки")
    private val timeFmt = SimpleDateFormat("HH:mm", Locale("ru"))

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = SURFACE
        speaker = Speaker(this)
        tab = savedInstanceState?.getInt("tab") ?: 0
        // Демо-настройки для скриншотов: только в отладочной сборке
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            intent.getBooleanExtra("demo", false)) {
            Prefs.setName(this, "Николай")
            listOf("calendar", "sms", "mail").forEach { Prefs.setCat(this, it, true) }
            Prefs.setRepeatMin(this, 5)
            if (History.all().none { it.channel == "demo" }) {
                val now = System.currentTimeMillis()
                fun h(m: Int, pkg: String, l: String, t: String, x: String, ok: Boolean, st: String) =
                    History.add(History.Item(now - m * 60_000L, pkg, l, "demo", t, x, ok, st))
                h(95, "com.google.android.gm", "Почта", "Отчёт по связи", "Пришлите, пожалуйста, до пятницы", true, "озвучено")
                h(62, "com.google.android.apps.messaging", "СМС", "900", "пришёл код подтверждения, цифры не зачитываю", true, "озвучено")
                h(40, "com.whatsapp", "WhatsApp", "Поиск новых сообщений", "", false, "скрыто фильтром")
                h(18, "com.google.android.calendar", "Календарь", "Планёрка", "10:00 – 10:30, кабинет 5", true, "озвучено")
                h(3, "com.google.android.calendar", "Календарь", "Пробежка с клубом", "18:30, набережная", false, "тихие часы")
                Prefs.addMute(this, Prefs.Mute("ch", "com.whatsapp", "demo", "WhatsApp: такие, как «Поиск новых сообщений»"))
            }
        }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }
        scroll = ScrollView(this).apply { addView(content); isFillViewport = true }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
            setBackgroundColor(SURFACE)
            setPadding(dp(6), dp(8), dp(6), dp(8))
        }
        root.addView(tabBar, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        if (savedInstanceState == null) activateFrom(intent)

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); activateFrom(intent) }

    /** Возврат с оплаты: ozvuch://pro?code=… */
    private fun activateFrom(i: Intent?) {
        val uri = i?.data?.takeIf { it.scheme == "ozvuch" && it.host == "pro" } ?: return
        i.data = null
        activate(uri.getQueryParameter("code").orEmpty())
    }

    private fun activate(code: String) {
        if (Pro.verify(code) != null) {
            Prefs.setProCode(this, code.trim()); Prefs.setOrders(this, emptyList())
            toast("PRO активирован. Спасибо!")
        } else toast("Код не подошёл. Проверьте, что скопировали его целиком.")
    }

    private fun openWeb(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (e: android.content.ActivityNotFoundException) { toast("Не нашёлся браузер") }
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }

    override fun onResume() {
        super.onResume()
        val pm = getSystemService(android.os.PowerManager::class.java)
        Journal.log(this, "Открыто приложение ${ver()}: доступ ${if (granted()) "есть" else "НЕТ"}, " +
            "служба ${if (CalendarListener.connected) "работает" else "НЕ подключена"}, " +
            "батарея ${if (pm.isIgnoringBatteryOptimizations(packageName)) "без ограничений" else "с ограничениями"}")
        if (granted() && !CalendarListener.connected) {
            CalendarListener.rebind(this)
            content.postDelayed({ render() }, 1500)
        }
        History.onChange = { if (tab == 1) render() }
        render()
    }

    override fun onPause() { History.onChange = null; super.onPause() }

    private fun render() {
        content.removeAllViews()
        when (tab) { 0 -> buildMain(); 1 -> buildHistory(); 2 -> buildApps(); else -> buildSettings() }
        tabBar.removeAllViews()
        TABS.forEachIndexed { i, t ->
            tabBar.addView(TextView(this).apply {
                text = t; textSize = 13.5f; gravity = Gravity.CENTER; maxLines = 1
                setPadding(dp(2), 0, dp(2), 0)
                // крупный шрифт в системе — надпись уменьшится, но останется в одну строку
                setAutoSizeTextTypeUniformWithConfiguration(8, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                setTextColor(if (i == tab) ON_LIME else MUTED)
                typeface = if (i == tab) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                minHeight = dp(48)
                if (i == tab) background = round(LIME, 24)
                setOnClickListener { tab = i; render(); scroll.scrollTo(0, 0) }
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        if (granted()) StatusNotif.update(this)
    }

    // ================= ГЛАВНАЯ =================
    private fun buildMain() {
        content.addView(h1("Озвучь"))

        val st = status()
        card(if (st.ok) glow() else round(WARN, 24)) {
            addView(TextView(context).apply {
                text = st.title; textSize = 28f; setTextColor(if (st.ok) Color.WHITE else LAVENDER)
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(sub(st.reason).apply { setTextColor(Color.parseColor("#E4DEFF")) })
            st.action?.let { (label, run) -> addView(primary(label, run)) }
        }

        proCard()

        card {
            addView(switchRow("Озвучивание включено", null, Prefs.enabled(this@MainActivity)) {
                Prefs.setEnabled(this@MainActivity, it)
                Journal.log(this@MainActivity, if (it) "Озвучка включена вручную" else "Озвучка выключена вручную")
                StatusNotif.update(this@MainActivity); render()
            })
            val paused = Prefs.paused(this@MainActivity)
            addView(switchRow("Пауза — поспать днём",
                if (paused) "Молчу ${Prefs.pauseText(this@MainActivity)}, потом включусь сама"
                else "Выключить на время — потом включусь сама", paused) { on ->
                if (!on) { Pause.set(this@MainActivity, 0); render(); return@switchRow }
                val opts = listOf(30 to "30 минут", 60 to "1 час", 90 to "1,5 часа", 120 to "2 часа", 180 to "3 часа", -1 to "Пока не выключу")
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Сколько молчать?")
                    .setItems(opts.map { it.second }.toTypedArray()) { _, i -> Pause.set(this@MainActivity, opts[i].first); render() }
                    .setOnCancelListener { render() }
                    .show()
            })
        }

        val (n, list) = Sources.summary(this)
        card {
            addView(h2(when { n < 0 -> "Все приложения"; n == 0 -> "Источники не выбраны"; else -> "${plural(n)} активны" }))
            if (n > 0) addView(sub(list))
            addView(secondary("Выбрать приложения") { tab = 2; render() })
        }

        val last = History.all().firstOrNull()
        card {
            addView(h2("Последнее уведомление"))
            addView(sub(last?.let { "${timeFmt.format(Date(it.time))} · ${it.label} · ${it.status}\n${it.title}" }
                ?: "Пока ничего не приходило"))
            addView(secondary("Открыть историю") { tab = 1; render() })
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
        if (!CalendarListener.connected) return St(false, "Служба остановлена системой",
            "Android выгрузил меня из памяти. Нажмите «Перезапустить», и разрешите работу в фоне, чтобы это не повторялось.",
            "Перезапустить" to { CalendarListener.rebind(this); content.postDelayed({ render() }, 1500); askBattery() })
        if (!Prefs.enabled(this)) return St(false, "Озвучка выключена", "Включите переключатель ниже.", null)
        if (Sources.summary(this).first == 0) return St(false, "Нечего слушать", "Не выбрано ни одного источника.",
            "Выбрать приложения" to { tab = 2; render() })
        if (speaker.ready && speaker.engines().isEmpty()) return St(false, "Нет синтезатора речи",
            "Установите синтезатор речи — например, RuVoice TTS.", "Установить RuVoice из RuStore" to { openRuVoice() })
        val am = getSystemService(AudioManager::class.java)
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return St(false, "Телефон на беззвучном",
            "В беззвучном и вибро режиме я молчу.", null)
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL)
            return St(false, "Режим «Не беспокоить»", "Пока он включён, я молчу.", null)
        if (Prefs.paused(this)) return St(false, "Пауза — сплю 😴",
            "Молчу ${Prefs.pauseText(this)}, потом включусь сама.", "Продолжить сейчас" to { Pause.set(this, 0); render() })
        if (Prefs.inQuietHours(this, Calendar.getInstance())) return St(false, "Тихие часы",
            "Молчу до ${Prefs.fmt(Prefs.quietTo(this))}.", null)
        if (Prefs.output(this) == Prefs.OUT_HEADPHONES && speaker.headphones() == null)
            return St(false, "Нет наушников", "Выбрано «только в наушники» — без них молчу.", null)
        return St(true, "Я на связи", "Озвучивание включено.", null)
    }

    // ================= ИСТОРИЯ =================
    private fun buildHistory() {
        content.addView(h1("История"))
        content.addView(sub("Нажмите на уведомление, чтобы отключить именно такие — не всё приложение. " +
            "История хранится только в памяти телефона и стирается при перезапуске."))

        val items = History.all()
        if (items.isEmpty()) {
            card { addView(sub("Пока пусто. Как только придёт уведомление, оно появится здесь.")) }
        } else {
            items.forEach { item -> historyRow(item) }
            content.addView(secondary("Очистить историю") { History.clear() })
        }

        val mutes = Prefs.mutes(this)
        content.addView(h2("Фильтры (${mutes.size})").apply { setPadding(dp(4), dp(20), 0, dp(8)) })
        if (mutes.isEmpty()) {
            card { addView(sub("Фильтров нет. Добавьте из истории — нажмите на лишнее уведомление.")) }
        } else card {
            mutes.forEach { m ->
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                    addView(TextView(context).apply { text = m.desc; textSize = 15f; setTextColor(TEXT) },
                        LinearLayout.LayoutParams(0, -2, 1f))
                    addView(TextView(context).apply {
                        text = "Убрать"; textSize = 14f; setTextColor(LIME); typeface = Typeface.DEFAULT_BOLD
                        setPadding(dp(12), dp(12), dp(4), dp(12))
                        setOnClickListener { Prefs.removeMute(this@MainActivity, m); render() }
                    })
                })
            }
        }
    }

    private fun historyRow(it: History.Item) {
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(SURFACE, 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = "${it.label} · ${timeFmt.format(Date(it.time))}"; textSize = 13f; setTextColor(MUTED)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(TextView(context).apply {
                    text = it.status; textSize = 12f; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (it.spoken) ON_LIME else LAVENDER)
                    background = round(if (it.spoken) LIME else SURFACE2, 12)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                })
            })
            if (it.title.isNotEmpty()) addView(TextView(context).apply {
                text = it.title; textSize = 16f; setTextColor(TEXT); typeface = Typeface.DEFAULT_BOLD
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(6), 0, 0)
            })
            if (it.text.isNotEmpty()) addView(TextView(context).apply {
                text = it.text; textSize = 14f; setTextColor(MUTED); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            })
            setOnClickListener { _ -> historyActions(it) }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }

    private fun historyActions(i: History.Item) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        val lock = if (Pro.active(this)) "" else " · PRO"
        if (i.channel.isNotEmpty()) actions += "Не озвучивать такие уведомления ${i.label}$lock" to {
            if (!needPro("Точечные фильтры")) Prefs.addMute(this, Prefs.Mute("ch", i.pkg, i.channel,
                "${i.label}: такие, как «${i.title.ifEmpty { i.text }.take(40)}»"))
        }
        if (i.title.isNotEmpty()) actions += "Не озвучивать с заголовком «${i.title.take(30)}»$lock" to {
            if (!needPro("Точечные фильтры"))
                Prefs.addMute(this, Prefs.Mute("ti", i.pkg, i.title, "${i.label}: заголовок «${i.title.take(40)}»"))
        }
        if (Sources.isEnabled(this, i.pkg)) actions += "Не озвучивать ${i.label} совсем" to { muteApp(i) }
        else actions += "Озвучивать ${i.label}" to {
            Prefs.mutes(this).filter { it.pkg == i.pkg && it.kind == "ap" }.forEach { Prefs.removeMute(this, it) }
            Sources.catOf(this, i.pkg)?.let { Prefs.setCat(this, it.id, true) }
                ?: Prefs.setCustom(this, Prefs.custom(this) + i.pkg)
        }
        actions += "Прочитать вслух" to {
            speaker.say(Prefs.withName(this, listOf(i.label, i.title, i.text).filter { it.isNotEmpty() }.joinToString(". ")))
        }
        AlertDialog.Builder(this)
            .setTitle(i.title.ifEmpty { i.label })
            .setItems(actions.map { it.first }.toTypedArray()) { _, w -> actions[w].second(); render() }
            .setNegativeButton("Отмена", null).show()
    }

    private fun muteApp(i: History.Item) {
        val cat = Sources.catOf(this, i.pkg)
        when {
            Prefs.allApps(this) -> Prefs.addMute(this, Prefs.Mute("ap", i.pkg, "", "${i.label}: всё приложение"))
            i.pkg in Prefs.custom(this) -> Prefs.setCustom(this, Prefs.custom(this) - i.pkg)
            cat != null -> Prefs.setCat(this, cat.id, false)
        }
    }

    // ================= ПРИЛОЖЕНИЯ =================
    private fun buildApps() {
        content.addView(h1("Что озвучивать"))

        val all = Prefs.allApps(this) && Pro.active(this)
        if (!Pro.active(this)) card(round(WARN, 22)) {
            addView(sub("Бесплатная версия: календарь и ещё ${Pro.FREE_EXTRA} источника на выбор. В PRO — без ограничений.")
                .apply { setTextColor(LAVENDER) })
            addView(primary("Получить PRO за ${Pro.PRICE}") { showPro() })
        }
        card {
            addView(switchRow("Все уведомления", "Любые приложения, кроме фоновых (музыка, загрузки). " +
                "Лишнее отключайте точечно во вкладке «История»." + if (Pro.active(this@MainActivity)) "" else " · PRO", all) {
                if (it && needPro("Все уведомления")) render() else { Prefs.setAllApps(this@MainActivity, it); render() }
            })
        }

        card {
            Sources.CATS.forEach { cat ->
                val found = Sources.installed(this@MainActivity, cat)
                val subText = if (found.isEmpty()) "не найдено на телефоне — добавьте в «Другие приложения»"
                              else found.joinToString(", ")
                addView(switchRow(cat.title, subText, all || cat.id in Prefs.cats(this@MainActivity), enabled = !all) {
                    if (it && cat.id != "calendar" && !Pro.active(this@MainActivity) &&
                        Sources.extraCount(this@MainActivity) >= Pro.FREE_EXTRA) {
                        needPro("Больше ${Pro.FREE_EXTRA} источников"); render()
                    } else { Prefs.setCat(this@MainActivity, cat.id, it); render() }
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
            .setPositiveButton("Готово") { _, _ ->
                val extra = Prefs.cats(this).count { it != "calendar" } + sel.size
                if (!Pro.active(this) && extra > Pro.FREE_EXTRA) needPro("Больше ${Pro.FREE_EXTRA} источников")
                else Prefs.setCustom(this, sel)
                render()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    // ================= НАСТРОЙКИ =================
    private fun buildSettings() {
        content.addView(h1("Настройки"))
        proCard()

        card {
            addView(h2("Как к вам обращаться"))
            addView(sub("Имя прозвучит в начале каждого уведомления" + if (Pro.active(this@MainActivity)) "" else " · только в PRO"))
            addView(EditText(context).apply {
                setText(Prefs.name(this@MainActivity))
                hint = "Например: Павел"
                textSize = 18f; setTextColor(TEXT); setHintTextColor(MUTED)
                backgroundTintList = ColorStateList.valueOf(LAVENDER)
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
                progressTintList = ColorStateList.valueOf(LIME); thumbTintList = ColorStateList.valueOf(LIME)
                progressBackgroundTintList = ColorStateList.valueOf(SURFACE2)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { Prefs.setRate(this@MainActivity, 0.5f + p / 10f) }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) { test(); render() }
                })
            })
            addView(primary("Проверить голос") { test() })
        }

        card(glow()) {
            addView(h2("Живой русский голос").apply { setTextColor(Color.WHITE) })
            addView(sub("RuVoice TTS — бесплатный нейросетевой синтезатор, работает без интернета. " +
                "Установите, затем выберите его в «Синтезатор».").apply { setTextColor(Color.parseColor("#E4DEFF")) })
            addView(primary("Установить RuVoice из RuStore") { openRuVoice() })
            addView(secondary("Другие голоса в настройках Android") { openTts() })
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
            addView(sub("Пока не смахнёте уведомление, не больше 3 раз" + if (Pro.active(this@MainActivity)) "" else " · PRO"))
            addView(radios(listOf(0 to "Не повторять", 1 to "Через 1 минуту", 5 to "Через 5 минут", 15 to "Через 15 минут"),
                Prefs.repeatMin(this@MainActivity)) {
                    if (it > 0 && needPro("Повтор напоминаний")) render() else Prefs.setRepeatMin(this@MainActivity, it)
                })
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
            addView(h2("Журнал работы"))
            addView(sub("Что приложение делало и почему промолчало: служба, синтезатор, звук, пауза. Тексты сообщений не записываются, журнал хранится только на телефоне."))
            addView(secondary("Открыть журнал") { showJournal() })
        }

        card {
            addView(h2("Надёжность"))
            addView(sub(if (granted()) "✓ Доступ к уведомлениям есть" else "✗ Нет доступа к уведомлениям"))
            addView(secondary("Доступ к уведомлениям") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
            addView(sub(if (CalendarListener.connected) "✓ Служба работает" else "✗ Служба остановлена системой"))
            addView(secondary("Перезапустить службу") { CalendarListener.rebind(this@MainActivity); content.postDelayed({ render() }, 1500) })
            addView(secondary("Не усыплять приложение (батарея)") { askBattery() })
        }

        content.addView(secondary("Политика конфиденциальности") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/nickslanch-wq/CalendarVoice/blob/main/PRIVACY.md")))
        })
        content.addView(sub("Переписка никуда не отправляется. Сетевой синтезатор может передавать текст в интернет — " +
            "для полной приватности выберите офлайн-голос.").apply { setPadding(dp(4), dp(12), dp(4), 0) })
        content.addView(TextView(this).apply {
            text = "Создатель — Ник Сланченко · slanchenko.art"
            textSize = 14f; setTextColor(LAVENDER); gravity = Gravity.CENTER
            setPadding(dp(4), dp(20), dp(4), dp(8)); minHeight = dp(48)
            setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://slanchenko.art"))) }
        })
    }

    // ================= PRO =================
    private fun proCard() {
        val owner = Pro.owner(this)
        val days = Pro.trialDaysLeft(this)
        card(if (owner != null) round(SURFACE, 22) else glow()) {
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = "PRO"; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ON_LIME)
                    background = round(LIME, 10); setPadding(dp(10), dp(3), dp(10), dp(3))
                })
                addView(TextView(context).apply {
                    text = when {
                        owner != null -> "  PRO активен"
                        days > 0 -> "  Пробный период: ${daysWord(days)}"
                        else -> "  Бесплатная версия"
                    }
                    textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
                })
            })
            addView(sub(when {
                owner != null -> "Спасибо за поддержку! Все функции открыты навсегда. Покупка: $owner."
                days > 0 -> "Все функции открыты. Потом — PRO за ${Pro.PRICE} один раз, без подписки и рекламы."
                else -> "Работают календарь и ещё ${Pro.FREE_EXTRA} источника. PRO откроет всё — ${Pro.PRICE} один раз."
            }).apply { setTextColor(Color.parseColor("#E4DEFF")) })
            if (owner == null) {
                addView(primary(if (days > 0) "Купить PRO за ${Pro.PRICE}" else "Получить PRO за ${Pro.PRICE}") { showPro() })
                Pro.checkUrl(context)?.let { url -> addView(secondary("Я уже оплатил, проверить") { openWeb(url) }) }
            }
        }
    }

    private fun daysWord(n: Int) = "$n " + when {
        n % 10 == 1 && n % 100 != 11 -> "день"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "дня"
        else -> "дней"
    }

    /** true — функция закрыта (и показан экран PRO) */
    private fun needPro(feature: String): Boolean {
        if (Pro.active(this)) return false
        showPro(feature); return true
    }

    private fun showPro(feature: String? = null) {
        val msg = buildString {
            feature?.let { append("«$it» — функция PRO.\n\n") }
            append("Что даёт PRO:\n")
            append("• Любое число источников и «Все уведомления»\n")
            append("• Точечные фильтры из истории\n")
            append("• Обращение по имени\n")
            append("• Повтор напоминаний календаря\n")
            append("• Все будущие функции\n\n")
            append("${Pro.PRICE} один раз, навсегда. Без подписки и рекламы.\n")
            append("После оплаты нажмите «Включить PRO», и всё откроется само. Вопросы: ${Pro.SUPPORT_EMAIL}")
        }
        AlertDialog.Builder(this)
            .setTitle("Озвучь PRO")
            .setMessage(msg)
            .setPositiveButton("Купить за ${Pro.PRICE}") { _, _ ->
                openWeb(Pro.buyUrl(this))
            }
            .setNeutralButton("Ввести код") { _, _ -> enterCode() }
            .setNegativeButton("Позже", null)
            .show()
    }

    private fun enterCode() {
        val input = EditText(this).apply {
            hint = "Вставьте код"; setTextColor(TEXT); setHintTextColor(MUTED)
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        AlertDialog.Builder(this)
            .setTitle("Код активации PRO")
            .setView(input)
            .setPositiveButton("Активировать") { _, _ ->
                activate(input.text.toString())
                render()
            }
            .setNegativeButton("Отмена", null).show()
    }

    // ================= ГОЛОС =================
    private fun test() { speaker.say(Prefs.withName(this, "Календарь. Планёрка в десять. Кабинет пять, возьмите отчёт.")) }

    private fun openTts() {
        try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
        catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    /** RuVoice TTS: сначала приложение RuStore, если его нет — страница в браузере */
    private fun openRuVoice() {
        val pkg = "ru.kost.ruvoice"
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("rustore://apps.rustore.ru/app/$pkg"))) }
        catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.rustore.ru/catalog/app/$pkg")))
        }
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
                .setMessage("У этого синтезатора нет русских голосов. Установите RuVoice TTS или выберите другой синтезатор.")
                .setPositiveButton("Установить RuVoice") { _, _ -> openRuVoice() }
                .setNegativeButton("Закрыть", null).show()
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
    private fun ver() = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Exception) { "" }

    private fun showJournal() {
        val lines = Journal.read(this)
        val text = if (lines.isEmpty()) "Журнал пока пуст." else lines.joinToString("\n")
        val tv = TextView(this).apply {
            this.text = text; textSize = 12.5f; setTextColor(TEXT); typeface = Typeface.MONOSPACE
            setTextIsSelectable(true); setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Журнал (новые сверху)")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Поделиться") { _, _ ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Озвучь — журнал")
                    .putExtra(Intent.EXTRA_TEXT, "Озвучь ${ver()}, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n\n$text"), "Отправить журнал"))
            }
            .setNeutralButton("Очистить") { _, _ -> Journal.clear(this); Toast.makeText(this, "Журнал очищен", Toast.LENGTH_SHORT).show() }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun askBattery() {
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (e: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }

    private fun granted() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        ?.contains(packageName) == true

    private fun plural(n: Int) = "$n " + when {
        n % 10 == 1 && n % 100 != 11 -> "источник"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "источника"
        else -> "источников"
    }

    private fun round(color: Int, r: Int): Drawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    /** Карточка-свечение, как фон иконки: фиолет → индиго */
    private fun glow(): Drawable = GradientDrawable(GradientDrawable.Orientation.TR_BL,
        intArrayOf(Color.parseColor("#8E6BF5"), Color.parseColor("#3B3393"), Color.parseColor("#1D2160"))
    ).apply { cornerRadius = dp(24).toFloat() }

    private fun card(bg: Drawable = round(SURFACE, 22), fill: LinearLayout.() -> Unit) {
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            setPadding(dp(16), dp(14), dp(16), dp(14))
            fill()
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }

    private fun h1(t: String) = TextView(this).apply {
        text = t; textSize = 28f; setTextColor(TEXT); typeface = Typeface.DEFAULT_BOLD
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
        text = t; isAllCaps = false; textSize = 16f; setTextColor(ON_LIME); typeface = Typeface.DEFAULT_BOLD
        background = round(LIME, 18); minHeight = dp(52); stateListAnimator = null
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }

    private fun secondary(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(LAVENDER)
        background = round(SURFACE2, 18); minHeight = dp(48); stateListAnimator = null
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
                    intArrayOf(LIME, Color.parseColor("#8A8BB3")))
                trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(PURPLE, Color.parseColor("#3A3B6B")))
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
                    minHeight = dp(48); buttonTintList = ColorStateList.valueOf(LIME)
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
