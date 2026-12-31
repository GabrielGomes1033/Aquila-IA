package ai.aquila.celular

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/** Reconhecimento do Android, e fala com a voz da AQUILA ([OwnVoice]) ou a do Android. Com [localOnly], só o que funciona dentro do celular. */
class Voice(private val context: Context, private val events: Events, private val style: () -> Style? = { null }, private val prefs: Prefs? = null,
    private val localOnly: () -> Boolean = { false }) {
    interface Events {
        fun onPartial(text: String)
        fun onHeard(text: String)
        /** Silêncio ou erro; [message] é null quando não há nada a dizer. */
        fun onListenEnd(message: String?)
        fun onSpeakEnd()
    }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var ready = false
    /** Este celular não tem motor de fala, ou ele não abriu. */
    private var broken = false
    private var queued: Pair<String, Lang>? = null
    private val tts: TextToSpeech = TextToSpeech(context) { status -> main.post { onTtsReady(status) } }
    var listening = false
        private set

    // enquanto ela fala, o Android baixa a música dos outros aplicativos, e devolve o volume no fim
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val quiet = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(sound).setOnAudioFocusChangeListener { }.build()
    private var lowered = false

    private fun lowerMusic() { if (!lowered) { lowered = true; audio.requestAudioFocus(quiet) } }
    private fun restoreMusic() { if (lowered) { lowered = false; audio.abandonAudioFocusRequest(quiet) } }
    private fun ended() { androidSpeaking = false; restoreMusic(); events.onSpeakEnd() }

    fun listen(lang: Lang) {
        stopSpeaking()
        // carrega enquanto a pessoa fala
        if (usesOwn(lang)) OwnVoice.prepare(context)
        val local = localOnly()
        if (local && !(Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))) {
            events.onListenEnd(context.getString(R.string.voice_no_local))
            return
        }
        if (!local && !SpeechRecognizer.isRecognitionAvailable(context)) {
            events.onListenEnd(context.getString(R.string.voice_none))
            return
        }
        release()
        listening = true
        recognizer = (if (local && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)).apply {
            setRecognitionListener(Listener())
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Brain.locale(lang).toLanguageTag())
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
            )
        }
    }

    /** Encerra a escuta e descarta o que foi dito. */
    fun cancelListening() {
        listening = false
        release()
    }

    /** Só fala português, e a pessoa pode preferir a voz do Android. */
    private fun usesOwn(lang: Lang) = lang == Lang.PT && prefs?.ownVoice == true && OwnVoice.isHere(context)

    fun speak(text: String, lang: Lang) {
        if (!usesOwn(lang)) return speakWithAndroid(text, lang)
        stopSpeaking()
        val pace = when (style()?.pace) { Pace.CALM -> 0.9f; Pace.FAST -> 1.1f; else -> 1f }
        ownSpeaking = true
        OwnVoice.speak(context, Talker.spoken(text), prefs!!.voiceSpeed * pace, prefs.voicePitch, ::lowerMusic) { missing ->
            ownSpeaking = false
            // se algo falhar, a voz do Android termina a frase
            if (missing == null) ended() else speakWithAndroid(missing, lang)
        }
    }

    private var ownSpeaking = false
    private var androidSpeaking = false

    private fun speakWithAndroid(text: String, lang: Lang) {
        if (broken) { ended(); return }
        if (!ready) { queued = text to lang; return }
        val style = style() ?: Style()
        tts.setSpeechRate((prefs?.voiceSpeed ?: 1f) * when (style.pace) { Pace.CALM -> 0.88f; Pace.NORMAL -> 1f; Pace.FAST -> 1.18f })
        tts.setPitch((prefs?.voicePitch ?: 1f) * when (style.tone) { Tone.CASUAL -> 1.05f; Tone.NEUTRAL -> 1f; Tone.FORMAL -> 0.96f })
        val result = tts.setLanguage(Brain.locale(lang))
        prefs?.voiceName(lang)?.let { name -> installed(lang).find { it.name == name }?.let { tts.voice = it } }
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED ||
            (localOnly() && !useLocalVoice(lang)) ||
            tts.speak(Talker.spoken(text), TextToSpeech.QUEUE_FLUSH, null, "reply") != TextToSpeech.SUCCESS
        ) ended() else androidSpeaking = true
    }

    private fun installed(lang: Lang) = tts.voices.orEmpty().filter {
        it.locale.language == Brain.locale(lang).language && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features &&
            !(localOnly() && it.isNetworkConnectionRequired)
    }

    /** Nomes das vozes que o celular tem para o idioma, as do país primeiro. Vazio enquanto a fala não está pronta. */
    fun voices(lang: Lang): List<String> =
        if (!ready) emptyList()
        else installed(lang).sortedWith(compareBy({ it.locale.country != Brain.locale(lang).country }, { it.name })).map { it.name }

    /** Algumas vozes do Android são geradas num servidor. */
    private fun useLocalVoice(lang: Lang): Boolean {
        val current = tts.voice ?: return false
        if (!current.isNetworkConnectionRequired) return true
        val locale = Brain.locale(lang)
        val voice = tts.voices.orEmpty().filter {
            !it.isNetworkConnectionRequired && it.locale.language == locale.language && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
        }.maxByOrNull { (if (it.locale.country == locale.country) 1000 else 0) + it.quality } ?: return false
        return tts.setVoice(voice) == TextToSpeech.SUCCESS
    }

    fun stopSpeaking() {
        queued = null
        // o motor é de todas as telas: só para a fala que começou aqui
        if (ownSpeaking) { ownSpeaking = false; OwnVoice.stop() }
        if (ready) tts.stop()
        androidSpeaking = false
        restoreMusic()
    }

    fun close() {
        cancelListening()
        stopSpeaking()
        tts.shutdown()
    }

    private fun onTtsReady(status: Int) {
        val waiting = queued
        queued = null
        if (status != TextToSpeech.SUCCESS) { broken = true; if (waiting != null) ended(); return }
        ready = true
        tts.setAudioAttributes(sound)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { main.post { if (androidSpeaking) lowerMusic() } }
            override fun onDone(id: String?) { main.post(::ended) }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { main.post(::ended) }
        })
        waiting?.let { speak(it.first, it.second) }
    }

    private fun release() {
        recognizer?.destroy()
        recognizer = null
    }

    private inner class Listener : RecognitionListener {
        private fun first(results: Bundle?) =
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()

        override fun onPartialResults(results: Bundle?) { if (listening) first(results).takeIf { it.isNotEmpty() }?.let(events::onPartial) }

        override fun onResults(results: Bundle?) {
            if (!listening) return
            listening = false
            val text = first(results)
            if (text.isEmpty()) events.onListenEnd(null) else events.onHeard(text)
        }

        override fun onError(error: Int) {
            if (!listening) return
            listening = false
            events.onListenEnd(when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> context.getString(R.string.voice_silence)
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    context.getString(R.string.voice_network)
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    context.getString(R.string.voice_language)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> context.getString(R.string.voice_permission)
                SpeechRecognizer.ERROR_AUDIO -> context.getString(R.string.voice_busy)
                else -> context.getString(R.string.voice_failed, error)
            })
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rms: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(type: Int, params: Bundle?) = Unit
    }
}
