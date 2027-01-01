package ai.aquila.celular

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period

/** A Wikipédia respondeu, mas está ocupada ou recusou por excesso de pedidos. */
class BusyException : IOException()

/**
 * Responde perguntas sobre um dado só ("qual a capital da Austrália?") com a ficha do artigo e, se ela não tiver, com o Wikidata.
 * Sem certeza de que a pergunta, o artigo e o dado combinam, devolve null e vale a busca comum. Só em português.
 */
class Facts(private val http: Http) {
    private enum class Kind { CAPITAL, PEOPLE, OFFICE, BIRTH, DEATH, BIRTHPLACE, AGE, HEIGHT, POPULATION, AREA, THINGS, DATE, SYMBOL }

    /** [pattern]: o último grupo é o assunto; [link] ("da ", "o ") e [word] (o verbo ou o cargo) são opcionais. */
    private class Ask(val kind: Kind, pattern: String, val labels: Set<String> = emptySet(), val props: List<String> = emptyList()) {
        val regex = Regex("^(?:(?:e|me (?:diz|diga|fala)|voce sabe|sabe|sabe me dizer) )*$pattern$")
    }

    private class Page(val title: String, val url: String, val item: String?)
    /** [names] vazio: nada encontrado. */
    private class Value(val names: List<String>, val year: String? = null)

    fun answer(question: String, now: LocalDateTime): Answer? {
        val text = question.trim().trimEnd('?', '.', '!', ' ').replace(Regex("\\s+"), " ")
        val f = fold(text)
        for (ask in ASKS) {
            val m = ask.regex.matchEntire(f) ?: continue
            fun part(name: String) = try { m.groups[name]?.range?.let { text.substring(it) }.orEmpty() } catch (_: IllegalArgumentException) { "" }
            val subject = part("s").trim()
            if (subject.length < 2) continue
            val word = fold(part("w"))
            val link = part("l")
            // obras: "O Pequeno Príncipe" leva o artigo no título, "a Mona Lisa" não
            val works = word in setOf("escreveu", "pintou", "dirigiu", "criou") && link.isNotEmpty()
            if (works) byPrefix(link + subject)?.let { look(ask, it, link + subject, "", word, now) }?.let { return it }
            return page(subject, link)?.let { look(ask, it, subject, link, word, now) }
        }
        return null
    }

    private fun look(ask: Ask, page: Page, subject: String, link: String, word: String, now: LocalDateTime): Answer? {
        // "o telefone", "do ouro": nome comum fica como a pessoa disse
        val common = (ask.kind == Kind.SYMBOL || word == "inventou" || word == "descobriu") && subject[0].isLowerCase()
        val same = fold(page.title) == fold(subject)
        val name = if (common) subject else if (same) page.title else subject.replaceFirstChar { it.uppercase() }
        fun say(value: Value) = value.names.takeIf { it.isNotEmpty() }?.let { sentence(ask.kind, link, name, word, value) }
        if (ask.labels.isNotEmpty()) fromBox(ask, box(page.title), now)?.let(::say)?.let {
            return Answer(it, listOf(Source("Wikipédia: ${page.title}", page.url)), "Dado da ficha da Wikipédia.")
        }
        val item = page.item ?: return null
        for (prop in ask.props) fromWikidata(ask.kind, item, prop)?.let(::say)?.let {
            return Answer(it, listOf(Source("Wikidata: ${page.title}", "https://www.wikidata.org/wiki/$item#$prop")), "Dado do Wikidata.")
        }
        return null
    }

    private fun get(url: String): JSONObject {
        val result = http.send(url, null, null)
        if (result.code != 200) throw if (result.code == 429 || result.code >= 500) BusyException() else IOException("HTTP ${result.code}")
        return JSONObject(result.body)
    }

    /** As sugestões bastam quase sempre. Sem elas: o título exato ("Monte Everest" leva a "Monte Evereste") e a busca ("Finlandia", sem acento). */
    private fun page(subject: String, link: String): Page? {
        // "da França", mas "de Franca", a cidade
        if (link.trim().trimEnd('s').lastOrNull()?.lowercaseChar() in setOf('a', 'o')) ACCENTS[fold(subject)]?.let { return find(it, "titles" to it) }
        return byPrefix(subject) ?: find(subject, "titles" to subject) ?: find(subject, "generator" to "search", "gsrsearch" to subject, "gsrlimit" to "5")
    }

