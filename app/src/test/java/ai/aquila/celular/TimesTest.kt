package ai.aquila.celular

import android.app.Application
import android.media.AudioManager
import android.provider.AlarmClock
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDateTime

/** Horas sem "da manhã" ou "da tarde", mais de um horário no mesmo pedido, e a música durante a fala. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimesTest {
    private lateinit var app: Application
    // quinta-feira, 10h
    private val now = LocalDateTime.of(2026, 12, 31, 10, 0)

    @Before fun setUp() { app = RuntimeEnvironment.getApplication(); Session.reset(1) }
    private fun brain() = Brain(app, Prefs(app), Reminders(app))
    private fun Brain.say(text: String) = answer(text, now).also { assertNull(text, it.question) }.text
    private fun hour(reply: Reply) = reply.open!!.let { it.getIntExtra(AlarmClock.EXTRA_HOUR, -1) to it.getIntExtra(AlarmClock.EXTRA_MINUTES, -1) }

    @Test fun unclearAlarmAsks() {
        for ((answer, wanted) in listOf("da tarde" to 15, "tarde" to 15, "de tarde" to 15, "às 15h" to 15, "15" to 15, "3 da tarde" to 15, "da manhã" to 3, "manhã" to 3, "de madrugada" to 3)) {
            val brain = brain()
            val asked = brain.answer("alarme às 3", now)
            assertEquals("Às 3 da manhã ou da tarde?", asked.text)
            assertTrue(asked.asks); assertNull(asked.open)
            assertEquals(answer, wanted to 0, hour(brain.answer(answer, now)))
        }
        val brain = brain()
        assertEquals("Às 4:30 da manhã ou da tarde?", brain.say("me acorda às 4 e meia"))
        assertTrue("da tarde" in brain.say("sei lá"))
        assertEquals(4 to 30, hour(brain.answer("da manhã", now)))
        brain.say("alarme à 1").let { assertEquals("À 1 da manhã ou da tarde?", it) }
        assertNull(brain.answer("cancela", now).open)
        brain.say("coloca um alarme"); assertEquals("Às 2 da manhã ou da tarde?", brain.say("às 2"))
        assertEquals(14 to 0, hour(brain.answer("da tarde", now)))
        assertEquals("Às 3 da manhã ou da tarde?", brain().say("preciso acordar às 3"))
        // a pergunta não aparece quando a hora é clara
        for ((text, wanted) in listOf("alarme às 3 da tarde" to 15, "alarme às 15h" to 15, "alarme às 03:00" to 3, "me acorda às 7" to 7, "alarme hoje às 3" to 15, "alarme hoje às 8" to 20))
            assertEquals(text, wanted to 0, hour(brain().answer(text, now)))
        val english = brain()
        assertEquals("3 in the morning or in the afternoon?", english.say("set an alarm at 3"))
        assertEquals(15 to 0, hour(english.answer("in the afternoon", now)))
    }

    @Test fun unclearReminderOnAnotherDayAsks() {
        val brain = brain()
        assertEquals("Às 3 da manhã ou da tarde?", brain.say("me lembra amanhã às 3 de ligar para a Ana"))
        assertEquals("Vou lembrar amanhã às 15:00: Ligar para a Ana", brain.say("da tarde"))
        // hoje vale a próxima vez
        assertEquals("Vou lembrar hoje às 15:00: Sair", brain().say("me lembra às 3 de sair"))
        assertEquals("Vou lembrar amanhã às 08:00: Sair", brain().say("me lembra amanhã às 8 de sair"))
    }

    @Test fun severalTimes() {
        fun times(text: String) = WhenParser(text, now).parse().let { w -> w.times.joinToString(" ") + "|" + w.rest }
        for ((text, wanted) in listOf(
            "às 7 e às 19" to "07:00 19:00|", "às 7 e 19h" to "07:00 19:00|", "às 7 e 19 horas" to "07:00 19:00|", "7h e 19h" to "07:00 19:00|", "às 8, 14 e 20h" to "08:00 14:00 20:00|",
            "às 8, às 14 e às 20" to "08:00 14:00 20:00|", "às 7 da manhã e às 7 da noite" to "07:00 19:00|", "às 7 da manhã e 7 da noite" to "07:00 19:00|", "às 8 e às 10 da noite" to "20:00 22:00|",
            "às 8 e às 8 da noite" to "08:00 20:00|", "às 8, às 2 e às 8" to "08:00 14:00 20:00|", "as 7:00 e às 19:00" to "07:00 19:00|", "at 7 am and 7 pm" to "07:00 19:00|", "ao meio-dia" to "12:00|",
            // continua sendo uma hora só
            "às 7 e 19" to "07:19|", "às 7 e meia" to "07:30|", "às 8, 2 comprimidos" to "08:00|, 2 comprimidos", "pagar as 3 contas às 10" to "10:00|pagar as 3 contas", "às 9 de pagar 2 contas" to "09:00|de pagar 2 contas",
        )) assertEquals(text, wanted, times(text))
    }

    @Test fun severalReminders() {
        val reminders = Reminders(app)
        val brain = brain()
        assertEquals("Vou lembrar todo dia às 07:00 e 19:00: Tomar remédio", brain.say("me lembra de tomar remédio todo dia às 7 e às 19"))
        assertEquals(listOf(now.withHour(19), now.plusDays(1).withHour(7)), reminders.all().map { it.at })
        assertEquals("continua um só na lista", 1, Reminders.together(reminders.all()).size)
        assertEquals("Mudei para todo dia às 08:00 e 20:00: Tomar remédio", brain.say("muda para às 8 e às 20"))
        assertEquals(2, reminders.all().size)
        assertEquals("Cancelei o lembrete: Tomar remédio.", brain.say("cancela"))
        assertTrue(reminders.all().isEmpty())
        assertEquals("Vou lembrar hoje às 19:00 e amanhã às 07:00: Tomar remédio", brain.say("me lembra de tomar remédio às 7 e às 19"))
        reminders.clear()
        assertEquals("Vou lembrar amanhã às 08:00, 14:00 e 20:00: Tomar remédio", brain.say("me avisa amanhã às 8, 14 e 20h de tomar remédio"))
        reminders.clear()
        // um horário já passou: não some em silêncio
        assertTrue("já passou" in brain.say("me lembra hoje às 7 e às 19 de sair"))
        assertTrue(reminders.all().isEmpty())
    }

    @Test fun severalAlarmsComeOneByOne() {
        val brain = brain()
        val first = brain.answer("me acorda às 6 e às 6 e meia", now)
        assertEquals("Alarme para amanhã às 06:00. Crio também o das 06:30?", first.text)
        assertTrue(first.asks); assertEquals(6 to 0, hour(first))
        val second = brain.answer("sim", now)
        assertEquals("Alarme para amanhã às 06:30.", second.text); assertEquals(6 to 30, hour(second))
        val daily = brain()
        daily.answer("alarme às 7, às 14 e às 20 toda segunda e quarta", now)
        val next = daily.answer("sim", now)
        assertEquals("Alarme para toda semana: segunda, quarta às 14:00. Crio também o das 20:00?", next.text)
        assertNull(daily.answer("não", now).open)
    }

    @Test fun musicIsLoweredWhileSpeaking() {
        var ended = 0
        val voice = Voice(app, object : Voice.Events {
            override fun onPartial(text: String) = Unit
            override fun onHeard(text: String) = Unit
            override fun onListenEnd(message: String?) = Unit
            override fun onSpeakEnd() { ended++ }
        })
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        val tts = shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance())
        tts.onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS)
        ShadowLooper.idleMainLooper()
        assertNull("sem fala, a música fica como está", audio.lastAudioFocusRequest)
        org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(Brain.locale(Lang.PT))
        voice.speak("olá", Lang.PT)
        ShadowLooper.idleMainLooper()
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, audio.lastAudioFocusRequest.audioFocusRequest.focusGain)
        assertEquals(1, ended)
        assertNotNull("a música volta no fim", audio.lastAbandonedAudioFocusRequest)
        voice.close()
    }
}
