package ai.aquila.celular

import java.text.Normalizer

/** Minúsculas e sem acento, com o mesmo comprimento: os índices valem nos dois textos. */
fun fold(text: String): String = buildString(text.length) {
    for (c in text) append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0].lowercaseChar())
}

enum class Lang { PT, EN }

private val EN_WORDS = ("open launch play remind reminder set wake the what what's my at in on to and pause next previous resume " +
    "stop tomorrow today tonight alarm timer music song minutes hours hour minute every please show list help day time for me up").split(" ").toSet()
private val PT_WORDS = ("abre abra abrir toca toque tocar me lembra lembre lembrete lembretes o os as um uma de do da em no na que " +
    "pausa proxima amanha hoje alarme musica minutos horas hora minuto todo toda quais meus ajuda dia para pra daqui coloca cria acorda " +
    "meu minha eu nao foi vai ele ela voce estou time").split(" ").toSet()

/** Idioma do pedido; no empate vale [default]. */
fun detectLang(text: String, default: Lang): Lang {
    val words = fold(text).split(Regex("[^\\w']+"))
    val en = words.count { it in EN_WORDS }
    val pt = words.count { it in PT_WORDS }
    return if (en > pt) Lang.EN else if (pt > en) Lang.PT else default
}

/** Posição do nome mais parecido com o que foi dito, ou null se nada for parecido o bastante. */
fun bestMatch(query: String, labels: List<String>): Int? {
    fun key(s: String) = fold(s).filter { it.isLetterOrDigit() }
    val q = key(query)
    if (q.isEmpty()) return null
    val scored = labels.mapIndexed { i, label ->
        val l = key(label)
        val words = fold(label).split(Regex("\\W+"))
        val score = when {
            l.isEmpty() -> 0
            l == q -> 100
            q in words -> 80
            q.length >= 3 && l.startsWith(q) -> 70
            q.length >= 4 && l.contains(q) -> 60
            // o reconhecimento de voz erra uma ou outra letra
            q.length >= 5 && distance(q, l) <= q.length / 4 -> 50
            else -> 0
        }
        Triple(i, score, l.length)
    }.filter { it.second > 0 }
    return scored.minWithOrNull(compareBy({ -it.second }, { it.third }))?.first
}

internal fun distance(a: String, b: String): Int {
    var row = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val next = IntArray(b.length + 1)
        next[0] = i
        for (j in 1..b.length) {
            next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        row = next
    }
    return row[b.length]
}