    private fun byPrefix(subject: String) = find(subject, "generator" to "prefixsearch", "gpssearch" to subject, "gpslimit" to "5")

    /** Só vale o artigo com o mesmo nome do assunto, ou um redirecionamento com esse nome. */
    private fun find(subject: String, vararg how: Pair<String, String>): Page? {
        val query = get(WIKI + query(
            "action" to "query", "format" to "json", "formatversion" to "2", *how, "redirects" to "1",
            "prop" to "pageprops|info", "inprop" to "url", "ppprop" to "wikibase_item|disambiguation",
        )).optJSONObject("query") ?: return null
        val wanted = fold(subject)
        val pages = query.optJSONArray("pages")?.objects().orEmpty().filter { !it.optBoolean("missing") && !it.optBoolean("invalid") }
        val target = pages.find { fold(it.getString("title")) == wanted }
            ?: query.optJSONArray("redirects")?.objects().orEmpty().find { fold(it.optString("from")) == wanted }?.let { r -> pages.find { it.getString("title") == r.optString("to") } }
            ?: return null
        val props = target.optJSONObject("pageprops")
        if (props?.has("disambiguation") == true) return null
        return Page(target.getString("title"), target.getString("fullurl"), props?.optString("wikibase_item")?.takeIf { Regex("Q\\d+").matches(it) })
    }

    /** As linhas da ficha: o nome do dado, sem acento, e o valor. */
    private fun box(title: String): List<Pair<String, String>> {
        val html = get(WIKI + query("action" to "parse", "format" to "json", "formatversion" to "2", "page" to title, "section" to "0", "prop" to "text", "redirects" to "1", "disableeditsection" to "1"))
            .optJSONObject("parse")?.optString("text") ?: return emptyList()
        return rows(html)
    }

    private fun fromBox(ask: Ask, rows: List<Pair<String, String>>, now: LocalDateTime): Value? {
        fun row(labels: Set<String>) = rows.firstOrNull { it.first in labels }?.second
        val raw = row(ask.labels) ?: return null
        val plain = raw.replace(PARENS, "").trim(' ', ',', ';')
        fun few(list: List<String>) = Value(list.map { it.trim() }.filter { it.any(Char::isLetter) }).takeIf { v -> v.names.isNotEmpty() && v.names.all { it.length <= 60 } }
        return when (ask.kind) {
            Kind.CAPITAL -> {
                // Suíça: "Nenhuma (de jure); Berna (de facto)"
                if (fold(raw).startsWith("nenhum")) return null
                // depois da cidade vêm as coordenadas
                val clean = raw.substringBefore('°').replace(Regex("[,\\s]*\\d+\\s*$"), "").replace("Washington, D.C.", "Washington D.C.")
                val cities = clean.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                few(if (cities.size == 1) listOf(cities[0].replace(PARENS, "").trim()) else cities)
            }
            Kind.PEOPLE -> few(plain.split(Regex("\\s*[,;]\\s*|\\s+e\\s+")).take(5))
            Kind.OFFICE -> few(plain.split(',', ';').take(1)).takeIf { v -> v?.names?.none { n -> n.any(Char::isDigit) } == true }
            Kind.THINGS -> few(plain.replace(Regex("\\d+"), "").split(',', ';'))
            // telhado e ápice, por exemplo: a ficha não diz qual vale
            Kind.HEIGHT -> HEIGHT.findAll(raw).toList().singleOrNull()?.let { m -> Value(listOf(m.groupValues[1].replace(Regex("(?<=\\d)[ \u00a0.](?=\\d{3})"), ".") + " metros")) }
            Kind.BIRTH, Kind.DEATH -> DAY.find(plain)?.let { Value(listOf(it.value)) }
            Kind.BIRTHPLACE -> DAY.find(plain)?.let { few(plain.substring(it.range.last + 1).split(',').map(String::trim).filter { p -> p.isNotEmpty() && !Regex("\\p{Lu}{2,3}").matches(p) }.take(3)) }
            Kind.AGE -> {
                val born = day(plain) ?: return null
                val died = row(DEATH_LABELS)?.let { day(it.replace(PARENS, "")) ?: return null }
                val years = Period.between(born, died ?: now.toLocalDate()).years
                if (years !in 0..125) null else Value(listOf("$years"), died?.year?.toString())
            }
            else -> null
        }
    }

