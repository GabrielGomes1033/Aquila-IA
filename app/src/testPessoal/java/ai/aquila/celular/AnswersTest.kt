package ai.aquila.celular

import android.app.Application
import android.content.ContentValues
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AnswersTest {
    private lateinit var app: Application
    private val now = LocalDateTime.of(2026, 12, 29, 10, 0)
    private val keys = mutableMapOf(Secrets.GROQ to "groq-key", Secrets.TAVILY to "tavily-key")
    private val calls = mutableListOf<Triple<String, String?, String?>>()
    private var offline = false
    private var plan = """{"onde":"wikipedia","termos":"França","validade":"longa","depende":false}"""
    private var reply = "É **Paris** [1].\nFONTES: 1"
    private var largeCode = 200

    @Before fun setUp() { app = RuntimeEnvironment.getApplication(); Session.reset(1) }

    private val http = Http { url, bearer, json ->
        calls += Triple(url, bearer, json)
        if (offline) throw IOException()
        fun chat(text: String) = JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", text)))).toString()
        when {
            "groq" in url && JSONObject(json!!).getString("model") == Answers.SMALL && "planeja" in json -> HttpResult(200, chat(plan))
            "groq" in url && Answers.LARGE in json!!.replace("\\/", "/") -> HttpResult(largeCode, if (largeCode == 200) chat(reply) else "{}")
            "groq" in url -> HttpResult(200, chat(reply))
            "wikipedia" in url -> HttpResult(200, """{"query":{"pages":[{"index":2,"title":"Paris","fullurl":"https://pt.wikipedia.org/wiki/Paris","extract":"x"},{"index":1,"title":"França","fullurl":"https://pt.wikipedia.org/wiki/Fran%C3%A7a","extract":"Capital: Paris"}]}}""")
            "tavily" in url -> HttpResult(200, """{"results":[{"title":"Jornal","url":"https://jornal.example/a","content":"Notícia"},{"title":"Ruim","url":"javascript:alert(1)","content":"x"}]}""")
            "geocoding" in url -> HttpResult(200, if ("Nenhures" in url) "{}" else """{"results":[{"name":"Curitiba","latitude":-25.4,"longitude":-49.2}]}""")
            else -> HttpResult(200, """{"current":{"temperature_2m":20.4,"apparent_temperature":19.6,"weather_code":0},"daily":{"time":["2026-12-29","2026-12-30"],"weather_code":[0,61],"temperature_2m_max":[25.0,22.0],"temperature_2m_min":[14.0,13.0],"precipitation_probability_max":[5,80]}}""")
        }
    }

    private val answers by lazy { Answers(app, { keys[it] }, http) }
    private fun ask(text: String, at: LocalDateTime = now, fresh: Boolean = false) = answers.ask(Question(text, fresh), Lang.PT, at)

    @Test fun answersWithSourceAndSaves() {
        val first = ask("Qual é a capital da França?")
        assertEquals("É Paris.", first.text)
        assertEquals("https://pt.wikipedia.org/wiki/Fran%C3%A7a", first.sources.single().url)
        val before = calls.size
        val second = ask("qual a capital da frança")
        assertEquals("É Paris.", second.text)
        assertEquals("veio do banco", before, calls.size)
        assertTrue(second.note!!.startsWith("Salvo em 29/12/2026"))
        ask("capital da França", fresh = true)
        assertTrue(calls.size > before)
    }

    @Test fun stopsBetweenSteps() {
        var stop = false
        var sent = 0
        val answers = Answers(app, { keys[it] }, { url, bearer, json -> sent++; stop = true; http.send(url, bearer, json) })
        assertThrows(java.util.concurrent.CancellationException::class.java) { answers.ask(Question("capital da França"), Lang.PT, now) { stop } }
        assertEquals("nada mais é enviado", 1, sent)
        assertTrue(SavedAnswers(app).all().isEmpty() && answers.recent.isEmpty())
        // parar também não cai no modo offline
        stop = false
        val broken = Answers(app, { keys[it] }, { _, _, _ -> stop = true; throw java.io.IOException() })
        assertThrows(java.util.concurrent.CancellationException::class.java) { broken.ask(Question("capital da França"), Lang.PT, now) { stop } }
    }

    @Test fun keyIsCheckedOnlyWithItsService() {
        val seen = mutableListOf<String>()
        fun check(name: String, code: Int) = Secrets.check(name, "k") { url, bearer, _ -> seen += "$url $bearer"; HttpResult(code, "") }
        assertEquals(listOf(true, false, null), listOf(check(Secrets.GROQ, 200), check(Secrets.TAVILY, 401), check(Secrets.GROQ, 500)))
        assertEquals(listOf("https://api.groq.com/openai/v1/models k", "https://api.tavily.com/usage k"), seen.take(2))
        assertNull(Secrets.check(Secrets.GROQ, "k") { _, _, _ -> throw java.io.IOException() })
    }

    @Test fun canAnswerWithoutSaving() {
        val answers = Answers(app, { keys[it] }, http, keep = { false })
        assertEquals("É Paris.", answers.ask(Question("Qual é a capital da França?"), Lang.PT, now).text)
        assertTrue(SavedAnswers(app).all().isEmpty())
    }

    @Test fun expiredAnswerIsRefreshedOnlineAndKeptOffline() {
        ask("capital da França")
        val later = now.plusDays(31)
        offline = true
        val old = ask("capital da França", later)
        assertEquals("É Paris.", old.text)
        assertTrue("Não consegui acessar a internet" in old.note!! && "29/12/2026" in old.note!!)
        offline = false
        reply = "Paris, ainda.\nFONTES: 1"
        assertEquals("Paris, ainda.", ask("capital da França", later).text)
    }

    @Test fun newsExpireSoonAndUnsafeLinksAreDropped() {
        plan = """{"onde":"noticias","termos":"eleição","validade":"longa","depende":false}"""
        reply = "Aconteceu.\nFONTES: 1, 2"
        assertEquals(listOf("https://jornal.example/a"), ask("notícias da eleição").sources.map { it.url })
        val before = calls.size
        ask("notícias da eleição", now.plusHours(4))
        assertTrue(calls.size > before)
    }

    @Test fun keysGoOnlyToTheirService() {
        plan = """{"onde":"web","termos":"dólar","validade":"curta","depende":false}"""
        ask("quanto está o dólar")
        ask("capital da França")
        for ((url, bearer, _) in calls) assertEquals(url, when { "groq" in url -> "groq-key"; "tavily" in url -> "tavily-key"; else -> null }, bearer)
    }

    @Test fun withoutWebKeyUsesWikipediaAndWarns() {
        keys.remove(Secrets.TAVILY)
        plan = """{"onde":"web","termos":"França","validade":"curta","depende":false}"""
        assertTrue("desatualizado" in ask("presidente da França").note!!)
    }

    @Test fun followUpsAndUnsourcedAnswersAreNotSaved() {
        ask("capital da França")
        plan = """{"onde":"wikipedia","termos":"Paris","validade":"longa","depende":true}"""
        ask("e quantos habitantes tem?")
        assertTrue("a conversa foi enviada", "capital da Fran" in calls.last().third!!)
        plan = """{"onde":"nada","termos":"","validade":"longa","depende":false}"""
        reply = "Bom dia!\nFONTES: nenhuma"
        assertNull(ask("bom dia").note)
        assertEquals(1, SavedAnswers(app).all().size)
    }

    @Test fun quotaBadPlanAndMissingKey() {
        largeCode = 429
        assertEquals("É Paris.", ask("capital da França").text)
        largeCode = 401
        assertTrue("chave" in ask("capital da Itália").text)
        largeCode = 200
        plan = "não sei"
        assertEquals("É Paris.", ask("capital da Espanha").text)
        keys.clear()
        assertTrue("Groq" in ask("capital do Peru").text)
        offline = true
        keys[Secrets.GROQ] = "x"
        assertTrue("internet" in ask("capital do Chile").text)
    }

    @Test fun weather() {
        keys.clear()
        fun report(text: String, city: String) = answers.ask(Question(text, city = city), Lang.PT, now)
        assertEquals("Hoje em Curitiba: céu limpo, mínima de 14° e máxima de 25°, 5% de chance de chuva. Agora faz 20°, com sensação de 20°.", report("como está o tempo", "Curitiba").text)
        assertEquals("Amanhã em Curitiba: chuva, mínima de 13° e máxima de 22°, 80% de chance de chuva.", report("vai chover amanhã", "Curitiba").text)
        assertTrue("Não encontrei" in report("tempo", "Nenhures").text)
    }

    @Test fun savedForecastDoesNotCrossMidnight() {
        fun report(text: String, at: LocalDateTime) = answers.ask(Question(text, city = "Curitiba"), Lang.PT, at).text
        assertTrue(report("vai chover amanhã", now.withHour(23).withMinute(50)).startsWith("Amanhã"))
        assertTrue(report("clima", now.plusDays(1).withHour(0).withMinute(10)).startsWith("Hoje"))
    }

    @Test fun weatherQuestionsAndCities() {
        for (yes in listOf("vai chover amanhã?", "previsão do tempo de amanhã", "como está o tempo hoje", "qual a temperatura em Curitiba", "what's the weather in London", "will it rain tomorrow")) assertTrue(yes, Weather.matches(yes))
        for (no in listOf("quanto tempo dura um filme", "qual a temperatura do sol", "como o tempo passa rápido", "qual o clima organizacional ideal", "capital da França")) assertFalse(no, Weather.matches(no))
        assertEquals("Curitiba", Weather.cityIn("vai chover amanhã em Curitiba?"))
        assertEquals("Rio de Janeiro", Weather.cityIn("previsão do tempo para o Rio de Janeiro".replace("o Rio", "Rio")))
        assertEquals("Santos", Weather.cityIn("previsão do tempo de Santos"))
        assertNull(Weather.cityIn("previsão do tempo de amanhã"))
        assertEquals("London", Weather.cityIn("what's the weather in London"))
    }

    @Test fun brainRoutesQuestions() {
        val brain = Brain(app, Prefs(app), Reminders(app))
        assertEquals("quem inventou o telefone?", brain.answer("quem inventou o telefone?", now).question!!.text)
        assertTrue(brain.answer("pesquisa de novo", now).question!!.fresh)
        assertEquals("buracos negros", brain.answer("pesquisa sobre buracos negros", now).question!!.text)
        assertTrue(brain.answer("vai chover amanhã?", now).asks)
        val weather = brain.answer("em Curitiba", now).question!!
        assertEquals("Curitiba", weather.city)
        assertEquals("vai chover amanhã?", weather.text)
        // a cidade só fica guardada depois que a previsão a encontra
        assertTrue(weather.newCity)
        assertNull(Prefs(app).city)
        assertNull(brain.answer("que horas são", now).question)
    }

    @Test fun upgradeKeepsReminders() {
        app.openOrCreateDatabase("aquila.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, at TEXT NOT NULL, days TEXT NOT NULL)")
            db.insert("reminders", null, ContentValues().apply { put("text", "Antigo"); put("at", now.toString()); put("days", "") })
            db.version = 1
        }
        assertEquals("Antigo", Reminders(app).all().single().text)
        assertTrue(SavedAnswers(app).all().isEmpty())
        assertTrue(Habits(app).all().isEmpty())
    }
}
