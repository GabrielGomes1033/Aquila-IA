package ai.aquila.celular

import java.time.DateTimeException
import java.time.LocalDate

/** Escreve por extenso o que a voz da AQUILA leria errado: números, datas, valores, siglas e nomes. Só em português. */
object Spoken {
    // \w não aceita acentos em todos os aparelhos
    private const val W = "[\\p{L}\\p{N}_]"
    private const val INT = "(?:\\d{1,3}(?:\\.\\d{3})+|\\d+)"
    private const val NUMBER = "$INT(?:,\\d+)?"

    private val UNITS = "zero um dois três quatro cinco seis sete oito nove dez onze doze treze catorze quinze dezesseis dezessete dezoito dezenove".split(" ")
    private val TENS = ". . vinte trinta quarenta cinquenta sessenta setenta oitenta noventa".split(" ")
    private val HUNDREDS = ". cento duzentos trezentos quatrocentos quinhentos seiscentos setecentos oitocentos novecentos".split(" ")
    private val SCALES = listOf("" to "", "mil" to "mil", "milhão" to "milhões", "bilhão" to "bilhões", "trilhão" to "trilhões")
    private val ORDINAL_UNITS = ". primeiro segundo terceiro quarto quinto sexto sétimo oitavo nono".split(" ")
    private val ORDINAL_TENS = ". décimo vigésimo trigésimo quadragésimo quinquagésimo sexagésimo septuagésimo octogésimo nonagésimo".split(" ")
    private val MONTHS = ". janeiro fevereiro março abril maio junho julho agosto setembro outubro novembro dezembro".split(" ")
    // com acento, "í" e "ú" sozinhos seriam lidos "i agudo" e "u agudo"
    private val LETTERS = ('A'..'Z').zip("á bê cê dê éh éfe gê agá i jota cá éle ême êne ó pê quê érre ésse tê u vê dáblio xis ípsilon zê".split(" ")).toMap()
    private val AS_WORD = ("ONU SUS PIX CEP ONG SAC FAQ MEI RAM ROM SIM NÃO UMA DOS DAS QUE POR COM SEM SEU SUA MAS NOS NAS UM DE DA DO EM NO NA OU SE AO OS AS EU LER VER " +
        "DIA FIM SOM LUZ").split(" ").toSet()
    private val SPELLED = setOf("IBGE", "INSS", "HTTP", "HTTPS", "HTML", "IPVA", "ICMS", "IPTU")
    private val CURRENCIES = mapOf("R$" to ("real" to "reais"), "US$" to ("dólar" to "dólares"), "€" to ("euro" to "euros"))
    private val MEASURES = mapOf(
        "km/h" to ("quilômetro por hora" to "quilômetros por hora"), "km" to ("quilômetro" to "quilômetros"), "cm" to ("centímetro" to "centímetros"),
        "mm" to ("milímetro" to "milímetros"), "m" to ("metro" to "metros"), "kg" to ("quilo" to "quilos"), "g" to ("grama" to "gramas"),
        "ml" to ("mililitro" to "mililitros"), "KB" to ("quilobaite" to "quilobaites"), "MB" to ("megabaite" to "megabaites"),
        "GB" to ("gigabaite" to "gigabaites"), "TB" to ("terabaite" to "terabaites"), "min" to ("minuto" to "minutos"),
        "km²" to ("quilômetro quadrado" to "quilômetros quadrados"), "m²" to ("metro quadrado" to "metros quadrados"),
        "°C" to ("grau" to "graus"), "ºC" to ("grau" to "graus"), "°" to ("grau" to "graus"),
    )
    private val ABBREVIATIONS = listOf(
        "Dr." to "doutor", "Dra." to "doutora", "Sr." to "senhor", "Sra." to "senhora", "Av." to "avenida", "séc." to "século", "etc." to "etcétera", "pág." to "página",
        "nº" to "número", "n.º" to "número",
    )
    private val NOT_FEMININE = ("dia problema sistema programa tema lema dilema poema cinema esquema teorema telefonema diagrama grama quilograma holograma sintoma diploma idioma aroma axioma genoma " +
        "clima drama trauma fantasma plasma mapa planeta cometa poeta atleta pirata sofá").split(" ").flatMap { listOf(it, it + "s") }.toSet() + "a da na para mas barra".split(" ")
    /** "jornalistas" pode ser dos dois; estas não. */
    private val ISTAS = "lista pista vista revista entrevista conquista".split(" ").flatMap { listOf(it, it + "s") }.toSet()
    private val FEMININE = "mulheres vezes noites partes tardes mães redes chaves fases opções".split(" ").toSet()
    /** Escrito como se fala. */
    private val NAMES = mapOf(
        "aquila" to "Áquila", "ok" to "oquei", "wi-fi" to "uái fái", "e-mail" to "imêiu", "e-mails" to "imêius", "timer" to "táimer", "app" to "épi", "apps" to "épis",
        "whatsapp" to "uátizápi", "youtube" to "iutúbi", "spotify" to "espótifai", "google" to "gúgou", "music" to "miúzic", "maps" to "mépis", "online" to "onláine",
        "offline" to "ofláine", "download" to "daunlôudi",
    )

