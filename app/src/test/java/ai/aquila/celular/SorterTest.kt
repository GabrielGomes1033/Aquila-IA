package ai.aquila.celular

import android.app.Application
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** Conversa, pesquisa ou ação: as frases de resources/frases*.txt, como uma pessoa diria. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SorterTest {
    private lateinit var app: Application
    // quinta-feira, 10h
    private val now = LocalDateTime.of(2026, 12, 31, 10, 0)

    @Before fun setUp() { app = RuntimeEnvironment.getApplication(); Session.reset(1) }
    private fun brain() = Brain(app, Prefs(app).apply { city = "Santos" }, Reminders(app))

    private fun route(brain: Brain, text: String): String {
        val reply = brain.answer(text, now)
        val question = reply.question
        return when {
            question?.chat == true -> "CONVERSA"
            question?.city != null -> "TEMPO ${question.city}"
            question != null -> "PESQUISA ${question.text}"
            "pesquise" in reply.text -> "DUVIDA"
            SmallTalk.fixed(text, Lang.PT) != null -> "CONVERSA"
            else -> "ACAO ${reply.text}"
        }
    }

    private fun wrong(file: String): List<String> {
        val wrong = mutableListOf<String>()
        var want = ""
        for (line in javaClass.getResource("/$file")!!.readText().lines().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }) {
            if (line.startsWith("[")) { want = line.trim('[', ']'); continue }
            if (want == "CONTINUA") {
                val (talk, end) = line.split(" => ")
                val brain = brain()
                val got = talk.split(" | ").map { route(brain, it) }.last()
                if (!got.startsWith(end)) wrong += "[$end] $talk => $got"
            } else {
                val got = route(brain(), line)
                if (!got.startsWith(want) && !(want == "ACAO" && got.startsWith("TEMPO"))) wrong += "[$want] $line => $got"
            }
        }
        return wrong
    }

    @Test fun everydayPhrases() = assertEquals("", wrong("frases.txt").joinToString("\n"))
    @Test fun newPhrases() = assertEquals("", wrong("frases-novas.txt").joinToString("\n"))

    @Test fun nothingHappensBeforeYes() {
        val brain = brain()
        val offer = brain.answer("tenho dentista sexta às 15h", now)
        assertEquals("Quer que eu te lembre amanhã às 15:00? Dentista.", offer.text)
        assertTrue(offer.asks)
        assertTrue(Reminders(app).all().isEmpty())
        assertNull(brain.answer("não", now).question)
        assertTrue(Reminders(app).all().isEmpty())
        brain.answer("tenho dentista sexta às 15h", now)
        brain.answer("sim", now)
        assertEquals("Dentista", Reminders(app).all().single().text)
        // o alarme oferecido só abre o relógio depois do sim
        val alarm = brain()
        assertNull(alarm.answer("preciso acordar às 6 amanhã", now).open)
        assertEquals(6, alarm.answer("sim", now).open!!.getIntExtra(android.provider.AlarmClock.EXTRA_HOUR, -1))
    }

    @Test fun doubtAsksBeforeSearching() {
        val brain = brain()
        val doubt = brain.answer("muda tudo de lugar", now)
        assertTrue(doubt.text, doubt.asks && "pesquise" in doubt.text)
        assertEquals("muda tudo de lugar", brain.answer("sim", now).question!!.text)
        brain.answer("muda tudo de lugar", now)
        assertEquals("muda tudo de lugar", brain.answer("pesquisa", now).question!!.text)
        brain.answer("muda tudo de lugar", now)
        assertNull(brain.answer("não", now).question)
    }

    @Test fun lastReminderCanChange() {
        val reminders = Reminders(app)
        var brain = brain()
        brain.answer("me lembra de tomar remédio às 8 da noite", now)
        brain.answer("obrigada", now)
        // o assunto continua quando a tela é recriada
        brain = brain().apply { state = brain.state }
        assertEquals("Mudei para hoje às 21:00: Tomar remédio", brain.answer("muda para às 9", now).text)
        assertEquals("Mudei para amanhã às 21:00: Tomar remédio", brain.answer("melhor amanhã", now).text)
        assertEquals(now.plusDays(1).withHour(21), reminders.all().single().at)
        assertTrue("já passou" in brain.answer("muda para hoje às 8 da manhã", now).text)
        assertEquals(1, reminders.all().size)
        assertEquals("Cancelei o lembrete: Tomar remédio.", brain.answer("cancela", now).text)
        assertTrue(reminders.all().isEmpty())
        // com outro assunto no meio, "cancela" não apaga nada
        brain.answer("me lembra de sair às 15h", now)
        brain.answer("que horas são?", now)
        brain.answer("cancela", now)
        assertEquals(1, reminders.all().size)
    }

    @Test fun nextAlarm() {
        assertTrue("nenhum alarme" in brain().answer("quais são meus alarmes?", now).text)
        val at = now.plusDays(1).withHour(7).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        app.getSystemService(android.app.AlarmManager::class.java).setAlarmClock(android.app.AlarmManager.AlarmClockInfo(at, null),
            android.app.PendingIntent.getActivity(app, 0, android.content.Intent(app, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE))
        assertEquals("O próximo alarme é amanhã às 07:00.", brain().answer("que horas eu tenho que acordar?", now).text)
    }

    @Test fun smallTalkFitsTheMoment() {
        // conversa nunca chega à internet na edição da loja, nem quando não há modelo
        val answers = Answers(app, { null }, Http { url, _, _ -> fail(url); HttpResult(500, "") }, null, services = false)
        val said = (1..12).map { answers.ask(brain().answer("eu queria viajar mais", now).question!!, Lang.PT, now).text }
        assertTrue("varia", said.toSet().size >= 3)
        said.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
        repeat(6) {
            assertTrue("sinto muito" in SmallTalk.reply("meu cachorro morreu ontem", Lang.PT).lowercase())
            assertTrue(SmallTalk.reply("passei na prova", Lang.PT).let { "Parabéns" in it || "alegria" in it })
        }
        // não comemora o que não é bom, nem consola uma pergunta
        for (text in listOf("esqueci o aniversário da minha mãe", "não passei na prova", "não ganhei nada")) repeat(6) { assertFalse(text, SmallTalk.reply(text, Lang.PT).let { "Parabéns" in it || "alegria" in it || "boa!" in it }) }
        assertFalse("pesando" in SmallTalk.reply("o que você faz quando está sozinha?", Lang.PT))
        assertTrue("brigada" in (1..2).joinToString { SmallTalk.reply("você é muito engraçada", Lang.PT) })
        assertEquals("Fui criada pela Aquila Technology, para ajudar no dia a dia pelo celular.", brain().answer("quem te criou?", now).text)
        // "outra" pede mais uma da mesma coisa
        val brain = brain()
        brain.answer("me conta uma curiosidade", now)
        assertEquals("me conta uma curiosidade", brain.answer("outra", now).question!!.text)
    }
}
