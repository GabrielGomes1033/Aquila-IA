package ai.aquila.celular

/** Tira do HTML da Wikipédia só o que ajuda a responder. */
object Article {
    private val TOKEN = Regex("<!--.*?-->|<(/?)([a-zA-Z][a-zA-Z0-9]*)([^>]*)>|[^<]+|<", RegexOption.DOT_MATCHES_ALL)
    private val SKIP = setOf("style", "script", "figure", "nav", "header", "footer", "math", "table", "sup")
    private val BLOCK = setOf("p", "li", "tr", "dd", "h2", "h3")

    /** [facts] são as linhas da ficha do artigo. */
    class Text(val facts: List<String>, val paragraphs: List<String>)

    fun read(html: String): Text {
        val facts = mutableListOf<String>()
        val paragraphs = mutableListOf<String>()
        val line = StringBuilder()
        var skipping: String? = null
        var depth = 0
        var box = 0
        fun flush() {
            val text = decode(line).replace(Regex("\\s+"), " ").trim()
            line.clear()
            if (text.length > 2) (if (box > 0) facts else paragraphs) += text
        }
        for (m in TOKEN.findAll(html, html.indexOf("<body").coerceAtLeast(0))) {
            val tag = m.groupValues[2].lowercase()
            val close = m.groupValues[1].isNotEmpty()
            if (tag.isEmpty()) { if (skipping == null && !m.value.startsWith("<!--")) line.append(m.value); continue }
            if (m.groupValues[3].endsWith("/")) continue
            if (skipping != null) {
                if (tag == skipping) { depth += if (close) -1 else 1; if (depth == 0) skipping = null }
                continue
            }
            if (tag == "table" && (box > 0 || "infobox" in m.groupValues[3])) {
                flush()
                box += if (close) -1 else 1
            } else if (!close && tag in SKIP) {
                skipping = tag
                depth = 1
            } else if (tag in BLOCK) flush()
            else if (tag == "td" || tag == "th" || tag == "br") line.append(' ')
        }
        flush()
        return Text(facts, paragraphs)
    }

    /** Começo do artigo, mais a ficha e os parágrafos que citam as palavras da pergunta. */
    fun passages(text: Text, words: String, limit: Int = 1900): String {
        val wanted = words.split(" ").filter { it.length > 3 }.map { it.take(6) }
        fun score(s: String) = fold(s).let { f -> wanted.count { it in f } }
        val lead = mutableListOf<String>()
        var size = 0
        for (p in text.paragraphs) { if (size + p.length > 900 && lead.isNotEmpty()) break; lead += p.take(1100); size += p.length }
        val facts = text.facts.filter { score(it) > 0 }.take(6)
        val others = text.paragraphs.drop(lead.size).filter { it.length > 40 }.map { it to score(it) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.map { it.first.take(700) }
        val out = StringBuilder()
        for (piece in lead + facts + others) if (out.length + piece.length < limit) out.append(piece).append('\n')
        return out.toString().trim()
    }

    private fun decode(text: CharSequence) = Regex("&(#x?[0-9a-fA-F]+|[a-z]+);").replace(text) { m ->
        when (val name = m.groupValues[1]) {
            "nbsp" -> " "; "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""
            else -> {
                val code = if (name.startsWith("#x")) name.drop(2).toIntOrNull(16) else if (name.startsWith("#")) name.drop(1).toIntOrNull() else null
                if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
            }
        }
    }.replace("\u200b", "")
}