    private fun day(text: String): LocalDate? {
        val m = DAY.find(text) ?: return null
        val month = MONTHS.indexOf(fold(m.groupValues[2])) + 1
        return try { LocalDate.of(m.groupValues[3].toInt(), month, m.groupValues[1].toInt()) } catch (_: DateTimeException) { null }
    }

    private fun fromWikidata(kind: Kind, item: String, prop: String): Value? {
        val claims = get(DATA + query("action" to "wbgetclaims", "format" to "json", "entity" to item, "property" to prop))
            .optJSONObject("claims")?.optJSONArray(prop)?.objects().orEmpty()
            // o que tem data de fim já não vale
            .filter { it.optString("rank") != "deprecated" && it.optJSONObject("qualifiers")?.has("P582") != true && it.optJSONObject("mainsnak")?.has("datavalue") == true }
        val best = claims.filter { it.optString("rank") == "preferred" }.ifEmpty { claims }
        if (best.isEmpty()) return null
        fun value(claim: JSONObject) = claim.getJSONObject("mainsnak").getJSONObject("datavalue").get("value")
        fun year(claim: JSONObject) = claim.optJSONObject("qualifiers")?.optJSONArray("P585")?.optJSONObject(0)?.optJSONObject("datavalue")?.optJSONObject("value")?.optString("time")
            ?.let { Regex("^\\+(\\d{4})-").find(it)?.groupValues?.get(1) }
        return when (kind) {
            Kind.POPULATION -> {
                val latest = best.maxByOrNull { year(it)?.toInt() ?: 0 }!!
                val amount = (value(latest) as? JSONObject)?.optString("amount")?.toDoubleOrNull() ?: return null
                Value(listOf(people(amount)), year(latest))
            }
            Kind.AREA, Kind.HEIGHT -> {
                val v = value(best[0]) as? JSONObject ?: return null
                val amount = v.optString("amount").toDoubleOrNull() ?: return null
                val unit = UNITS[v.optString("unit").substringAfterLast('/')] ?: return null
                if ((unit == "metros") != (kind == Kind.HEIGHT)) return null
                Value(listOf("${number(amount, if (unit == "metros") 2 else 0)} $unit"))
            }
            Kind.BIRTH, Kind.DEATH, Kind.DATE -> date(value(best[0]) as? JSONObject)?.let { Value(listOf(it)) }
            Kind.AGE -> null // a ficha já teria a data
            Kind.SYMBOL -> Value(listOf(value(best[0]).toString()))
            else -> {
                val ids = best.take(4).mapNotNull { (value(it) as? JSONObject)?.optString("id")?.takeIf { id -> id.startsWith("Q") } }
                if (ids.isEmpty()) return null
                val all = get(DATA + query("action" to "wbgetentities", "format" to "json", "ids" to ids.joinToString("|"), "props" to "labels", "languages" to "pt-br|pt|mul|en")).optJSONObject("entities") ?: return null
                val names = ids.mapNotNull { id -> all.optJSONObject(id)?.optJSONObject("labels")?.let { l -> listOf("pt-br", "pt", "mul", "en").firstNotNullOfOrNull { l.optJSONObject(it)?.optString("value") } } }
                // um nome faltando mudaria a resposta
                if (names.size < ids.size) null else Value(names.distinct())
            }
        }
    }

    private fun date(value: JSONObject?): String? {
        val m = Regex("^\\+0*(\\d{1,4})-(\\d\\d)-(\\d\\d)T").find(value?.optString("time").orEmpty()) ?: return null
        val (year, month, day) = m.destructured
        return when (value!!.optInt("precision")) {
            11 -> "${day.toInt()} de ${MONTH_NAMES[month.toInt() - 1]} de $year"
            10 -> "${MONTH_NAMES[month.toInt() - 1]} de $year"
            9 -> year
            else -> null
        }
    }

