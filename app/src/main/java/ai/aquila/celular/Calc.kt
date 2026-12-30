package ai.aquila.celular

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/** Contas ditas ou escritas, feitas no celular: "quanto é 25 vezes 4", "10% de 250", "(2 + 3) x 4". */
object Calc {
    private val NUMBERS = ("zero um dois tres quatro cinco seis sete oito nove dez onze doze treze quatorze quinze dezesseis dezessete dezoito dezenove").split(" ").withIndex().associate { it.value to it.index } +
        mapOf("uma" to 1, "duas" to 2, "catorze" to 14, "vinte" to 20, "trinta" to 30, "quarenta" to 40, "cinquenta" to 50, "sessenta" to 60, "setenta" to 70, "oitenta" to 80, "noventa" to 90, "cem" to 100, "cento" to 100) +
        "duzentos trezentos quatrocentos quinhentos seiscentos setecentos oitocentos novecentos".split(" ").withIndex().associate { it.value to (it.index + 2) * 100 } + ("mil" to 1000)
    private val WORD = NUMBERS.keys.sortedByDescending { it.length }.joinToString("|", "(?:", ")")
    private val WORDS = Regex("\\b$WORD(?:\\s+(?:e\\s+)?$WORD)*\\b")
    private val START = Regex(
        "^(?:aquila[, ]+)?(?:pesquis\\w+ )?(?:me )?(?:diz |diga |fala )?(?:quanto (?:e|eh|da|sao|fica|vale|seria)(?: a conta)?(?: de)?|(?:qual (?:e )?)?(?:o )?(?:resultado|valor) d[aeo]|" +
            "qual(?: e)?(?= a raiz\\b)|calcul\\w+|faz a conta(?: de)?|how much is|what(?:'?s| is)|calculate) ",
    )
    /** Data, telefone ou placar, e não uma conta. */
    private val NOT_MATH = Regex("[\\d./,-]+")
    private val SIGNS = listOf(
        "\\belevad[oa] ao quadrado\\b|\\bao quadrado\\b|\\bsquared\\b" to "^2", "\\belevad[oa] ao cubo\\b|\\bao cubo\\b|\\bcubed\\b" to "^3",
        "\\belevad[oa] a\\b|\\bto the power of\\b" to "^", "\\b(?:a )?raiz(?: quadrada)? d[aeo]\\b|\\b(?:the )?square root of\\b" to "√",
        "(?:%|\\bpor cento\\b|\\bpercent\\b)\\s*(?:d[aeo]|of)\\b" to "%*", "\\bpor cento\\b|\\bpercent\\b" to "%",
        "\\b(?:a )?metade d[aeo]\\b|\\bhalf of\\b" to "0.5*", "\\b(?:o )?dobro d[aeo]\\b|\\b(?:twice|double)\\b" to "2*", "\\b(?:o )?triplo d[aeo]\\b" to "3*",
        "\\bdividid[oa] por\\b|\\bdivided by\\b|÷" to "/", "\\bmultiplicad[oa] por\\b|\\bvezes\\b|\\b(?:times|multiplied by)\\b|×" to "*",
        "\\bmais\\b|\\bplus\\b" to "+", "\\bmenos\\b|\\bminus\\b|−|–" to "-",
    ).map { Regex(it.first) to it.second }
    private val X = Regex("(?<=[\\d)%])\\s*x\\s*(?=[\\d(√-])")

