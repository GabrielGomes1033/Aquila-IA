package ai.aquila.celular

import android.app.AlarmManager
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** O resumo do dia. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h892dp-420dpi")
class DayTest {
    private val app = RuntimeEnvironment.getApplication()
    /** um sábado */
    private val now = LocalDateTime.of(2027, 1, 2, 10, 0)
    private lateinit var brain: Brain

    @Before fun setUp() { Session.reset(1); brain = Brain(app, Prefs(app), Reminders(app)) }

    private fun say(text: String) = brain.answer(text, now)

    @Test fun recognizesTheRequest() {
        val today = now.toLocalDate()
        val lines = javaClass.getResource("/resumo.txt")!!.readText().lines().filter { '|' in it && !it.startsWith("#") }.map { it.split('|') }
        val wrong = lines.mapNotNull { (said, want) ->
            val got = (CommandParser(now).parse(said) as? Command.TellDay)?.day
            val expected = when (want) { "-" -> null; else -> today.plusDays(want.toLong()) }
            if (got == expected) null else "$said: $got"
        }
        assertTrue("${wrong.size} de ${lines.size}: $wrong", wrong.isEmpty())
    }

    @Test fun putsTheDayTogether() {
        val reminders = Reminders(app)
        reminders.add("Pagar a conta", now.withHour(15), emptySet())
        reminders.add("Remédio", now.withHour(20), DayOfWeek.entries.toSet()); reminders.add("Remédio", now.plusDays(1).withHour(8), DayOfWeek.entries.toSet())
        reminders.add("Academia", LocalDateTime.of(2027, 1, 4, 18, 0), setOf(DayOfWeek.MONDAY))
        reminders.add("Dentista", LocalDateTime.of(2027, 1, 8, 9, 30), emptySet())
        reminders.add("Atrasado", now.minusHours(2), emptySet())
        Notes(app).add("o aniversário da minha mãe é dia 2 de janeiro", now); Notes(app).add("minha comida favorita é lasanha", now)
        app.getSystemService(AlarmManager::class.java).setAlarmClock(AlarmManager.AlarmClockInfo(now.plusDays(1).withHour(7).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), null),
            android.app.PendingIntent.getActivity(app, 0, android.content.Intent(app, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE))
        val today = say("como está meu dia?")
        assertNull("sem cidade, responde na hora", today.question)
        assertEquals("""Hoje é sábado, 2 de janeiro.
Data especial: o aniversário da minha mãe é dia 2 de janeiro.
Você tem 3 lembretes:
• 08:00, Atrasado (não avisado)
• 15:00, Pagar a conta
• 20:00, Remédio
Para eu incluir o tempo, diga "lembra que eu moro em" e a sua cidade.""", today.text)
        val tomorrow = say("e amanhã?").text
        assertTrue(tomorrow, tomorrow.startsWith("Amanhã é domingo, 3 de janeiro.\nVocê tem 1 lembrete:\n• 08:00 e 20:00, Remédio\nPróximo alarme: 07:00."))
        assertTrue("segunda tem academia", "• 18:00, Academia" in say("o que eu tenho na segunda?").text)
        assertTrue("• 09:30, Dentista" in say("o que eu tenho na sexta?").text)
        assertEquals("nada mudou", 6, reminders.all().size)
    }

    @Test fun asksForTheForecastOfTheRightPlaceAndDay() {
        assertTrue(say("bom dia, como está meu dia?").text.startsWith("Bom dia! Hoje é sábado"))
        say("lembra que eu moro em Recife")
        val today = say("resumo do dia").question!!
        assertEquals("Recife", today.city); assertTrue(today.newCity)
        assertEquals("Hoje é sábado, 2 de janeiro.\nNenhum lembrete para hoje.", today.lead)
        assertEquals(listOf(now.toLocalDate()), Weather.days(today.text, now))
        Prefs(app).city = "Natal"
        assertEquals("Natal", say("resumo do dia").question!!.city)
        assertEquals(listOf(LocalDate.of(2027, 1, 3)), Weather.days(say("como vai ser meu dia amanhã?").question!!.text, now))
        assertEquals(listOf(LocalDate.of(2027, 1, 7)), Weather.days(say("o que eu tenho na quinta?").question!!.text, now))
        assertNull("não vira costume", say("resumo do dia").habit)
        Prefs(app).localOnly = true
        assertNull("só o celular: não procura o tempo", say("resumo do dia").question)
    }

    @Test fun findsTheDatesItWasTold() {
        fun on(text: String, month: Int, day: Int) = Day.dates(listOf(Note(text, now)), LocalDate.of(2027, month, day)).isNotEmpty()
        assertTrue(on("meu aniversário é 3/3", 3, 3)); assertTrue(on("nasci em 3/3/1990", 3, 3)); assertTrue(on("casei em primeiro de dezembro", 12, 1)); assertTrue(on("minha irmã faz aniversário em 12 de junho", 6, 12))
        assertFalse(on("meu aniversário é 3/3", 3, 4)); assertFalse(on("moro na rua 3 de março", 3, 3)); assertFalse(on("meu aniversário é em março", 3, 1))
    }
}
