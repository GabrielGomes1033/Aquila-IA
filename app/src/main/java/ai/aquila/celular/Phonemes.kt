package ai.aquila.celular

import android.content.Context
import java.io.File
import java.io.IOException

/** Texto já por extenso para os símbolos de som que a voz da AQUILA entende. Usa o espeak-ng, dentro do celular. */
object Phonemes {
    private const val DATA = "espeak-1.52.0"
    private val FILES = listOf("phondata", "phonindex", "phontab", "intonations", "pt_dict", "lang/roa/pt-BR")
    private val MARKS = Regex("\\s*[;:,.!?—…][;:,.!?—…\\s]*")
    private val LANGUAGE = Regex("\\((?:\\^?[a-z0-9-]){2,12}\\^?\\)")
    private var started = false

    private external fun start(folder: String): Boolean
    private external fun ipa(text: ByteArray): ByteArray?

    @Synchronized fun of(context: Context, text: String): String {
        prepare(context)
        val out = StringBuilder()
        var from = 0
        fun words(until: Int) {
            val part = text.substring(from, until).trim()
            if (part.isNotEmpty()) out.append(symbols(ipa(alone(part).toByteArray())?.decodeToString().orEmpty()))
        }
        for (mark in MARKS.findAll(text)) {
            words(mark.range.first)
            if (out.isNotEmpty()) out.append(strongest(mark.value)).append(' ')
            from = mark.range.last + 1
        }
        words(text.length)
        return out.toString().trim()
    }

    /** Sozinhas entre pontos, estas palavras seriam lidas como letras: "Sim, é." */
    private fun alone(part: String) = when (part) { "é", "É" -> "éh"; "e", "E" -> "i"; else -> part }

    private fun strongest(marks: String) = "?!….;:—,".first { it in marks }

    /** A voz foi treinada com um símbolo só para cada par. */
    fun symbols(ipa: String): String {
        var s = ipa.replace(LANGUAGE, "")
        for ((from, to) in PAIRS) s = s.replace(from, to)
        return s.filter { it in VOCABULARY }.replace(Regex("\\s+"), " ").trim()
    }

    private fun prepare(context: Context) {
        if (started) return
        val folder = File(context.noBackupFilesDir, DATA)
        val done = File(folder, "ok")
        if (!done.exists()) {
            for (name in FILES) {
                val file = File(folder, name)
                file.parentFile!!.mkdirs()
                context.assets.open("espeak/$name").use { input -> file.outputStream().use(input::copyTo) }
            }
            done.createNewFile()
        }
        System.loadLibrary("aquila-fonemas")
        if (!start(folder.path)) { done.delete(); throw IOException("espeak") }
        started = true
    }

    private val PAIRS = listOf(
        "a^ɪ" to "I", "a^ʊ" to "W", "d^z" to "ʣ", "d^ʒ" to "ʤ", "e^ɪ" to "A", "o^ʊ" to "O", "s^s" to "S", "t^s" to "ʦ", "t^ʃ" to "ʧ",
        "ɔ^ɪ" to "Y", "ə^ʊ" to "Q", "^" to "", "-" to "", "g" to "ɡ",
    )

    /** Símbolo e número, como em config.json do Canora Portuguese. */
    val VOCABULARY: Map<Char, Long> = mapOf(
        ';' to 1, ':' to 2, ',' to 3, '.' to 4, '!' to 5, '?' to 6, '—' to 9, '…' to 10, '"' to 11, '(' to 12, ')' to 13, '“' to 14,
        '”' to 15, ' ' to 16, '\u0303' to 17, 'ʣ' to 18, 'ʥ' to 19, 'ʦ' to 20, 'ʨ' to 21, 'ᵝ' to 22, 'ꭧ' to 23, 'A' to 24, 'I' to 25, 'O' to 31,
        'Q' to 33, 'S' to 35, 'T' to 36, 'W' to 39, 'Y' to 41, 'ᵊ' to 42, 'a' to 43, 'b' to 44, 'c' to 45, 'd' to 46, 'e' to 47, 'f' to 48,
        'h' to 50, 'i' to 51, 'j' to 52, 'k' to 53, 'l' to 54, 'm' to 55, 'n' to 56, 'o' to 57, 'p' to 58, 'q' to 59, 'r' to 60, 's' to 61,
        't' to 62, 'u' to 63, 'v' to 64, 'w' to 65, 'x' to 66, 'y' to 67, 'z' to 68, 'ɑ' to 69, 'ɐ' to 70, 'ɒ' to 71, 'æ' to 72, 'β' to 75,
        'ɔ' to 76, 'ɕ' to 77, 'ç' to 78, 'ɖ' to 80, 'ð' to 81, 'ʤ' to 82, 'ə' to 83, 'ɚ' to 85, 'ɛ' to 86, 'ɜ' to 87, 'ɟ' to 90, 'ɡ' to 92,
        'ɥ' to 99, 'ɨ' to 101, 'ɪ' to 102, 'ʝ' to 103, 'ɯ' to 110, 'ɰ' to 111, 'ŋ' to 112, 'ɳ' to 113, 'ɲ' to 114, 'ɴ' to 115, 'ø' to 116, 'ɸ' to 118,
        'θ' to 119, 'œ' to 120, 'ɹ' to 123, 'ɾ' to 125, 'ɻ' to 126, 'ʁ' to 128, 'ɽ' to 129, 'ʂ' to 130, 'ʃ' to 131, 'ʈ' to 132, 'ʧ' to 133, 'ʊ' to 135,
        'ʋ' to 136, 'ʌ' to 138, 'ɣ' to 139, 'ɤ' to 140, 'χ' to 142, 'ʎ' to 143, 'ʒ' to 147, 'ʔ' to 148, 'ˈ' to 156, 'ˌ' to 157, 'ː' to 158, 'ʰ' to 162,
        'ʲ' to 164, '↓' to 169, '→' to 171, '↗' to 172, '↘' to 173, 'ᵻ' to 177,
    )
}
