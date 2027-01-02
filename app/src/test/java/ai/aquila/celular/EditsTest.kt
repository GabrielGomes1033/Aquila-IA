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
            val right = if (want == "-") !(Regex("^(?:Apag|Mud|Qual deles|Não achei|Boa!)").containsMatchIn(got)) && (!touched || said.startsWith("me lembra")) else got.startsWith(want) && touched == Regex("^(?:Mudei|Só desta|Não vou|I won|Boa! Então)").containsMatchIn(want)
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
        fill(); assertTrue("já passou" in say("muda a conta de luz para hoje às 8 da manhã")); assertEquals(15, reminders.all().first { "luz" in it.text }.at.hour)
    }

    private fun academia() = reminders.all().filter { it.text == "Academia" }.map { it.at to it.days.size }.toSet()

    @Test fun changesOnlyOneTime() {
        val next = LocalDateTime.of(2027, 1, 6, 18, 0)
        assertEquals("Só desta vez, aviso amanhã às 18:00: Academia\nDepois continua toda semana: segunda, quarta às 18:00.", say("adia a academia para amanhã"))
        assertEquals("segunda foi pulada, quarta continua", setOf(now.plusDays(1).withHour(18) to 0, next to 2), academia()); assertEquals(8, alarms())
        fill(); say("pula a academia"); assertEquals(setOf(next to 2), academia()); assertEquals("nada a mais", 7, alarms())
        fill(); say("muda o lembrete da academia dessa vez"); say("para as 19h")
        assertEquals("a pergunta lembra que é só uma vez", setOf(LocalDateTime.of(2027, 1, 4, 19, 0) to 0, next to 2), academia())
        // às 10h10, o de todo dia às 9h30 acabou de tocar
        reminders.add("Água", now.plusDays(1).withHour(9).withMinute(30), DayOfWeek.entries.toSet())
        assertTrue(say("adia a água 15 minutos").startsWith("Só desta vez, aviso hoje às 10:15: Água"))
        assertEquals("o de amanhã não muda", setOf(now.plusMinutes(15), now.plusDays(1).withHour(9).withMinute(30)), reminders.all().filter { it.text == "Água" }.map { it.at }.toSet())
    }

    @Test fun skipsTheOneThatWasMovedToday() {
        fun pills() = reminders.all().filter { it.text == "Tomar vitamina" }.map { it.at to it.days.size }.toSet()
        val tomorrow = now.plusDays(1).withHour(20)
        for (phrase in listOf("hoje pula a vitamina", "pula a vitamina", "pula a vitamina de hoje", "cancela a vitamina só hoje", "não me lembra da vitamina hoje")) {
            fill(); reminders.add("Tomar vitamina", now.withHour(20), DayOfWeek.entries.toSet())
            say("muda a vitamina só hoje para as 22h")
            assertEquals(setOf(now.withHour(22) to 0, tomorrow to 7), pills())
            assertEquals(phrase, "Não vou avisar hoje às 22:00: Tomar vitamina.\nO próximo aviso é amanhã às 20:00.", say(phrase))
            assertEquals("o de todo dia fica", setOf(tomorrow to 7), pills()); assertEquals(8, alarms())
        }
        fill(); reminders.add("Tomar vitamina", now.withHour(20), DayOfWeek.entries.toSet()); say("muda a vitamina só hoje para as 22h")
        assertTrue("sem dizer que é só hoje, pergunta qual", say("cancela a vitamina").startsWith("Qual deles devo apagar?"))
        // com nomes diferentes, continua perguntando
        fill(); reminders.add("Tomar vitamina", now.withHour(20), DayOfWeek.entries.toSet())
        assertTrue(say("hoje pula o lembrete de tomar").startsWith("Qual deles devo pular?\n"))
        assertEquals("Não vou avisar hoje às 20:00: Tomar vitamina.\nO próximo aviso é amanhã às 20:00.", say("o da vitamina"))
        assertEquals(setOf(tomorrow to 7), pills())
    }

    @Test fun whatIsDoneStopsRemindingToday() {
        fun pills() = reminders.all().filter { it.text == "Tomar remédio" }.map { it.at }.toSet()
        fun at(hour: Int, minute: Int, text: String) = brain.answer(text, now.withHour(hour).withMinute(minute)).text
        val night = now.withHour(20); val morning = now.plusDays(1).withHour(8)
        // logo depois do aviso das 8, o das 20 tem de continuar
        for ((h, m) in listOf(8 to 5, 10 to 0, 14 to 30, 17 to 50)) { fill(); assertEquals("Boa! O próximo aviso continua hoje às 20:00: Tomar remédio.", at(h, m, "já tomei o remédio")); assertEquals(setOf(night, morning), pills()) }
        fill(); assertEquals("Boa! Então não aviso hoje às 20:00: Tomar remédio.\nO próximo aviso é amanhã às 08:00.", at(19, 30, "já tomei o remédio"))
        assertEquals(setOf(night.plusDays(1), morning), pills()); assertEquals(7, alarms())
        assertEquals("repetir não pula outro", "Boa! O próximo aviso continua amanhã às 08:00: Tomar remédio.", at(19, 31, "já tomei o remédio"))
        // adiado, e depois feito
        fill(); at(20, 0, "oi"); reminders.all().filter { it.at == night }.forEach { reminders.skip(it) }; reminders.snooze("Tomar remédio", night)
        assertTrue(at(20, 5, "já tomei o remédio").startsWith("Boa! Então não aviso hoje às 20:10")); assertEquals(setOf(night.plusDays(1), morning), pills())
        fill(); say("já paguei a conta de luz"); assertEquals("Apaguei o lembrete: Pagar a conta de luz.", say("sim")); assertEquals(6, reminders.all().size)
        fill(); say("já paguei a conta de luz"); say("não"); assertEquals(7, reminders.all().size)
        fill(); reminders.add("Ligar para a Ana Paula", now.withHour(17), emptySet()); assertTrue(say("já liguei para a Ana").startsWith("Boa! Qual deles você já fez?"))
        assertTrue(say("a Ana Paula").startsWith("Boa! Tiro este lembrete da lista? Ligar para a Ana Paula")); say("pode tirar"); assertEquals(7, reminders.all().size)
    }

    @Test fun postponesAgain() {
        reminders.add("Água", now.plusDays(1).withHour(9).withMinute(55), DayOfWeek.entries.toSet())
        // adiado pelo botão do aviso
        reminders.snooze("Água", now)
        for (phrase in listOf("adia a água mais 10 minutos", "adia mais 10 minutos", "adia 10 minutos")) {
            val before = reminders.all().single { it.text == "Água" && it.days.isEmpty() }.at
            assertTrue(phrase + say(phrase), reminders.all().single { it.text == "Água" && it.days.isEmpty() }.at == before.plusMinutes(10))
        }
        assertEquals("o de todo dia não muda", now.plusDays(1).withHour(9).withMinute(55), reminders.all().single { it.text == "Água" && it.days.isNotEmpty() }.at)
        fill(); say("me lembra de sair às 16h"); assertTrue(say("adia mais 10 minutos").startsWith("Mudei para hoje às 16:10: Sair"))
        fill(); assertTrue("sem saber qual, pergunta", say("adia 10 minutos").startsWith("Qual deles devo mudar?")); assertTrue(say("o da luz").startsWith("Mudei para hoje às 15:10"))
        // um que acabou de tocar
        fill(); assertTrue(brain.answer("adia 10 minutos", now.withHour(8).withMinute(2)).text.startsWith("Só desta vez, aviso hoje às 08:12: Tomar remédio"))
    }

    @Test fun theNotificationSaysItOnce() {
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val long = "Levar os documentos do carro para o despachante antes do almoço"
        for (text in listOf("Beber água", long)) reminders.fire(reminders.add(text, now, emptySet()).id, now)
        val shown = shadowOf(manager).allNotifications.map { n -> listOf("android.title", "android.text", "android.bigText").map { n.extras.getCharSequence(it)?.toString() } }.toSet()
        assertEquals(setOf(listOf("Beber água", null, null), listOf("Lembrete", long, long)), shown)
    }

    @Test fun buttonsOnTheNotification() {
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        fun press(text: String, button: String): android.app.Notification {
            val shown = shadowOf(manager).allNotifications.single { it.extras.getString("android.title") == text }
            val intent = shadowOf(shown.actions.single { it.title == button }.actionIntent).savedIntent
            ReminderReceiver().onReceive(app, intent)
            return shown
        }
        reminders.all().forEach { reminders.delete(it.id) }
        val real = LocalDateTime.now()
        reminders.fire(reminders.add("Uma vez", real, emptySet()).id, real)
        val daily = reminders.add("Todo dia", real.withSecond(0).withNano(0), DayOfWeek.entries.toSet())
        reminders.fire(daily.id, real)
        assertEquals(listOf("Feito", "Adiar 10 min"), press("Uma vez", "Adiar 10 min").actions.map { it.title.toString() })
        val again = reminders.all().single { it.text == "Uma vez" }
        assertTrue(again.days.isEmpty() && again.at >= real.plusMinutes(10) && again.at < real.plusMinutes(11))
        assertEquals("só o outro continua na tela", listOf("Todo dia"), shadowOf(manager).allNotifications.map { it.extras.getString("android.title") })
        press("Todo dia", "Feito")
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
        assertEquals("feito não apaga a repetição", listOf(daily.id), reminders.all().filter { it.text == "Todo dia" }.map { it.id })
        assertEquals(2, alarms())
    }

    @Test fun aNewReminderKeepsItsText() {
        say("me lembra amanhã às 9")
        say("cancelar o dentista")
        assertTrue(texts().toString(), "Cancelar o dentista" in texts()); assertTrue("Ir ao dentista" in texts())
    }
}
