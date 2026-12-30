package ai.aquila.celular

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/** Reconhecimento e fala do próprio Android. Com [localOnly], só o que funciona dentro do celular. */
class Voice(private val context: Context, private val events: Events, private val style: () -> Style? = { null }, private val localOnly: () -> Boolean = { false }) {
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
    private var queued: Pair<String, Lang>? = null
    private val tts: TextToSpeech = TextToSpeech(context) { status -> main.post { onTtsReady(status) } }
    var listening = false
        private set

    fun listen(lang: Lang) {
        stopSpeaking()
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

    fun speak(text: String, lang: Lang) {
        if (!ready) { queued = text to lang; return }
        val style = style() ?: Style()
        tts.setSpeechRate(when (style.pace) { Pace.CALM -> 0.88f; Pace.NORMAL -> 1f; Pace.FAST -> 1.18f })
        tts.setPitch(when (style.tone) { Tone.CASUAL -> 1.05f; Tone.NEUTRAL -> 1f; Tone.FORMAL -> 0.96f })
        val result = tts.setLanguage(Brain.locale(lang))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED ||
            (localOnly() && !useLocalVoice(lang)) ||
            tts.speak(Talker.spoken(text), TextToSpeech.QUEUE_FLUSH, null, "reply") != TextToSpeech.SUCCESS
        ) events.onSpeakEnd()
    }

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
        if (ready) tts.stop()
    }

    fun close() {
        cancelListening()
        tts.shutdown()
    }

    private fun onTtsReady(status: Int) {
        val waiting = queued
        queued = null
        if (status != TextToSpeech.SUCCESS) { if (waiting != null) events.onSpeakEnd(); return }
        ready = true
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { main.post { events.onSpeakEnd() } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { main.post { events.onSpeakEnd() } }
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
