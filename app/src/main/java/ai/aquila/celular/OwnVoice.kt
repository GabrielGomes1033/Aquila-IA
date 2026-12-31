package ai.aquila.celular

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A voz da AQUILA, gerada dentro do celular: modelo Canora Portuguese (Apache-2.0), voz Beatriz com a expressão reforçada.
 * O arquivo do modelo vem dentro do aplicativo. Faz um pedaço enquanto toca o anterior. O modelo é um só para todas as telas.
 */
object OwnVoice {
    private const val RATE = 24000
    /** Ritmo escolhido para a AQUILA; os ajustes da pessoa multiplicam este. */
    private const val PACE = 1.32f
    private const val STYLE = 256
    private const val ROWS = 510
    private const val PAUSE = RATE / 8
    private const val IDLE_MINUTES = 5L
    private const val TAG = "AquilaVoz"
    /** Posto pelo scripts/compilar.sh: grande demais para o Git. */
    private const val MODEL = "voz.onnx"

    private val main = Handler(Looper.getMainLooper())
    private val maker = Executors.newSingleThreadScheduledExecutor()
    private val player = Executors.newSingleThreadExecutor()
    /** Cada fala tem um número; mudar o número cancela a anterior. */
    private val turn = AtomicInteger()
    @Volatile private var running: OrtSession.RunOptions? = null
    // daqui para baixo, só na linha do maker
    private var session: OrtSession? = null
    private var styles: FloatArray? = null
    private var lastUse = 0L

    @Volatile private var here: Boolean? = null

    /** Falso num aplicativo compilado sem o arquivo da voz. */
    fun isHere(context: Context) = here ?: (context.assets.list("").orEmpty().contains(MODEL)).also { here = it }

    /** Carrega o modelo antes da hora, para a resposta começar mais rápido. */
    fun prepare(context: Context) {
        val app = context.applicationContext
        maker.execute {
            try { load(app) } catch (e: Exception) { Log.w(TAG, "não carregou", e) } catch (e: LinkageError) { Log.w(TAG, "não carregou", e) }
            // a pessoa pode desistir de falar: sem isto o modelo ficaria na memória
            maker.schedule(::unloadIfIdle, IDLE_MINUTES, TimeUnit.MINUTES)
        }
    }

    /** [onStart] avisa que o som vai sair. [onEnd] recebe null quando tudo foi falado, ou o que faltou falar se algo deu errado. Cancelada, não chama. */
    fun speak(context: Context, text: String, speed: Float, pitch: Float, onStart: () -> Unit, onEnd: (String?) -> Unit) {
        val app = context.applicationContext
        stop()
        val mine = turn.get()
        maker.execute {
            if (mine != turn.get()) return@execute
            val begin = System.nanoTime()
            var spent = 0L
            var samples = 0L
            val sounds = ArrayBlockingQueue<FloatArray>(3)
            var missing: String? = null
            var pieces = listOf(text)
            var done = 0
            var started = false
            fun send(sound: FloatArray) { do { if (sounds.offer(sound, 200, TimeUnit.MILLISECONDS)) return } while (mine == turn.get()) }
            try {
                pieces = Spoken.pieces(text)
                load(app)
                val shelf = Shelf()
                while (done < pieces.size && mine == turn.get()) {
                    val from = System.nanoTime()
                    val sound = make(app, pieces[done], (PACE * speed / pitch).coerceIn(0.6f, 2f))
                    spent += System.nanoTime() - from
                    samples += sound.size
                    // conta que deu errado viraria silêncio: melhor a voz do Android
                    check(sound.none(Float::isNaN)) { "som vazio" }
                    if (done == 0) Log.i(TAG, "primeiro som em ${(System.nanoTime() - begin) / 1_000_000} ms")
                    if (sound.isNotEmpty()) {
                        shelf.apply(sound)
                        if (!started) { started = true; main.post { if (mine == turn.get()) onStart() }; player.execute { play(mine, sounds, (RATE * pitch).toInt(), onEnd) } }
                        send(sound)
                    }
                    done++
                }
            } catch (e: Exception) {
                if (mine == turn.get()) { Log.w(TAG, "falhou", e); missing = rest(pieces, done, text) }
            } catch (e: LinkageError) {
                Log.w(TAG, "falhou", e); missing = rest(pieces, done, text)
            }
            // só medidas: o texto falado nunca vai para o registro
            if (samples > 0) Log.i(TAG, "$done trechos, %.2f s de cálculo por segundo de fala".format(spent / 1e9 / (samples / RATE.toDouble())))
            lastUse = System.nanoTime()
            maker.schedule(::unloadIfIdle, IDLE_MINUTES, TimeUnit.MINUTES)
            if (started) { failed = missing; send(END) }
            else main.post { if (mine == turn.get()) onEnd(missing) }
        }
    }

    /** O que falta falar, lido pelo player quando recebe [END]. */
    @Volatile private var failed: String? = null
    private val END = FloatArray(0)

    private fun rest(pieces: List<String>, done: Int, text: String) = if (done == 0) text else pieces.drop(done).joinToString(" ").ifEmpty { null }

    fun stop() {
        turn.incrementAndGet()
        try { running?.setTerminate(true) } catch (_: OrtException) { } catch (_: IllegalStateException) { }
    }

    /** Devolve a memória do modelo ao Android. */
    fun release() = maker.execute(::unload)

    private fun unloadIfIdle() { if (System.nanoTime() - lastUse >= TimeUnit.MINUTES.toNanos(IDLE_MINUTES) - 1_000_000_000) unload() }