    fun cardinal(number: Long, feminine: Boolean = false): String {
        if (number < 0) return "menos " + cardinal(-number, feminine)
        if (number == 0L) return "zero"
        if (number >= 1_000_000_000_000_000) return digits(number.toString())
        val groups = ArrayDeque<Pair<Int, String>>()
        var rest = number
        for ((i, scale) in SCALES.withIndex()) {
            val value = (rest % 1000).toInt()
            rest /= 1000
            if (value == 0) continue
            // milhão e bilhão são masculinos: "dois milhões de pessoas"
            val words = hundreds(value, feminine && i < 2)
            groups.addFirst(value to if (i == 1 && value == 1) "mil" else if (i == 0) words else "$words ${if (value == 1) scale.first else scale.second}")
        }
        return groups.withIndex().joinToString("") { (i, group) ->
            val (value, words) = group
            (if (i == 0) "" else if (i == groups.lastIndex && (value < 100 || value % 100 == 0)) " e " else " ") + words
        }
    }

    private fun hundreds(value: Int, feminine: Boolean): String {
        if (value == 100) return "cem"
        val parts = mutableListOf<String>()
        if (value >= 100) parts += HUNDREDS[value / 100].let { if (feminine && value >= 200) it.dropLast(2) + "as" else it }
        var rest = value % 100
        if (rest >= 20) { parts += TENS[rest / 10]; rest %= 10 }
        if (rest > 0) parts += if (feminine && rest == 1) "uma" else if (feminine && rest == 2) "duas" else UNITS[rest]
        return parts.joinToString(" e ")
    }

    private fun ordinal(number: Int, feminine: Boolean): String {
        if (number !in 1..99) return cardinal(number.toLong(), feminine)
        return listOfNotNull(ORDINAL_TENS[number / 10].takeIf { number >= 10 }, ORDINAL_UNITS[number % 10].takeIf { number % 10 > 0 })
            .joinToString(" ") { if (feminine) it.dropLast(1) + "a" else it }
    }

    private fun digits(text: String) = text.filter { it in '0'..'9' }.map { UNITS[it - '0'] }.joinToString(" ")

    /** Números longos demais viram zero dígitos perdidos: por isso o limite. */
    private fun whole(text: String): Long? = text.replace(".", "").toLongOrNull()

    private fun integer(text: String, feminine: Boolean = false) = whole(text)?.let { cardinal(it, feminine) } ?: digits(text)

    private fun decimal(text: String): String {
        val fraction = text.substringAfter(',', "")
        val words = integer(text.substringBefore(','))
        if (fraction.isEmpty()) return words
        return "$words vírgula " + if (fraction[0] == '0' || fraction.length > 2) digits(fraction) else cardinal(fraction.toLong())
    }

