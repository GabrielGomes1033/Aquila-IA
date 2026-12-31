package ai.aquila.celular

import android.app.Application
import android.speech.tts.TextToSpeech
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.LocalDate
import java.time.LocalDateTime

/** Problemas achados na auditoria de 30/12/2026. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CorrectionsTest {
    private lateinit var app: Application
    // terça-feira, 10h
    private val now = LocalDateTime.of(2026, 12, 29, 10, 0)

    @Before fun setUp() { app = RuntimeEnvironment.getApplication(); Session.reset(1) }
    private fun brain() = Brain(app, Prefs(app), Reminders(app))

    /** Oito dias a partir de [first], com 10 a 20 graus. */
    private fun sky(first: LocalDate, time: String? = null, known: Boolean = true) = Http { url, _, _ ->
        fun list(value: Any) = JSONArray(List(8) { value })
        HttpResult(200, if ("geocoding" in url) (if (known) """{"results":[{"latitude":1.0,"longitude":2.0,"name":"Recife"}]}""" else "{}") else JSONObject()
            .put("current", JSONObject().put("time", time).put("temperature_2m", 15).put("apparent_temperature", 15).put("weather_code", 0))
            .put("daily", JSONObject().put("time", JSONArray(List(8) { first.plusDays(it.toLong()).toString() })).put("weather_code", list(0))
                .put("temperature_2m_max", list(20)).put("temperature_2m_min", list(10)).put("precipitation_probability_max", list(5))).toString())
    }
    private fun forecast(text: String, at: LocalDateTime = now, http: Http = sky(at.toLocalDate())) = Weather(http).report(text, "Recife", Lang.PT, at)!!

    @Test fun forecastUsesTheRightDay() {
        assertTrue(forecast("vai chover sábado?").startsWith("Sábado em Recife"))
        assertEquals("Sábado em Recife: céu limpo, mínima de 10° e máxima de 20°, 5% de chance de chuva. Domingo: céu limpo, mínima de 10° e máxima de 20°, 5% de chance de chuva.", forecast("vai chover no fim de semana?"))
        assertTrue(forecast("vai chover no fim de semana?", now.plusDays(5)).let { it.startsWith("Hoje") && "Sábado" !in it })
        assertEquals(7, Regex("céu limpo").findAll(forecast("previsão do tempo na próxima semana")).count())
        // 22h aqui, 10h do dia seguinte em Tóquio
        assertTrue(forecast("como está o tempo", now.withHour(22), sky(LocalDate.of(2026, 12, 30), "2026-12-30T10:00")).startsWith("Hoje em Recife"))
    }

    @Test fun citiesAreNotDaysNorVerbs() {
        for (text in listOf("vai chover no fim de semana?", "previsão do tempo na próxima semana", "como está o tempo para viajar?", "vai chover sábado?")) { assertTrue(text, Weather.matches(text)); assertNull(text, Weather.cityIn(text)) }
        assertEquals("Recife", Weather.cityIn("vai chover em Recife no fim de semana?"))
        assertEquals("Santo Domingo", Weather.cityIn("como está o tempo em Santo Domingo?"))
        assertEquals("São Paulo", Weather.cityIn("vai chover em São Paulo na semana que vem?"))
        for (text in listOf("como economizar tempo", "como aproveitar melhor o tempo?", "como funciona a máquina do tempo", "qual o clima do deserto do Saara?", "qual o melhor clima para plantar tomate?")) assertFalse(text, Weather.matches(text))
        for (text in listOf("como vai estar o tempo amanhã", "qual é o clima hoje", "qual o clima de Curitiba hoje?", "tempo em Recife", "clima")) assertTrue(text, Weather.matches(text))
        assertTrue("dia" in brain().answer("vai chover no feriado?", now).text)
    }

    @Test fun cityIsKeptOnlyWhenItExists() {
        val brain = brain()
        assertTrue(brain.answer("vai chover hoje?", now).asks)
        val other = brain.answer("quem foi Pelé?", now).question!!
        assertEquals("quem foi Pelé?", other.text); assertNull(other.city)

        brain.answer("vai chover hoje?", now)
        assertNull("desistir", brain.answer("deixa pra lá", now).question)
        brain.answer("vai chover hoje?", now)
        val pará = brain.answer("Pará", now).question!!
        assertEquals("Pará", pará.city)

        fun ask(known: Boolean) = Answers(app, { null }, sky(now.toLocalDate(), known = known), onCity = { Prefs(app).city = it }).ask(pará, Lang.PT, now)
        assertTrue("Não encontrei" in ask(false).text)
        assertNull(Prefs(app).city)
        ask(true)
        assertEquals("Pará", Prefs(app).city)
    }

    @Test fun incompleteRequestCanBeDroppedOrFinished() {
        val brain = brain()
        for (no in listOf("não precisa mais", "cancela", "esquece", "não, obrigado", "deixa")) {
            brain.answer("me lembra de pagar a conta", now)
            val reply = brain.answer(no, now)
            assertNull(no, reply.question); assertFalse(no, reply.asks)
            // o pedido não volta depois
            brain.answer("amanhã às 9 e meia", now)
            assertTrue(no, Reminders(app).all().isEmpty())
        }
        brain.answer("me lembra de pagar a conta", now)
        assertTrue(brain.answer("semana que vem", now).asks)
        assertEquals("Vou lembrar sábado, 02/01 às 09:00: Pagar a conta", brain.answer("sábado", now).text)
        brain.answer("me lembra de pagar a conta", now)
        assertEquals("quem inventou o telefone", brain.answer("quem inventou o telefone", now).question!!.text)
    }

    @Test fun everyEightHoursMakesDailyReminders() {
        val reply = brain().answer("me lembra de tomar remédio a cada 8 horas", now)
        assertEquals("Vou lembrar todo dia às 02:00, 10:00 e 18:00: Tomar remédio\nPara parar, apague no menu.", reply.text)
        val all = Reminders(app).all()
        assertEquals(listOf(now.withHour(18), now.plusDays(1).withHour(2), now.plusDays(1)), all.map { it.at })
        assertTrue(all.all { it.days.size == 7 && it.text == "Tomar remédio" })
    }

    @Test fun emergencyIsNotSmallTalk() {
        val reply = brain().answer("estou com dor no peito", now)
        assertNull(reply.question); assertTrue("192" in reply.text)
    }

    @Test fun hugeSourceNumberDoesNotBreakTheAnswer() {
        val phone = object : Offline {
            override val hasWiki = true; override val hasModel = true; override val wikiDate = "2026-05"
            override fun search(title: String, words: String) = listOf(Document(Source("X", "https://pt.wikipedia.org/wiki/X"), "Texto."))
            override fun generate(system: String, user: String, limit: Int) = if (limit < 100) "X" else "Resposta.\nFONTES: 1, 20261229101530"
        }
        val answer = Answers(app, { null }, { _, _, _ -> throw java.io.IOException() }, phone, { true }).ask(Question("quem foi X"), Lang.PT, now)
        assertEquals("Resposta.", answer.text); assertEquals(1, answer.sources.size)
    }

    @Test fun newNameIsSpoken() {
        val profile = Profiles(app).create("Maria", null)
        Session.enter(app, profile)
        Prefs(app).style = Style(name = "Maria")
        Profiles(app).rename(profile.id, "Joana", "joana")
        assertTrue("Joana" in brain().answer("oi", now).text)
        // quem não quis ser chamado pelo nome continua sem ele
        Prefs(app).style = Style(name = null)
        Profiles(app).rename(profile.id, "Ana", "ana")
        assertNull(Prefs(app).style!!.name)
    }

    @Test fun changingTheClockDoesNotShortenTheWait() {
        val profiles = Profiles(app)
        val ana = profiles.create("Ana", "12345")
        repeat(5) { profiles.check(ana.id, "00000") }
        assertEquals(30, profiles.wait(ana.id))
        android.provider.Settings.Global.putInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 9)
        assertEquals("religar recomeça a espera", 25, profiles.wait(ana.id, 5_000))
    }

    @Test fun withoutSpeechEngineTheScreenIsReleased() {
        var ended = 0
        val voice = Voice(app, object : Voice.Events {
            override fun onPartial(text: String) = Unit
            override fun onHeard(text: String) = Unit
            override fun onListenEnd(message: String?) = Unit
            override fun onSpeakEnd() { ended++ }
        }, { null }, Prefs(app), { false })
        shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.ERROR)
        ShadowLooper.idleMainLooper()
        voice.speak("Pronto.", Lang.PT)
        ShadowLooper.idleMainLooper()
        assertEquals(1, ended)
    }

    @Test fun waitingDownloadSaysTheRealReason() {
        assertEquals(Hold.WIFI, Packs.hold(0, onWifi = false, hot = true))
        assertEquals(Hold.HOT, Packs.hold(0, onWifi = true, hot = true))
        assertEquals(Hold.RETRY, Packs.hold(android.app.DownloadManager.PAUSED_WAITING_TO_RETRY, onWifi = true, hot = false))
        assertEquals(Hold.QUEUE, Packs.hold(0, onWifi = true, hot = false))
        // um download pendente, com o celular quente, no caminho completo
        val manager = app.getSystemService(android.app.DownloadManager::class.java)
        val id = manager.enqueue(android.app.DownloadManager.Request(android.net.Uri.parse("https://example.com/voz")))
        app.getSharedPreferences("packs", 0).edit().putLong("model.download", id).commit()
        val network = shadowOf(app.getSystemService(android.net.ConnectivityManager::class.java))
        network.setDefaultNetworkActive(true)
        val active = app.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork
        val good = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        shadowOf(good).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        shadowOf(good).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        network.setNetworkCapabilities(active, good)
        val power = shadowOf(app.getSystemService(android.os.PowerManager::class.java))
        power.setCurrentThermalStatus(android.os.PowerManager.THERMAL_STATUS_MODERATE)
        assertEquals(PackState.Waiting(Hold.HOT), Packs(app).state(Packs.MODEL))
        power.setCurrentThermalStatus(android.os.PowerManager.THERMAL_STATUS_NONE)
        assertEquals(PackState.Waiting(Hold.QUEUE), Packs(app).state(Packs.MODEL))
    }

    @Test fun oldDownloadedVoiceIsErased() {
        val copy = java.io.File(app.getExternalFilesDir(null), "voice.onnx").apply { writeText("x") }
        val store = app.getSharedPreferences("packs", 0)
        store.edit().putString("voice.file", "voice.onnx").putString("model.file", "model.litertlm").commit()
        Packs(app).dropOldVoice()
        assertFalse(copy.exists())
        assertEquals(setOf("model.file"), store.all.keys)
    }

    @Test fun graphicsChipSurvivesOneFailure() {
        assertEquals(listOf("ok", "ok", "no", "no", "no"), listOf(PhoneOffline.afterFailure("ok", 1), PhoneOffline.afterFailure("ok", 2), PhoneOffline.afterFailure("ok", 3), PhoneOffline.afterFailure("trying", 1), PhoneOffline.afterFailure(null, 1)))
    }
}