    private fun sentence(kind: Kind, link: String, name: String, word: String, value: Value): String {
        val all = value.names
        val one = all[0]
        val list = if (all.size == 1) one else all.dropLast(1).joinToString(", ") + " e " + all.last()
        // "o Brasil" no começo da frase
        val whole = (link + name).replaceFirstChar { it.uppercase() }
        return when (kind) {
            Kind.CAPITAL -> if (all.size == 1) "A capital $link$name é $one".trimEnd('.') + "." else "As capitais $link$name são $list."
            Kind.PEOPLE -> {
                val (singular, plural) = VERBS.first { word.startsWith(it.first.take(5)) }
                when {
                    all.size == 1 -> "$one $singular $link$name."
                    // mais de um inventor pode ser parceria ou disputa
                    word.startsWith("inven") || word.startsWith("desco") -> "Mais de um nome é citado para $link$name: $list."
                    else -> "$list $plural $link$name."
                }
            }
            Kind.OFFICE -> "${if (word.startsWith("a ")) "A" else "O"} ${word.removePrefix("a ").removePrefix("o ")} $link$name é $one."
            Kind.BIRTH -> "$name nasceu em $one."
            Kind.DEATH -> "$name morreu em $one."
            Kind.BIRTHPLACE -> "$name nasceu ${if (one == "Rio de Janeiro") "no" else "em"} ${all.joinToString(", ")}."
            Kind.AGE -> if (value.year == null) "$name tem $one anos." else "$name morreu em ${value.year}, aos $one anos."
            Kind.HEIGHT -> "A altura $link$name é de $one."
            Kind.POPULATION -> "$whole tem $one habitantes" + (value.year?.let { ", em dado de $it" } ?: "") + "."
            Kind.AREA -> "A área $link$name é de $one."
            Kind.SYMBOL -> "O símbolo químico $link$name é $one."
            Kind.DATE -> "$whole ${if (word.startsWith("comec")) "começou" else "terminou"} em $one."
            Kind.THINGS -> {
                val low = all.map { it.replaceFirstChar(Char::lowercase) }
                val some = if (low.size > 4) low.take(4).joinToString(", ") + ", entre outras" else if (low.size == 1) low[0] else low.dropLast(1).joinToString(", ") + " e " + low.last()
                when {
                    "moeda" in word -> "${if (low.size == 1) "Moeda" else "Moedas"} $link$name: $some."
                    "alto" in word || "culminante" in word -> "O ponto mais alto $link$name é $one."
                    else -> "${if (low.size == 1) "Língua oficial" else "Línguas oficiais"} $link$name: $some."
                }
            }
        }
    }