    private fun money(symbol: String, value: String, scale: String): String {
        val (one, many) = CURRENCIES.getValue(symbol)
        if (scale.isNotEmpty()) return "${decimal(value)} $scale ${if (scale == "mil") "" else "de "}$many"
        val fraction = value.substringAfter(',', "")
        val whole = whole(value.substringBefore(','))
        if (fraction.length > 2 || whole == null) return "${decimal(value)} $many"
        val small = fraction.padEnd(2, '0').toInt()
        return listOfNotNull(
            (cardinal(whole) + (if (whole >= 1_000_000 && whole % 1_000_000 == 0L) " de " else " ") + if (whole == 1L) one else many).takeIf { whole > 0 || small == 0 },
            "${cardinal(small.toLong())} ${if (small == 1) "centavo" else "centavos"}".takeIf { small > 0 },
        ).joinToString(" e ")
    }

    private fun date(day: String, month: String, year: String?, original: String): String {
        try { LocalDate.of(year?.toInt() ?: 2000, month.toInt(), day.toInt()) } catch (_: DateTimeException) { return original }
        return (if (day.toInt() == 1) "primeiro" else cardinal(day.toLong())) + " de ${MONTHS[month.toInt()]}" + if (year == null) "" else " de ${cardinal(year.toLong())}"
    }

    private fun time(hour: String, minute: String): String {
        val words = cardinal(hour.toLong(), true)
        return if (minute.isEmpty() || minute.toInt() == 0) "$words ${if (hour.toInt() < 2) "hora" else "horas"}" else "$words e ${cardinal(minute.toLong())}"
    }

    private fun acronym(word: String): String = when {
        word in AS_WORD -> if (word == "ONU") "Onú" else word.lowercase()
        word in SPELLED || word.length <= 3 || word.none { it in "AEIOUÁÉÍÓÚÂÊÔÃÕ" } -> word.map { LETTERS[it] ?: it.toString() }.joinToString(" ")
        else -> word.lowercase()
    }

    private fun follows(next: String) = next.trim().lowercase().let { it in FEMININE || (it !in NOT_FEMININE && (it in ISTAS || !Regex("istas?$").containsMatchIn(it)) && Regex("(?:a|as|ções|dades?)$").containsMatchIn(it)) }

    private class Rule(pattern: String, private val change: (List<String>) -> String) {
        private val regex = Regex(pattern)
        fun apply(text: String) = regex.replace(text) { change(it.groupValues) }
    }

    private fun options(words: Collection<String>) = words.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