    /** A resposta pronta, ou null quando não é uma conta. */
    fun solve(text: String, lang: Lang): String? {
        val pt = lang == Lang.PT
        val f = fold(text).trim().trimEnd('?', '!', '.', '=', ' ')
        val start = START.find(f)
        var s = if (start == null) f else f.substring(start.range.last + 1)
        if (start == null && NOT_MATH.matches(s)) return null
        if (pt) s = s.replace(Regex("(\\d+) mil\\b")) { "${it.groupValues[1]}000" }
        for ((from, to) in SIGNS) s = s.replace(from, to)
        if (pt) s = s.replace(WORDS) { number(it.value) }
        // 1.234,5 em português é 1,234.5 em inglês
        val (thousands, point) = if (pt) "." to "," else "," to "."
        s = s.replace(Regex("\\d{1,3}(?:${Regex.escape(thousands)}\\d{3})+(?!\\d)")) { it.value.replace(thousands, "") }.let { if (point == ",") it.replace(Regex("(?<=\\d),(?=\\d)"), ".") else it }
        s = s.replace(X, "*").replace(" ", "")
        if (s.length > 200 || !Regex("[\\d.+*/^√%()-]+").matches(s) || !Regex(".[+*/^%-]|√").containsMatchIn(s)) return null
        val value = try { Reader(s).all() } catch (_: ArithmeticException) {
            return if (pt) "Essa conta não tem resultado." else "That has no result."
        } catch (_: NumberFormatException) { return null } ?: return null
        if (value.abs() >= BigDecimal("1E15")) return if (pt) "O resultado é grande demais para eu dizer." else "The result is too big for me to say."
        val round = value.setScale(4, RoundingMode.HALF_UP)
        val digits = DecimalFormat("#,##0.####", DecimalFormatSymbols(Brain.locale(lang))).format(round.abs())
        val said = if (round.signum() < 0) (if (pt) "menos $digits" else "minus $digits") else digits
        val exact = round.compareTo(value) == 0
        return if (pt) "Dá ${if (exact) "" else "aproximadamente "}$said." else "That's ${if (exact) "" else "about "}$said."
    }

    private fun number(words: String): String {
        var total = 0; var part = 0
        for (word in words.split(Regex("\\s+(?:e\\s+)?"))) {
            if (word == "mil") { total += maxOf(part, 1) * 1000; part = 0 } else part += NUMBERS.getValue(word)
        }
        return "${total + part}"
    }

    /** Lê a conta na ordem certa: parênteses, potência, vezes e dividido, mais e menos. */
    private class Reader(private val s: String) {
        private var i = 0
        private var percent = false
        private val context = MathContext.DECIMAL64

        fun all(): BigDecimal? = sum()?.takeIf { i == s.length }

        private fun eat(c: Char) = (i < s.length && s[i] == c).also { if (it) i++ }

        private fun sum(): BigDecimal? {
            var left = product() ?: return null
            while (true) {
                val plus = eat('+')
                if (!plus && !eat('-')) return left
                var right = product() ?: return null
                // "100 mais 10%" é 110
                if (percent) right = left.multiply(right, context)
                left = if (plus) left.add(right, context) else left.subtract(right, context)
            }
        }

        private fun product(): BigDecimal? {
            var left = power() ?: return null
            while (true) {
                val times = eat('*')
                if (!times && !eat('/')) return left
                val right = power() ?: return null
                left = if (times) left.multiply(right, context) else left.divide(right, context)
                percent = false
            }
        }

        private fun power(): BigDecimal? {
            val negative = eat('-')
            var value = single() ?: return null
            if (eat('^')) {
                val result = value.toDouble().pow((power() ?: return null).toDouble())
                if (result.isNaN() || result.isInfinite()) throw ArithmeticException()
                value = if (abs(result) < 1e15) BigDecimal(result, context).let { if (result % 1.0 == 0.0) it.setScale(0, RoundingMode.HALF_UP) else it } else BigDecimal(result)
            }
            percent = eat('%')
            if (percent) value = value.divide(BigDecimal(100), context)
            return if (negative) value.negate() else value
        }

        private fun single(): BigDecimal? {
            if (eat('√')) {
                val value = single() ?: return null
                if (value.signum() < 0) throw ArithmeticException()
                val root = sqrt(value.toDouble())
                return BigDecimal(root, context)
            }
            if (eat('(')) return sum()?.takeIf { eat(')') }.also { percent = false }
            val from = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return if (i == from) null else BigDecimal(s.substring(from, i))
        }
    }
}
