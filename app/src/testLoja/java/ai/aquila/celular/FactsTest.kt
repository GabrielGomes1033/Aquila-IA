package ai.aquila.celular

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.URLDecoder
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FactsTest {
    private val now = LocalDateTime.of(2026, 12, 31, 10, 0)
    private val urls = mutableListOf<String>()
    private val boxes = mutableMapOf<String, String>()
    private val claims = mutableMapOf<String, String>()
    private var labels = mapOf<String, String>()
    private var redirects = mapOf<String, String>()

    private var exact = mapOf<String, String>()
    private var found = mapOf<String, List<String>>()

    private val http = Http { raw, _, _ ->
        val url = URLDecoder.decode(raw, "UTF-8")
        urls += url
        fun arg(name: String) = Regex("[?&]$name=([^&]*)").find(url)?.groupValues?.get(1).orEmpty()
        fun page(title: String) = JSONObject().put("title", title).put("fullurl", "https://pt.wikipedia.org/wiki/x").put("pageprops", JSONObject().put("wikibase_item", "Q1"))
        HttpResult(200, when {
            "titles=" in url -> {
                val wanted = arg("titles")
                val title = exact[wanted] ?: wanted
                val query = JSONObject().put("pages", JSONArray().put(if (title in boxes) page(title) else JSONObject().put("title", title).put("missing", true)))
                exact[wanted]?.let { query.put("redirects", JSONArray().put(JSONObject().put("from", wanted).put("to", it))) }
                JSONObject().put("query", query).toString()
            }
            "gsrlimit=5" in url -> JSONObject().put("query", JSONObject().put("pages", JSONArray().apply { found[arg("gsrsearch")].orEmpty().forEach { put(page(it)) } })).toString()
            "prefixsearch" in url -> {
                val wanted = arg("gpssearch")
                val title = redirects[wanted] ?: boxes.keys.find { fold(it) == fold(wanted) }.takeIf { wanted !in found }
                val query = JSONObject()
                if (title != null) query.put("pages", JSONArray().put(JSONObject().put("title", title).put("fullurl", "https://pt.wikipedia.org/wiki/x").put("pageprops", JSONObject().put("wikibase_item", "Q1"))))
                redirects[wanted]?.let { query.put("redirects", JSONArray().put(JSONObject().put("from", wanted).put("to", it))) }
                JSONObject().put("query", query).toString()
            }
            "action=parse" in url -> JSONObject().put("parse", JSONObject().put("text", "<div><style>.infobox-subbox{padding:0}</style><table class=\"infobox\"><tbody>${boxes[arg("page")]}</tbody></table><p>resto</p></div>")).toString()
            "wbgetclaims" in url -> """{"claims":{"${arg("property")}":[${claims[arg("property")].orEmpty()}]}}"""
            "wbgetentities" in url -> JSONObject().put("entities", JSONObject().apply { labels.forEach { (id, name) -> put(id, JSONObject("""{"labels":{"pt":{"value":"$name"}}}""")) } }).toString()
            else -> """{"query":{"pages":[{"title":"Outro","fullurl":"https://pt.wikipedia.org/wiki/Outro","extract":"Trecho.","index":1}]}}"""
        })
    }

    private fun row(key: String, value: String) = "<tr><th scope=\"row\">$key</th><td>$value</td></tr>"
    private fun claim(value: String, extra: String = "", rank: String = "normal") = """{"rank":"$rank","mainsnak":{"datavalue":{"value":$value}}$extra}"""
    private fun ask(question: String) = Facts(http).answer(question, now)

    @Test fun answersFromTheBox() {
        boxes["Austrália"] = row("<a>Capital</a>", "<a>Camberra</a><br>35° 18′ S 149° 07′ E")
        val answer = ask("Qual a capital da Austrália?")!!
        assertEquals("A capital da Austrália é Camberra.", answer.text)
        assertEquals("Wikipédia: Austrália", answer.sources.single().title)
        assertTrue(urls.none { "wikidata.org" in it })
        boxes["Albert Einstein"] = row("Nascimento", "14 de março de 1879<br>Ulm, Württemberg") + row("Morte", "18 de abril de 1955 (76&nbsp;anos)")
        assertEquals("Albert Einstein nasceu em 14 de março de 1879.", ask("quando nasceu Albert Einstein?")!!.text)
        assertEquals("Albert Einstein nasceu em 14 de março de 1879.", ask("quando Albert Einstein nasceu")!!.text)
        assertEquals("Albert Einstein nasceu em Ulm, Württemberg.", ask("onde nasceu Albert Einstein?")!!.text)
        assertEquals("Albert Einstein morreu em 1955, aos 76 anos.", ask("quantos anos tinha Albert Einstein?")!!.text)
        boxes["O Pequeno Príncipe"] = row("Autor(es)", "Antoine de Saint-Exupéry")
        assertEquals("Antoine de Saint-Exupéry escreveu O Pequeno Príncipe.", ask("quem escreveu o pequeno príncipe?")!!.text)
        boxes["Machado de Assis"] = row("Nascimento", "21 de junho de 1839<br>Rio de Janeiro, MN, Império do Brasil")
        assertEquals("Machado de Assis nasceu no Rio de Janeiro, Império do Brasil.", ask("onde nasceu Machado de Assis?")!!.text)
        boxes["Burj Khalifa"] = row("Altura", "739,4&nbsp;m (telhado)<br>829,8&nbsp;m (ápice)")
        claims["P2048"] = claim("""{"amount":"+828","unit":"http://www.wikidata.org/entity/Q11573"}""")
        assertEquals("A altura do Burj Khalifa é de 828 metros.", ask("qual a altura do Burj Khalifa?")!!.text)
        boxes["Mona Lisa"] = row("Autor", "Leonardo da Vinci")
        assertEquals("Leonardo da Vinci pintou a Mona Lisa.", ask("quem pintou a Mona Lisa?")!!.text)
        boxes["São Paulo"] = row("• Prefeito(a)", "Ricardo Nunes (MDB, 2025–2028)")
        assertEquals("O prefeito de São Paulo é Ricardo Nunes.", ask("quem é o prefeito de São Paulo?")!!.text)
    }

    @Test fun acceptsOnlyTheSameSubject() {
        boxes["Estados Unidos"] = row("Capital", "Washington, D.C.<br>38° 53′ N 77° 02′ O")
        redirects = mapOf("EUA" to "Estados Unidos")
        assertEquals("A capital dos EUA é Washington D.C.", ask("qual é a capital dos EUA?")!!.text)
        assertNull(ask("qual a capital de Lugar Nenhum?"))
        urls.clear()
        for (q in listOf("qual a maior capital do Brasil?", "quem foi o primeiro presidente do Brasil?", "quem canta Evidências?", "onde fica o Monte Fuji?")) assertNull(q, ask(q))
        assertTrue(urls.toString(), urls.isEmpty())
    }

    /** Casos vistos no celular: as sugestões da Wikipédia não traziam o artigo. */
    @Test fun findsTheArticleByOtherNames() {
        boxes["Monte Evereste"] = row("Altitude", "8&nbsp;848,86 m")
        exact = mapOf("Monte Everest" to "Monte Evereste")
        assertEquals("A altura do Monte Everest é de 8.848,86 metros.", ask("qual a altura do Monte Everest")!!.text)
        boxes["Finlândia"] = row("Capital", "Helsinque")
        boxes["Finlandia Trophy"] = row("Capital", "errada")
        found = mapOf("Finlandia" to listOf("Finlandia Trophy", "Finlândia"), "Narnia" to listOf("Finlandia Trophy"))
        assertEquals("A capital da Finlândia é Helsinque.", ask("qual a capital da Finlandia")!!.text)
        assertNull(ask("qual a capital de Narnia"))
    }

    @Test fun countryOrCityWithoutTheAccent() {
        boxes["Franca"] = row("Prefeito(a)", "Fulano") + row("Capital", "errada")
        boxes["França"] = row("Capital", "Paris")
        assertEquals("A capital da França é Paris.", ask("qual a capital da Franca")!!.text)
        assertEquals("A capital da França é Paris.", ask("qual a capital da França?")!!.text)
        assertEquals("O prefeito de Franca é Fulano.", ask("quem é o prefeito de Franca?")!!.text)
    }

    @Test fun noOfficialCapital() {
        boxes["Suíça"] = row("Capital", "Nenhuma (de jure); Berna (de facto)")
        claims["P36"] = claim("""{"id":"Q70"}""")
        labels = mapOf("Q70" to "Berna")
        assertEquals("A capital da Suíça é Berna.", ask("qual a capital da Suica")!!.text)
    }

    @Test fun completesWithWikidata() {
        boxes["Telefone"] = row("Tipo", "aparelho")
        claims["P61"] = claim("""{"id":"Q10"}""") + "," + claim("""{"id":"Q11"}""")
        labels = mapOf("Q10" to "Alexander Graham Bell", "Q11" to "Antonio Meucci")
        val answer = ask("quem inventou o telefone?")!!
        assertEquals("Mais de um nome é citado para o telefone: Alexander Graham Bell e Antonio Meucci.", answer.text)
        assertTrue(answer.sources.single().url.startsWith("https://www.wikidata.org/wiki/Q1"))
        boxes["Brasil"] = ""
        fun at(year: Int) = ""","qualifiers":{"P585":[{"datavalue":{"value":{"time":"+$year-07-01T00:00:00Z"}}}]}"""
        claims["P1082"] = claim("""{"amount":"+203080756"}""", at(2022)) + "," + claim("""{"amount":"+214200000"}""", at(2025))
        assertEquals("O Brasil tem cerca de 214,2 milhões de habitantes, em dado de 2025.", ask("quantos habitantes tem o Brasil?")!!.text)
        claims["P2046"] = claim("""{"amount":"+8515767","unit":"http://www.wikidata.org/entity/Q712226"}""")
        assertEquals("A área do Brasil é de 8.515.767 quilômetros quadrados.", ask("qual a área do Brasil?")!!.text)
        claims["P35"] = claim("""{"id":"Q10"}""", ""","qualifiers":{"P582":[{}]}""") + "," + claim("""{"id":"Q11"}""")
        assertEquals("O presidente do Brasil é Antonio Meucci.", ask("quem é o presidente do Brasil?")!!.text)
    }

    @Test fun busyIsNotNotFound() {
        val none = object : Offline {
            override val hasWiki = false; override val hasModel = false; override val wikiDate = ""
            override fun search(title: String, words: String) = emptyList<Document>()
            override fun generate(system: String, user: String, limit: Int): String? = null
        }
        for (result in listOf(HttpResult(429, ""), HttpResult(503, "x"), HttpResult(200, """{"error":{"code":"cirrussearch-too-busy-error"}}""")))
            for (q in listOf("qual a capital da França?", "o que é inflação?")) {
                val text = Answers(RuntimeEnvironment.getApplication(), { null }, { _, _, _ -> result }, none, services = false, keep = { false }).ask(Question(q), Lang.PT, now).text
                assertTrue(text, "ocupada" in text && "Não encontrei" !in text)
            }
    }
}
