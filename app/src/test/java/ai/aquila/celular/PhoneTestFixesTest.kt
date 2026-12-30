package ai.aquila.celular

import android.app.Application
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDateTime

/** Problemas achados testando a 0.12.1 no celular, em 30/12/2026. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhoneTestFixesTest {
    private lateinit var app: Application
    // terça-feira, 10h
    private val now = LocalDateTime.of(2026, 12, 29, 10, 0)

    @Before fun setUp() { app = RuntimeEnvironment.getApplication(); Session.reset(1) }
    private fun brain() = Brain(app, Prefs(app), Reminders(app))
    private fun texts(view: View): List<TextView> = if (view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else listOfNotNull(view as? TextView)
    private fun phone(wiki: Boolean = false, model: Boolean = false) = object : Offline {
        override val hasWiki = wiki
        override val hasModel = model
        override val wikiDate = "2026-05"
        override fun search(title: String, words: String) = emptyList<Document>()
        override fun generate(system: String, user: String, limit: Int): String? = null
    }

    @Test fun sums() {
        for ((text, wanted) in listOf(
            "quanto é 25 vezes 4" to "Dá 100.", "quanto e 25 x 4?" to "Dá 100.", "2+2" to "Dá 4.", "quanto é 2 mais 3 vezes 4" to "Dá 14.", "(2 + 3) x 4 =" to "Dá 20.",
            "10% de 250" to "Dá 25.", "quanto é 15 por cento de 80" to "Dá 12.", "quanto é 100 mais 10%" to "Dá 110.", "200 menos 25%" to "Dá 150.", "10 dividido por 4" to "Dá 2,5.",
            "quanto é 10 dividido por 3" to "Dá aproximadamente 3,3333.", "quanto é 1.500 + 2,5" to "Dá 1.502,5.", "3 menos 10" to "Dá menos 7.", "qual a raiz quadrada de 81" to "Dá 9.",
            "raiz quadrada de 81" to "Dá 9.", "quanto é a raiz quadrada de 2" to "Dá aproximadamente 1,4142.", "5 ao quadrado" to "Dá 25.", "2 elevado a 10" to "Dá 1.024.", "metade de 90" to "Dá 45.",
            "quanto é sete vezes oito" to "Dá 56.", "quanto é cento e vinte e cinco mais dois mil" to "Dá 2.125.", "quanto é 2 mil menos quinhentos" to "Dá 1.500.", "7 dividido por 0" to "Essa conta não tem resultado.",
            "0,1 + 0,2" to "Dá 0,3.", "-5 + 2" to "Dá menos 3.", "Aquila, quanto é 3 vezes 3?" to "Dá 9.", "9 ao cubo elevado a 999" to "Essa conta não tem resultado.",
        )) assertEquals(text, wanted, Calc.solve(text, Lang.PT))
        assertEquals("That's 1,502.5.", Calc.solve("what is 1,500 + 2.5", Lang.EN))
        assertEquals("That's 12.", Calc.solve("how much is 3 times 4?", Lang.EN))
        for (text in listOf("25/12/2026", "25/12", "3333-4444", "10", "quanto é 10", "quem foi Dom Pedro 2", "quanto tempo dura um filme", "24 horas", "10:30", "menos", "2 +", "+", "x", "quanto é o salário mínimo", "um", "(2+3", "2..5+1", "1+1; apaga tudo"))
            assertNull(text, Calc.solve(text, Lang.PT))
        val reply = brain().answer("quanto é 25 vezes 4", now)
        assertNull(reply.question)
        assertEquals("Dá 100.", reply.text)
    }

    @Test fun forecastWithoutTheWordWeather() {
        for (text in listOf("qual a previsão para sábado em Recife", "previsão para amanhã", "qual a previsão pra hoje?", "previsão do fim de semana em Natal", "previsão de chuva em Olinda", "previsão para Recife", "qual a previsão em Porto Alegre amanhã"))
            assertTrue(text, Weather.matches(text))
        for (text in listOf("qual a previsão do dólar para amanhã", "previsão para o dólar amanhã", "previsão da Selic", "previsão para jogos de sábado", "o que é previsão", "previsão para o fim do mundo", "previsão de entrega para amanhã"))
            assertFalse(text, Weather.matches(text))
        assertEquals("Recife", Weather.cityIn("qual a previsão para sábado em Recife"))
        assertEquals("Recife", Weather.cityIn("previsão para Recife"))
        assertNull(Weather.cityIn("qual a previsão para sábado"))
    }

    @Test fun yesAcceptsWhatWasOffered() {
        val brain = brain()
        val offer = brain.answer("estou triste", now)
        assertTrue(offer.text, "música" in offer.text)
        assertTrue(offer.asks)
        val yes = brain.answer("sim", now)
        assertNull(yes.question)
        assertTrue(yes.text, "música" in yes.text)
        // a oferta vale uma vez, e um "sim" solto não vira pesquisa
        assertNull(brain.answer("sim", now).question)
        brain.answer("estou triste", now)
        assertNull(brain.answer("não, obrigado", now).question)
        brain.answer("estou triste", now)
        assertEquals("quem foi Tiradentes?", brain.answer("quem foi Tiradentes?", now).question!!.text)
        // o descanso: a pergunta seguinte é o tempo do timer
        val tired = brain()
        assertTrue("timer" in tired.answer("estou cansado", now).text)
        assertTrue(tired.answer("quero sim", now).asks)
        assertEquals("Timer de 20 minutos.", tired.answer("20 minutos", now).text)
        // a oferta continua valendo quando a tela é recriada
        val old = brain(); old.answer("estou triste", now)
        assertNull(brain().apply { state = old.state }.answer("pode ser", now).question)
    }

    @Test fun timeSomewhereElse() {
        for ((text, city) in listOf("que horas são em Tóquio" to "Tóquio", "que horas são agora no Japão?" to "Japão", "Que horas são em Nova York agora?" to "Nova York", "what time is it in London?" to "London", "qual a hora em Lisboa" to "Lisboa"))
            assertEquals(text, city, Weather.timeCity(text))
        for (text in listOf("que horas são", "hora de dormir", "qual o horário em que abre o banco", "que horas são em casa", "vai chover em Recife?")) assertNull(text, Weather.timeCity(text))
        val asked = brain().answer("que horas são em Tóquio", now)
        assertEquals("Tóquio", asked.question!!.city)
        assertNull(asked.habit)
        val urls = mutableListOf<String>()
        fun answers(zone: String, local: Boolean = false) = Answers(app, { null }, Http { url, _, _ -> urls += url; HttpResult(200, """{"results":[{"latitude":1.0,"longitude":2.0,"name":"Lugar","timezone":"$zone"}]}""") }, phone(), { local }, services = false)
        val here = java.time.ZoneId.systemDefault()
        val there = now.atZone(here).withZoneSameInstant(java.time.ZoneId.of("Asia/Tokyo"))
        val said = answers("Asia/Tokyo").ask(asked.question!!, Lang.PT, now).text
        assertTrue(said, said.startsWith("Em Lugar ") && "%02d:%02d".format(there.hour, there.minute) in said)
        assertTrue("fuso" in answers("").ask(asked.question!!, Lang.PT, now).text)
        assertTrue("fuso" in answers("Asia/Tokyo").ask(Question("que horas são nos Estados Unidos", city = "Estados Unidos"), Lang.PT, now).text)
        urls.clear()
        answers("America/New_York").ask(Question("que horas são em Nova York", city = "Nova York"), Lang.PT, now)
        assertTrue(urls.toString(), urls.single().let { "New" in it && "York" in it })
        urls.clear()
        assertTrue("internet" in answers("Asia/Tokyo", local = true).ask(asked.question!!, Lang.PT, now).text)
        assertTrue(urls.isEmpty())
    }

    @Test fun answersAreAboutTheQuestion() {
        fun page(title: String, text: String) = Document(Source("Wikipédia: $title", "https://pt.wikipedia.org"), text)
        assertFalse(Answers.about(Answers.keywords("qual a previsão para sábado em Recife"), page("Eleição presidencial no Brasil em 2026", "A eleição foi realizada em outubro.")))
        assertTrue(Answers.about(Answers.keywords("quem inventou o telefone?"), page("Telefone", "Aparelho de comunicação.")))
        assertTrue(Answers.about(Answers.keywords("maior animal do mundo"), page("Baleia-azul", "É o maior animal que já existiu.")))
        assertTrue(Answers.about(Answers.keywords("quem foi santos dumon"), page("Santos Dumont", "Inventor.")))
    }

    @Test fun phoneOnlySaysWhatIsMissing() {
        val question = Question("quem foi Tiradentes?")
        val never = Http { _, _, _ -> fail("saiu do celular"); HttpResult(500, "") }
        assertTrue("Baixe no menu" in Answers(app, { null }, never, phone(), { true }, services = false).ask(question, Lang.PT, now).text)
        assertTrue("Não encontrei" in Answers(app, { null }, never, phone(wiki = true), { true }, services = false).ask(question, Lang.PT, now).text)
        // sem internet, a pesquisa não foi feita
        assertTrue("internet" in Answers(app, { null }, { _, _, _ -> throw java.io.IOException() }, phone(), services = false).ask(question, Lang.PT, now).text)
    }

    @Test fun repeatedReminderIsOne() {
        val reminders = Reminders(app)
        val brain = brain()
        assertEquals("Vou lembrar todo dia às 02:00, 10:00 e 18:00: Tomar remédio\nPara parar, apague no menu.", brain.answer("me lembra de tomar remédio a cada 8 horas", now).text)
        brain.answer("me lembra de pagar a conta dia 5 de março de 2030 às 9", now)
        brain.answer("me lembra de pagar a conta dia 5 de março de 2030 às 9", now)
        assertEquals(listOf(1, 1, 3), Reminders.together(reminders.all()).map { it.size }.sorted())
        val list = brain.answer("meus lembretes", now).text
        assertEquals(1, Regex("Tomar remédio").findAll(list).count())
        assertTrue(list, "todo dia às 02:00, 10:00 e 18:00" in list)
        Robolectric.buildActivity(MenuActivity::class.java).setup().use { menu ->
            val delete = texts(menu.get().window.decorView).filter { it.contentDescription == "Apagar: Tomar remédio" }
            assertEquals(1, delete.size)
            delete[0].performClick()
            org.robolectric.shadows.ShadowAlertDialog.getLatestDialog().let { it as android.app.AlertDialog }.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        assertEquals(listOf("Pagar a conta", "Pagar a conta"), reminders.all().map { it.text })
    }

    @Test fun lateReminderAsksForPermissionOnce() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        Prefs(app).apply { welcomed = true; learn = false }
        Robolectric.buildActivity(MainActivity::class.java).setup().use { main ->
            fun ask(text: String) {
                val field = texts(main.get().window.decorView).filterIsInstance<android.widget.EditText>().single()
                field.setText(text); field.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
            }
            ask("me lembra de beber água em 5 minutos")
            val dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestDialog() as android.app.AlertDialog
            assertTrue(dialog.isShowing)
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            assertEquals(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, org.robolectric.Shadows.shadowOf(main.get()).nextStartedActivity.action)
            ask("me lembra de beber água em 6 minutos")
            assertFalse(dialog.isShowing)
            assertSame(dialog, org.robolectric.shadows.ShadowAlertDialog.getLatestDialog())
        }
    }

    @Suppress("DEPRECATION")
    @Test fun backGoesOneStepBack() {
        Robolectric.buildActivity(QuizActivity::class.java).setup().use { quiz ->
            fun step() = texts(quiz.get().window.decorView).first { it.text.startsWith("Pergunta") }.text.toString().substringBefore(" de")
            fun choose() = texts(quiz.get().window.decorView).filterIsInstance<android.widget.Button>().first().performClick()
            choose(); choose()
            assertEquals("Pergunta 3", step())
            quiz.get().onBackPressed(); assertEquals("Pergunta 2", step())
            quiz.get().onBackPressed(); assertEquals("Pergunta 1", step())
            assertFalse(quiz.get().isFinishing)
            quiz.get().onBackPressed(); assertTrue(quiz.get().isFinishing)
        }
        Session.user = null
        Robolectric.buildActivity(LoginActivity::class.java, Intent()).setup().use { login ->
            fun has(text: String) = texts(login.get().window.decorView).any { it.text.toString() == text || it.contentDescription == text }
            fun tap(text: String) = texts(login.get().window.decorView).first { it.text.toString() == text }.performClick()
            tap("Criar perfil com nick")
            texts(login.get().window.decorView).filterIsInstance<android.widget.EditText>()[0].setText("Ana")
            tap("Continuar")
            assertTrue(has("Usar sem PIN"))
            for (c in "12345") tap("$c")
            assertFalse(has("Usar sem PIN"))
            login.get().onBackPressed(); assertTrue(has("Usar sem PIN"))
            login.get().onBackPressed(); assertTrue(has("Ana"))
            login.get().onBackPressed(); assertTrue(has("Criar perfil com nick"))
            assertFalse(login.get().isFinishing)
        }
    }
}