    companion object {
        private const val WIKI = "https://pt.wikipedia.org/w/api.php?"
        private const val DATA = "https://www.wikidata.org/w/api.php?"
        /** Sem acento, estes nomes são de outro artigo ou de uma lista de sentidos. */
        private val ACCENTS = listOf("França", "Irã", "Canadá", "Pará", "Geórgia").associateBy(::fold)
        private const val OF = "(?<l>d[aeo]s? |)"
        private const val THE = "(?<l>(?:o|a|os|as) |)"
        private const val S = "(?<s>.+)"
        private const val WHAT = "(?:(?:qual|quais|que)(?: (?:e|era|sao|a|o|as|os))* |a |o )?"
        private val BIRTH_LABELS = setOf("nascimento", "data de nascimento")
        private val DEATH_LABELS = setOf("morte", "falecimento", "data de morte")
        private val VERBS = listOf("escreveu" to "escreveram", "pintou" to "pintaram", "inventou" to "inventaram", "descobriu" to "descobriram", "fundou" to "fundaram", "dirigiu" to "dirigiram", "criou" to "criaram")

        private val ASKS = listOf(
            Ask(Kind.CAPITAL, "${WHAT}capital (?:atual )?$OF$S", setOf("capital"), listOf("P36")),
            Ask(Kind.POPULATION, "quantos habitantes (?:tem|ha|existem|vivem|moram)(?: em| n[ao])? $THE$S", props = listOf("P1082")),
            Ask(Kind.POPULATION, "quantas pessoas (?:vivem|moram|tem)(?: em| n(?=[ao] ))? ?$THE$S", props = listOf("P1082")),
            Ask(Kind.POPULATION, "${WHAT}(?:populacao|numero de habitantes) (?:atual )?(?:de |d(?=[ao]s? ))$THE$S", props = listOf("P1082")),
            Ask(Kind.HEIGHT, "${WHAT}(?:altura|altitude) $OF$S", setOf("altura", "altitude"), listOf("P2048", "P2044")),
            Ask(Kind.AREA, "${WHAT}(?:area|tamanho|area total) $OF$S", props = listOf("P2046")),
            Ask(Kind.BIRTH, "(?:quando|em que (?:ano|dia|data)) (?:nasceu $THE$S)", BIRTH_LABELS, listOf("P569")),
            Ask(Kind.BIRTH, "(?:quando|em que (?:ano|dia|data)) $THE$S nasceu", BIRTH_LABELS, listOf("P569")),
            Ask(Kind.DEATH, "(?:quando|em que (?:ano|dia|data)) (?:morreu|faleceu) $THE$S", DEATH_LABELS, listOf("P570")),
            Ask(Kind.DEATH, "(?:quando|em que (?:ano|dia|data)) $THE$S (?:morreu|faleceu)", DEATH_LABELS, listOf("P570")),
            Ask(Kind.BIRTHPLACE, "(?:onde|em que (?:cidade|pais|lugar)) nasceu $THE$S", BIRTH_LABELS),
            Ask(Kind.BIRTHPLACE, "(?:onde|em que (?:cidade|pais|lugar)) $THE$S nasceu", BIRTH_LABELS),
            Ask(Kind.AGE, "(?:quantos anos (?:tem|tinha)|${WHAT}idade d[aeo]) $THE$S", BIRTH_LABELS),
            Ask(Kind.PEOPLE, "quem (?<w>escreveu) $THE(?:livro )?$S", setOf("autor", "autora", "autoria", "escritor"), listOf("P50")),
            Ask(Kind.PEOPLE, "quem (?<w>pintou) $THE$S", setOf("autor", "artista", "pintor"), listOf("P170")),
            Ask(Kind.PEOPLE, "quem (?<w>inventou|descobriu) $THE$S", setOf("inventor", "inventora", "descobridor", "descoberto por"), listOf("P61")),
            Ask(Kind.PEOPLE, "quem (?<w>fundou) $THE$S", setOf("fundador", "fundadora", "fundadores"), listOf("P112")),
            Ask(Kind.PEOPLE, "quem (?<w>criou) $THE$S", setOf("criador", "criadora", "criadores", "fundador", "criado por"), listOf("P170", "P112")),
            Ask(Kind.PEOPLE, "quem (?<w>dirigiu) $THE(?:filme )?$S", setOf("direcao", "diretor", "realizacao"), listOf("P57")),
            Ask(Kind.OFFICE, "quem e (?:atualmente )?(?<w>(?:o |a |)(?:atual )?president[ea]) $OF$S", setOf("presidente", "presidenta"), listOf("P35", "P488")),
            Ask(Kind.OFFICE, "quem e (?:atualmente )?(?<w>(?:o |a |)(?:atual )?prefeit[oa]) $OF$S", setOf("prefeito", "prefeita"), listOf("P6")),
            Ask(Kind.OFFICE, "quem e (?:atualmente )?(?<w>(?:o |a |)(?:atual )?governador[a]?) $OF$S", setOf("governador", "governadora"), listOf("P6")),
            Ask(Kind.OFFICE, "quem e (?:atualmente )?(?<w>(?:o |a |)(?:atual )?primeir[oa][- ]ministr[oa]) $OF$S", setOf("primeiro-ministro", "primeira-ministra"), listOf("P6")),
            Ask(Kind.OFFICE, "quem e (?:atualmente )?(?<w>(?:o |a |)(?:atual )?(?:rei|rainha)) $OF$S", setOf("rei", "rainha", "monarca"), listOf("P35")),
            Ask(Kind.THINGS, "$WHAT(?<w>moeda)(?: oficial| usada| atual)? (?<l>d[aeo]s? |n[ao]s? |em )$S", setOf("moeda", "moeda oficial"), listOf("P38")),
            Ask(Kind.THINGS, "$WHAT(?<w>(?:lingua|idioma)s?)(?: oficia(?:l|is))?(?: (?:que )?(?:se )?(?:fala|falad[oa]s?|falam))? (?<l>d[aeo]s? |n[ao]s? |em )$S", setOf("lingua oficial", "linguas oficiais", "idioma oficial", "idiomas oficiais"), listOf("P37")),
            Ask(Kind.THINGS, "$WHAT(?<w>ponto (?:mais alto|culminante)) (?<l>d[aeo]s? )$S", props = listOf("P610")),
            Ask(Kind.SYMBOL, "${WHAT}simbolo (?:quimico )?$OF$S", props = listOf("P246")),
            Ask(Kind.DATE, "(?:quando|em que ano) (?<w>comecou) $THE$S", props = listOf("P580")),
            Ask(Kind.DATE, "(?:quando|em que ano) (?<w>acabou|terminou) $THE$S", props = listOf("P582")),
        )

        private val PARENS = Regex("\\s*\\((?:[^()]|\\([^()]*\\))*\\)")
        private val HEIGHT = Regex("(\\d{1,3}(?:[ \u00a0.]\\d{3})*(?:,\\d+)?)\\s*(?:m\\b|metros)")
        private val DAY = Regex("(\\d{1,2})\\.?º?\\s+de\\s+(\\p{L}+)\\s+de\\s+(\\d{4})")
        private val MONTH_NAMES = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")
        private val MONTHS = MONTH_NAMES.map(::fold)
        private val UNITS = mapOf("Q11573" to "metros", "Q712226" to "quilômetros quadrados")

        private val ROW = Regex("<tr\\b.*?</tr>", RegexOption.DOT_MATCHES_ALL)
        private val CELL = Regex("<t[hd]\\b[^>]*>(.*?)</t[hd]>", RegexOption.DOT_MATCHES_ALL)
        private val HIDDEN = Regex("<!--.*?-->|<(style|script|figure|sup|math)\\b.*?</\\1>", RegexOption.DOT_MATCHES_ALL)

        /** Lê a primeira tabela "infobox" do HTML. */
        fun rows(html: String): List<Pair<String, String>> {
            // a palavra também aparece no estilo que vem antes da ficha
            val start = Regex("<table\\b[^>]*\\binfobox\\b").find(html)?.range?.first ?: return emptyList()
            var depth = 0
            var end = html.length
            for (m in Regex("<(/?)table\\b").findAll(html, start)) {
                depth += if (m.groupValues[1].isEmpty()) 1 else -1
                if (depth == 0) { end = m.range.first; break }
            }
            return ROW.findAll(HIDDEN.replace(html.substring(start, end), "")).mapNotNull { row ->
                val cells = CELL.findAll(row.value).map { text(it.groupValues[1]) }.filter { it.isNotEmpty() }.toList()
                if (cells.size < 2) null else fold(cells[0]).replace(PARENS, "").trim(' ', '•', ':', '·', '-') to cells.drop(1).joinToString(" ")
            }.toList()
        }

        private fun text(html: String) = Article.decode(html.replace(Regex("<br[^>]*>|</li>"), ", ").replace(Regex("<[^>]+>"), " "))
            .replace(Regex("[\\s\u00a0]+"), " ").replace(Regex("\\s+(?=[,;.)])"), "").replace("( ", "(").replace(Regex(",(?:\\s*,)+"), ",").trim(' ', ',')

        private fun JSONArray.objects() = (0 until length()).mapNotNull(::optJSONObject)

        private fun number(value: Double, decimals: Int): String {
            val format = java.text.DecimalFormat(if (decimals == 0) "#,##0" else "#,##0." + "#".repeat(decimals), java.text.DecimalFormatSymbols(Brain.locale(Lang.PT)))
            return format.format(value)
        }

        private fun people(amount: Double) = when {
            amount >= 1_950_000_000 -> "cerca de ${number(amount / 1e9, 1)} bilhões de"
            amount >= 1e9 -> "cerca de ${number(amount / 1e9, 1)} bilhão de"
            amount >= 1_950_000 -> "cerca de ${number(amount / 1e6, 1)} milhões de"
            else -> number(amount, 0)
        }
    }
}