    private fun unload() { session?.close(); session = null }

    private fun load(context: Context) {
        lastUse = System.nanoTime()
        if (styles == null) styles = context.assets.open("voz.bin").use { it.readBytes() }.let { bytes ->
            FloatArray(ROWS * STYLE).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
        }
        if (session == null) session = OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads((Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4))
            // sem isto os núcleos ficam girando entre um pedaço e outro, gastando bateria
            options.addConfigEntry("session.intra_op.allow_spinning", "0")
            OrtEnvironment.getEnvironment().let { env ->
                // lido direto do aplicativo instalado, sem gastar espaço com uma cópia
                val bytes = context.assets.openFd(MODEL).use { asset ->
                    FileInputStream(asset.fileDescriptor).channel.use { it.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length) }
                }
                env.createSession(bytes, options)
            }
        }
    }

    private fun make(context: Context, piece: String, speed: Float): FloatArray {
        val symbols = Phonemes.of(context, piece).take(ROWS - 2)
        if (symbols.isEmpty()) return END
        val env = OrtEnvironment.getEnvironment()
        val ids = LongArray(symbols.length + 2)
        symbols.forEachIndexed { i, c -> ids[i + 1] = Phonemes.VOCABULARY.getValue(c) }
        OrtSession.RunOptions().use { options ->
            running = options
            try {
                OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { tokens ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(styles!!, (symbols.length - 1) * STYLE, STYLE).slice(), longArrayOf(1, STYLE.toLong())).use { style ->
                        OnnxTensor.createTensor(env, floatArrayOf(speed)).use { pace ->
                            session!!.run(mapOf("input_ids" to tokens, "style" to style, "speed" to pace), options).use { result ->
                                val audio = (result[0] as OnnxTensor).floatBuffer
                                return FloatArray(audio.remaining() + PAUSE).also { audio.get(it, 0, audio.remaining()) }
                            }
                        }
                    }
                }
            } finally { running = null }
        }
    }

    private fun play(mine: Int, sounds: ArrayBlockingQueue<FloatArray>, rate: Int, onEnd: (String?) -> Unit) {
        var broken = false
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), rate / 5 * 2))
                .build()
        } catch (e: UnsupportedOperationException) { Log.w(TAG, "sem saída de som", e); null }
        var written = 0
        var waited = 0L
        try {
            track?.play()
            while (mine == turn.get()) {
                val from = System.nanoTime()
                // o som entregue e ainda não tocado cobre parte da espera
                val covered = if (track == null) 0L else (written - track.playbackHeadPosition) * 1_000_000_000L / rate
                val sound = waitFor(mine, sounds) ?: break
                if (written > 0) waited += (System.nanoTime() - from - covered).coerceAtLeast(0)
                if (sound.isEmpty()) break
                val pcm = ShortArray(sound.size) { (sound[it].coerceIn(-0.98f, 0.98f) * 32767).toInt().toShort() }
                var at = 0
                while (track != null && at < pcm.size && mine == turn.get()) {
                    val n = track.write(pcm, at, minOf(rate / 10, pcm.size - at))
                    if (n <= 0) { broken = true; break }
                    at += n
                }
                written += at
                if (broken) break
            }
            if (track != null && mine == turn.get()) {
                // o contador zera no stop, que ainda toca o que já foi entregue
                val until = System.nanoTime() + (written - track.playbackHeadPosition).coerceIn(0, rate) * 1_000_000_000L / rate
                track.stop()
                while (mine == turn.get() && System.nanoTime() < until) Thread.sleep(20)
                if (waited > 0) Log.i(TAG, "silêncio entre trechos: ${waited / 1_000_000} ms")
            } else track?.apply { pause(); flush() }
        } catch (e: IllegalStateException) { Log.w(TAG, "som interrompido", e) }
        track?.release()
        main.post { if (mine == turn.get()) onEnd(failed.also { failed = null }) }
    }

    private fun waitFor(mine: Int, sounds: ArrayBlockingQueue<FloatArray>): FloatArray? {
        while (mine == turn.get()) sounds.poll(200, TimeUnit.MILLISECONDS)?.let { return it }
        return null
    }

    /** Um pouco mais de brilho: 2 dB acima de 2,8 kHz. */
    class Shelf(db: Double = 2.0, hertz: Double = 2800.0) {
        private val c: DoubleArray
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0

        init {
            val a = 10.0.pow(db / 40)
            val w = 2 * PI * hertz / RATE
            val alpha = sin(w) / 2 * sqrt(2.0)
            val k = 2 * sqrt(a) * alpha
            val a0 = (a + 1) - (a - 1) * cos(w) + k
            c = doubleArrayOf(
                a * ((a + 1) + (a - 1) * cos(w) + k) / a0, -2 * a * ((a - 1) + (a + 1) * cos(w)) / a0, a * ((a + 1) + (a - 1) * cos(w) - k) / a0,
                2 * ((a - 1) - (a + 1) * cos(w)) / a0, ((a + 1) - (a - 1) * cos(w) - k) / a0,
            )
        }

        fun apply(sound: FloatArray) {
            for (i in sound.indices) {
                val x = sound[i].toDouble()
                val y = c[0] * x + c[1] * x1 + c[2] * x2 - c[3] * y1 - c[4] * y2
                x2 = x1; x1 = x; y2 = y1; y1 = y
                sound[i] = y.toFloat()
            }
        }
    }
}