    private val ROMANS = (1..39).associateBy { n -> "X".repeat(n / 10) + listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX")[n % 10] }
    /** Com um algarismo só ("Dom Pedro I"), vale apenas para nomes de reis e papas: "Malcolm X" fica como está. */
    private val RULERS = ("Pedro João Luís Luiz Henrique Carlos Jorge Elizabeth Elisabeth Isabel Maria Paulo Bento Pio Leão Nicolau Guilherme Filipe Felipe Afonso Napoleão Ricardo Eduardo Francisco " +
        "Frederico Catarina Alexandre Manuel Sancho Dinis José Fernando Umberto Ramsés Xerxes Dario Leopoldo Otto Gregório Inocêncio Clemente Urbano Júlio Constantino Teodósio Ivan Mundial").split(" ").toSet()
    private val FEMININE_NAMES = setOf("Elizabeth", "Elisabeth", "Isabel", "Mundial")

    /** Até dez, "segundo"; depois, "catorze". */
    private fun roman(number: Int, feminine: Boolean = false) = if (number <= 10) ordinal(number, feminine) else cardinal(number.toLong())

    private fun afterName(name: String, digits: String): String? {
        val number = ROMANS[digits] ?: return null
        return when {
            digits.length == 1 && name !in RULERS -> null
            // uma sigla, como "UTI II"
            name.length <= 4 && name == name.uppercase() -> cardinal(number.toLong())
            else -> roman(number, name in FEMININE_NAMES || (name.endsWith("a") && name != "Copa"))
        }
    }

    /** "25/12" é uma data; "1/2 xícara", "1/12 do total" e "3/4" são frações. */
    private fun dayOrFraction(said: String, first: String, second: String, next: String, original: String): String {
        val a = first.toInt(); val b = second.toInt()
        val part = a in 1 until b
        val fraction = part && !said.trim().equals("dia", true) && (second.length == 1 || (a == 1 && said.isEmpty() && Regex("\\sd[aeo]s?").matches(next)))
        if (!fraction) return if (second.length == 2 || said.isNotEmpty()) said + date(first, second, null, "$first/$second") else original
        val name = when (b) { 2 -> ""; 3 -> "terço"; in 4..10 -> ORDINAL_UNITS.getOrElse(b) { "décimo" }; else -> "${cardinal(b.toLong())} avos" }
        if (b == 2) return said + if (follows(next)) "meia" else "meio"
        return said + cardinal(a.toLong()) + " " + if (a > 1 && b <= 10) name + "s" else name
    }

    /** A ordem importa: cada regra conta com o que as anteriores já escreveram. */
    private val RULES = listOf(
        Rule("https?://\\S+|www\\.\\S+") { "link" },
        Rule("(?<!$W)([\\p{L}\\p{N}_.+-]+)@([\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)+)") { "${it[1]} arroba ${it[2]}".replace(".", " ponto ") },
        Rule("(?i)(?<!$W)(?:${options(NAMES.keys)})(?!$W)") { NAMES.getValue(it[0].lowercase()) },
        *ABBREVIATIONS.map { (short, full) -> Rule("(?<!$W)${Regex.escape(short)}(?=\\s|$|\\d)") { full } }.toTypedArray(),
        Rule("&") { " e " },
        Rule("(?i)(?<!$W)(séculos?)\\s([IVX]+)(?:(\\s(?:e|a|ao|ou)\\s|,\\s)([IVX]+))?(?!$W)") {
            val first = ROMANS[it[2].uppercase()]; val second = ROMANS[it[4].uppercase()]
            if (first == null) it[0] else "${it[1]} ${roman(first)}${it[3]}${second?.let(::roman) ?: it[4]}"
        },
        Rule("(?<!$W)(tipo|parte|volume|fase|nível|capítulo|grau|ato|livro|artigo|módulo|classe)\\s([IVX]+)(?!$W)") { ROMANS[it[2]]?.let { n -> "${it[1]} ${cardinal(n.toLong())}" } ?: it[0] },
        Rule("(?<!$W)(\\p{Lu}\\p{L}+)\\s([IVX]+)(?!$W)") { afterName(it[1], it[2])?.let { said -> "${it[1]} $said" } ?: it[0] },
        // "II Guerra Mundial", "XV Congresso"
        Rule("(?<!$W)([IVX]+)\\s(?=(\\p{Lu}\\p{Ll}+))") {
            val number = ROMANS[it[1]]
            if (number == null || (it[1].length == 1 && it[2] != "Guerra")) it[0] else roman(number, it[2].endsWith("a")) + " "
        },
        Rule("(US\\$|R\\$|€)\\s?($NUMBER)(?:\\s(mil|milhão|milhões|bilhão|bilhões)(?!$W))?") { money(it[1], it[2], it[3]) },
        Rule("(?<![\\d/])(\\d{1,2})/(\\d{1,2})/(\\d{4})(?![\\d/])") { date(it[1], it[2], it[3], it[0]) },
        Rule("(?<![\\d-])(\\d{4})-(\\d{2})-(\\d{2})(?![\\d-])") { date(it[3], it[2], it[1], it[0]) },
        // sem o ano pode ser uma fração
        Rule("(?i)(?:(?<!$W)((?:em|dia|até)\\s))?(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?![\\d/])(?=(\\s\\p{L}+)?)") { dayOrFraction(it[1], it[2], it[3], it[4], it[0]) },
        Rule("(?<![\\d:,.])([01]?\\d|2[0-3])(?:h|:(?=\\d))([0-5]\\d)?(?:min)?(?![\\p{L}\\p{N}_:])") { time(it[1], it[2]) },
        Rule("(?<!$W)\\(?(\\d{2})\\)?\\s?(\\d{4,5})-(\\d{4})(?!\\d)") { it.drop(1).joinToString(", ", transform = ::digits) },
        Rule("(?<![\\d.])(\\d{3})\\.(\\d{3})\\.(\\d{3})-(\\d{2})(?!\\d)") { it.drop(1).joinToString(", ", transform = ::digits) },
        Rule("(?<!$W)[-−](?=\\d)") { "menos " },
        Rule("(?<=\\d):(?=\\d)") { " por " },
        Rule("(?<=\\d)/(?=\\d)") { " barra " },
        Rule("(?<=\\d)[-–](?=\\d)") { " a " },
        Rule("(?<![\\p{L}\\p{N}_.,])($NUMBER)\\s?%") { "${decimal(it[1])} por cento" },
        Rule("(?<!$W)(\\d{1,2})([ºª])(?!C)") { ordinal(it[1].toInt(), it[2] == "ª") },
        Rule("(?<![\\p{L}\\p{N}_.,])($NUMBER)\\s?(${options(MEASURES.keys)})(?!$W)") {
            val (one, many) = MEASURES.getValue(it[2])
            "${decimal(it[1])} ${if (it[1] == "0" || it[1] == "1") one else many}"
        },
        Rule("(?<![\\p{L}\\p{N}_.,])$INT,\\d+(?!$W)") { decimal(it[0]) },
        Rule("(?<![\\p{L}\\p{N}_.])v?(?!$INT(?![\\d.]))(\\d+(?:\\.\\d+)+)(?!$W)") { it[1].split(".").joinToString(" ponto ") { part -> integer(part) } },
        Rule("(?<!$W)[A-ZÁÉÍÓÚÂÊÔÃÕÇ]{2,}(?!$W)") { acronym(it[0]) },
        Rule("(?<![\\p{L}\\p{N}_.,])($INT)(?!$W)(?=(\\s\\p{L}+)?)") { if ('.' !in it[1] && it[1].length > 1 && it[1][0] == '0') digits(it[1]) else integer(it[1], follows(it[2])) },
        Rule("[\"“”«»*_#()\\[\\]{}]+") { " " },
        Rule("\\s+([,.;:!?…])") { it[1] },
        Rule("\\s+") { " " },
    )

    fun normalize(text: String): String = RULES.fold(text.replace('\u00A0', ' ').replace('\u202F', ' ')) { t, rule -> rule.apply(t) }.trim()

    // cada trecho é feito enquanto o anterior toca, por isso crescem aos poucos
    private val SIZES = listOf(45, 70, 105, 160)

    /**
     * Divide a resposta em trechos para falar um enquanto o próximo é feito. O primeiro é curto, para a fala começar logo;
     * frases curtas ficam juntas, porque sozinhas soam artificiais.
     */
    fun pieces(text: String): List<String> {
        val waiting = ArrayDeque(text.lines().flatMap { line ->
            val said = normalize(line.trim().trimStart('•', '-', '–', ' '))
            (if (said.isEmpty() || said.last() in ".!?…:;,") said else "$said.").split(Regex("(?<=[.!?…])\\s+")).filter { it.any(Char::isLetterOrDigit) }
        })
        val out = mutableListOf<String>()
        while (waiting.isNotEmpty()) {
            val size = SIZES[minOf(out.size, SIZES.lastIndex)]
            val sentence = waiting.removeFirst()
            val cut = cut(sentence, size)
            if (cut < sentence.length) waiting.addFirst(sentence.substring(cut).trim())
            var piece = sentence.substring(0, cut).trim()
            while (cut == sentence.length && waiting.isNotEmpty() && piece.length + waiting.first().length < size) piece += " " + waiting.removeFirst()
            out += piece
        }
        return out
    }

    /** Só corta em pontuação, a não ser que o trecho passe do que o modelo aguenta. */
    private fun cut(sentence: String, size: Int): Int {
        if (sentence.length <= size) return sentence.length
        // perto demais do começo ou do fim sobraria um pedaço que soa artificial
        val places = sentence.indices.filter { sentence[it] in ",;:—" }.map { it + 1 }.filter { it in 20..minOf(SIZES.last(), sentence.length - 10) }
        (places.lastOrNull { it <= size } ?: places.firstOrNull())?.let { return it }
        if (sentence.length <= SIZES.last()) return sentence.length
        return sentence.substring(0, SIZES.last()).lastIndexOf(' ').takeIf { it > 0 } ?: SIZES.last()
    }
}
