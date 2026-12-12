// Не забыть (c) Ник Сланченко · slanchenko.art
package ru.piletsky.calendarvoice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.io.File
import java.util.Locale

/**
 * Очередь фраз: синтез в файл -> проигрывание через MediaPlayer.
 * Так можно выбрать устройство (динамик / наушники) и взять аудиофокус,
 * чтобы видео встало на паузу или приглушилось.
 */
class Speaker(private val ctx: Context) : TextToSpeech.OnInitListener {

    private val main = Handler(Looper.getMainLooper())
    private val am = ctx.getSystemService(AudioManager::class.java)
    private var engine: String? = Prefs.engine(ctx)
    private var tts = make()
    var ready = false
        private set
    private var busy = false
    private val queue = ArrayDeque<String>()
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var retries = 0

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) { Journal.log(ctx, "Синтезатор не запустился (код $status, ${engine ?: "по умолчанию"})"); return }
        Journal.log(ctx, "Синтезатор готов: ${engine ?: tts.defaultEngine}")
        tts.language = Locale("ru", "RU")
        applyVoice()
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { play(File(id ?: return@post)) } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { Journal.log(ctx, "Ошибка синтеза речи"); main.post { finish(id?.let { File(it) }) } }
        })
        ready = true
        main.post { next() }
    }

    private fun make() = engine?.let { TextToSpeech(ctx, this, it) } ?: TextToSpeech(ctx, this)

    /** Если в настройках сменили синтезатор — перезапускаем движок */
    fun checkEngine() {
        val want = Prefs.engine(ctx)
        if (want == engine) return
        engine = want
        ready = false
        tts.shutdown()
        tts = make()
    }

    /** Установленные синтезаторы речи (Google, Samsung, SherpaTTS, RHVoice…) */
    fun engines(): List<TextToSpeech.EngineInfo> = tts.engines
    fun currentEngine(): String? = engine ?: tts.defaultEngine

    fun say(text: String) = main.post { checkEngine(); queue.addLast(text); next() }

    private fun next() {
        if (!ready || busy || queue.isEmpty()) return

        // «Только наушники», а их нет — молчим
        if (Prefs.output(ctx) == Prefs.OUT_HEADPHONES && headphones() == null) {
            Journal.log(ctx, "Молчу: выбрано «только наушники», а их нет")
            queue.clear(); abandonFocus(); return
        }
        // Фокус не дали (идёт звонок) — пробуем снова через 15 с, до 10 минут
        if (focus == null && !requestFocus()) {
            if (retries == 0) Journal.log(ctx, "Звук занят (звонок/другое приложение) — жду")
            if (++retries > 40) { Journal.log(ctx, "Звук был занят 10 минут — фраза пропущена"); queue.clear(); retries = 0; return }
            main.postDelayed({ next() }, 15_000)
            return
        }
        retries = 0
        busy = true
        applyVoice()
        val file = File(ctx.cacheDir, "say_${System.nanoTime()}.wav")
        val r = tts.synthesizeToFile(queue.removeFirst(), Bundle(), file, file.absolutePath)
        if (r != TextToSpeech.SUCCESS) { Journal.log(ctx, "Синтезатор отказал (код $r)"); finish(file) }
    }

    private fun play(file: File) {
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(attrs)
            mp.setDataSource(file.absolutePath)
            when (Prefs.output(ctx)) {
                Prefs.OUT_SPEAKER -> device(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)?.let { mp.setPreferredDevice(it) }
                Prefs.OUT_HEADPHONES -> headphones()?.let { mp.setPreferredDevice(it) }
            }
            mp.setOnCompletionListener { finish(file) }
            mp.setOnErrorListener { _, w, x -> Journal.log(ctx, "Ошибка плеера $w/$x"); finish(file); true }
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: Exception) {
            Journal.log(ctx, "Не удалось воспроизвести: ${e.javaClass.simpleName}")
            finish(file)
        }
    }

    private fun finish(file: File?) {
        player?.release(); player = null
        file?.delete()
        busy = false
        if (queue.isEmpty()) abandonFocus() else main.postDelayed({ next() }, 400)
    }

    private fun requestFocus(): Boolean {
        val gain = if (Prefs.duck(ctx)) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                   else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        val req = AudioFocusRequest.Builder(gain)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { }
            .build()
        return if (am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            focus = req; true
        } else false
    }

    private fun abandonFocus() {
        focus?.let { am.abandonAudioFocusRequest(it) }
        focus = null
    }

    /** Голос и скорость из настроек */
    private fun applyVoice() {
        Prefs.voice(ctx)?.let { name -> tts.voices?.firstOrNull { it.name == name }?.let { tts.voice = it } }
        tts.setSpeechRate(Prefs.rate(ctx))
    }

    /** Русские голоса: сначала офлайн и лучшего качества */
    fun ruVoices(): List<Voice> = (tts.voices ?: emptySet())
        .filter { it.locale.language == "ru" }
        .sortedWith(compareBy<Voice> { it.isNetworkConnectionRequired }.thenByDescending { it.quality }.thenBy { it.name })

    private fun outputs() = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    private fun device(type: Int) = outputs().firstOrNull { it.type == type }
    fun headphones(): AudioDeviceInfo? = outputs().firstOrNull { it.type in HEADPHONES }

    fun release() {
        main.removeCallbacksAndMessages(null)
        player?.release(); player = null
        abandonFocus()
        tts.shutdown()
    }

    companion object {
        private val HEADPHONES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            26 // TYPE_BLE_HEADSET (Android 12+)
        )
    }
}
