package ai.aquila.celular

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDateTime

/** Apagar e mudar lembretes pela conversa. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h892dp-420dpi")
class EditsTest {
    private val app = RuntimeEnvironment.getApplication()
    /** um sábado */
    private val now = LocalDateTime.of(2027, 1, 2, 10, 0)
    private lateinit var brain: Brain
    private val reminders get() = Reminders(app)

    @Before fun setUp() { Session.reset(1); fill() }

    private fun fill() {
        brain = Brain(app, Prefs(app), reminders)
        reminders.all().forEach { reminders.delete(it.id) }
        val every = DayOfWeek.entries.toSet()
        reminders.add("Pagar a conta de luz", now.withHour(15), emptySet())
        reminders.add("Ir ao dentista", LocalDateTime.of(2027, 1, 8, 9, 30), emptySet())
        reminders.add("Tomar remédio", now.withHour(20), every); reminders.add("Tomar remédio", now.plusDays(1).withHour(8), every)
        reminders.add("Academia", LocalDateTime.of(2027, 1, 4, 18, 0), setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        reminders.add("Ligar para a Ana", now.plusDays(1).withHour(11), emptySet())
        reminders.add("Ligar para o banco", LocalDateTime.of(2027, 1, 4, 10, 0), emptySet())
    }

    private fun say(text: String) = brain.answer(text, now).text
    private fun texts() = reminders.all().map { it.text }
    private fun alarms() = shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.size

    @Test fun understandsEachPhrase() {
        val lines = javaClass.getResource("/lembretes.txt")!!.readText().lines().filter { '|' in it && !it.startsWith("#") }.map { it.split('|') }
        val wrong = lines.mapNotNull { (said, want) ->
            fill()
            val before = reminders.all().map { it.copy(id = 0) }.toSet()
            val got = say(said)
            val touched = reminders.all().map { it.copy(id = 0) }.toSet() != before
            val right = if (want == "-") !(Regex("^(?:Apag|Mud|Qual deles|Não achei)").containsMatchIn(got)) && (!touched || said.startsWith("me lembra")) else got.startsWith(want) && touched == want.startsWith("Mudei")
            if (right) null else "$said => $got"
        }
        assertTrue("${wrong.size} de ${lines.size}:\n${wrong.joinToString("\n")}", wrong.isEmpty())
    }

    @Test fun deletesOnlyAfterYes() {
        val total = reminders.all().size
        say("cancela o dentista"); assertEquals("Tudo bem, não mexi em nada.", say("não"))
        say("cancela o dentista"); assertEquals("Tudo bem, não mexi em nada.", say("cancela"))
        say("cancela o dentista"); say("que horas são?"); say("sim")
        assertEquals("outro assunto desfaz a pergunta", total, reminders.all().size)
        assertEquals(total, alarms())
        for (yes in listOf("sim", "pode apagar", "apaga", "isso", "pode")) {
            fill(); say("cancela o dentista")
            // a pergunta continua quando o Android recria a tela
            brain = Brain(app, Prefs(app), reminders).apply { state = brain.state }
            assertEquals(yes, "Apaguei o lembrete: Ir ao dentista.", say(yes))
            assertEquals(total - 1, reminders.all().size); assertEquals("o aviso também sai", total - 1, alarms())
        }
        fill(); say("cancela o remédio das 8 da noite"); say("sim")
        assertEquals("o das 8 da manhã fica", listOf(8), reminders.all().filter { it.text == "Tomar remédio" }.map { it.at.hour })
        fill(); say("apaga todos os lembretes"); assertEquals("Apaguei 6 lembretes.", say("sim"))
        assertTrue(reminders.all().isEmpty())
        assertNotEquals("sem lembretes", "", say("apaga o lembrete do dentista")); assertTrue(reminders.all().isEmpty())
    }

    @Test fun asksWhichOne() {
        for ((pick, gone) in listOf("o segundo" to "Ligar para o banco", "1" to "Ligar para a Ana", "o do banco" to "Ligar para o banco", "Ana" to "Ligar para a Ana", "o de amanhã" to "Ligar para a Ana", "o último" to "Ligar para o banco", "o das 11" to "Ligar para a Ana")) {
            fill()
            assertEquals("Qual deles devo apagar?\n1. Ligar para a Ana, amanhã às 11:00\n2. Ligar para o banco, segunda, 04/01 às 10:00", say("apaga o lembrete de ligar"))
            assertEquals(pick, "Apaguei o lembrete: $gone.", say(pick))
            assertEquals(6, texts().size)
        }
        fill(); say("apaga o lembrete de ligar")
        assertTrue(say("o do mercado").startsWith("Não entendi qual. Qual deles"))
        assertEquals("Apaguei 2 lembretes.", say("os dois"))
        fill(); say("apaga o lembrete de ligar"); assertTrue(say("que horas são?").contains("10:00")); assertEquals(7, texts().size)
        fill(); say("muda o remédio para as 9")
        assertTrue(say("o da noite").startsWith("Mudei para todo dia às 21:00: Tomar remédio"))
        fill(); say("muda o remédio para as 9"); assertEquals("Mudei para todo dia às 21:00: Tomar remédio\nAntes era todo dia às 20:00.", say("o das 20h"))
        assertEquals(setOf(8, 21), reminders.all().filter { it.text == "Tomar remédio" }.map { it.at.hour }.toSet())
    }

    @Test fun changesInSteps() {
        say("muda o lembrete do dentista")
        assertEquals("Mudei para quinta, 07/01 às 15:00: Ir ao dentista\nAntes era sexta, 08/01 às 09:30.", say("quinta às 15h"))
        assertEquals("continua o assunto", "Mudei para quinta, 07/01 às 16:00: Ir ao dentista", say("muda para as 16h"))
        assertEquals(7, reminders.all().size); assertEquals(7, alarms())
        say("muda o lembrete do dentista"); say("cancela"); assertTrue("desistir não apaga", "Ir ao dentista" in texts())
        say("adia a academia para amanhã"); assertTrue("não perde a repetição", reminders.all().any { it.text == "Academia" && it.days.size == 2 })
        assertEquals("Mudei para toda semana: segunda, quarta às 19:00: Academia\nAntes era toda semana: segunda, quarta às 18:00.", say("para as 19h"))
        fill(); assertTrue("já passou" in say("muda a conta de luz para hoje às 8 da manhã")); assertEquals(15, reminders.all().first { "luz" in it.text }.at.hour)
    }

    @Test fun aNewReminderKeepsItsText() {
        say("me lembra amanhã às 9")
        say("cancelar o dentista")
        assertTrue(texts().toString(), "Cancelar o dentista" in texts()); assertTrue("Ir ao dentista" in texts())
    }
}
