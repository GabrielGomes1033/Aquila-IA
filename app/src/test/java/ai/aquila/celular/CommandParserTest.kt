package ai.aquila.celular

import ai.aquila.celular.Command.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class CommandParserTest {
    // terça-feira, 10h
    private val now = LocalDateTime.of(2026, 12, 29, 10, 0)
    private val everyDay = DayOfWeek.entries.toSet()
    private val workDays = DayOfWeek.entries.take(5).toSet()

    private fun check(vararg cases: Pair<String, Command?>) {
        val wrong = cases.mapNotNull { (text, expected) ->
            val got = CommandParser(now).parse(text)
            if (got == expected) null else "\"$text\"\n   esperado $expected\n   veio     $got"
        }
        if (wrong.isNotEmpty()) throw AssertionError(wrong.joinToString("\n", "\n"))
    }

    private fun day(offset: Long, hour: Int, minute: Int = 0) = now.toLocalDate().plusDays(offset).atTime(hour, minute)
    private fun remind(text: String, at: LocalDateTime, days: Set<DayOfWeek> = emptySet()) = Remind(text, at, days)
    private fun alarm(at: LocalDateTime, days: Set<DayOfWeek> = emptySet()) = SetAlarm(at, days)

    @Test fun apps() = check(
        "Abre o WhatsApp" to OpenApp("WhatsApp"),
        "Aquila, abra a câmera por favor" to OpenApp("câmera"),
        "você pode abrir o Google Maps?" to OpenApp("Google Maps"),
        "abrir configurações" to OpenApp("configurações"),
        "abre o aplicativo do banco" to OpenApp("banco"),
        "open Spotify" to OpenApp("Spotify"),
        "Can you open the calculator please" to OpenApp("calculator"),
        "abre o alarme" to OpenApp("alarme"),
        "abre" to null,
    )

    @Test fun music() = check(
        "toca Legião Urbana" to PlayMusic("Legião Urbana", null),
        "Toque a música Evidências no Spotify" to PlayMusic("Evidências", "spotify"),
        "toca músicas do Djavan no YouTube Music" to PlayMusic("Djavan", "youtube music"),
        "quero ouvir samba" to PlayMusic("samba", null),
        "coloca uma música do Tim Maia" to PlayMusic("Tim Maia", null),
        "toca música" to PlayMusic(null, null),
        "tocar música no Spotify" to PlayMusic(null, "spotify"),
        "play Bohemian Rhapsody on Spotify" to PlayMusic("Bohemian Rhapsody", "spotify"),
        "play some music" to PlayMusic(null, null),
        "play songs by Adele" to PlayMusic("Adele", null),
        "toca Na Sua Estante" to PlayMusic("Na Sua Estante", null),
        "toca Asa Branca" to PlayMusic("Asa Branca", null),
        "coloca o celular no silencioso" to Unsupported,
    )

    @Test fun ordersItCannotDoStayOnThePhone() {
        check(*listOf(
            "liga para a mãe", "ligar pro João", "liga a lanterna", "desliga o wi-fi", "aumenta o volume", "manda mensagem para o João",
            "manda um oi para a Ana", "você pode enviar um email para o chefe?", "cancela o alarme", "para o alarme", "apaga todas as fotos",
            "faz um pix de 50 reais", "chama um Uber", "tira uma foto", "marca uma reunião amanhã às 10", "call mom", "send a message to John",
            "turn off the lights", "cancel my alarm",
        ).map { it to Unsupported }.toTypedArray())
        check(*listOf("apaga todos os lembretes", "apaga o lembrete da luz", "cancela os lembretes", "delete all reminders").map { it to ListReminders }.toTypedArray())
        // perguntas continuam sendo perguntas
        check(*listOf(
            "liga dos campeões", "quem ganhou a liga dos campeões?", "Liga da Justiça", "como ligar para os Estados Unidos?", "o que é pix?", "call of duty",
            "como cancelar o alarme do iPhone?", "compra e venda de imóveis", "quanto custa mandar uma carta?", "escreva uma mensagem de aniversário",
            "paraguai", "mandar embora por justa causa", "ligação covalente", "marcas de carro", "pesquisa liga a lanterna",
        ).map { it to null }.toTypedArray())
    }

    @Test fun greetings() {
        fun all(kind: Courtesy, vararg texts: String) = check(*texts.map { it to Greet(kind) }.toTypedArray())
        all(Courtesy.HELLO, "Olá", "Oi!", "oi, Aquila", "Aquila", "bom dia", "Olá, boa noite", "Bom dia, Aquila!", "Hello", "good morning")
        all(Courtesy.HOW_ARE_YOU, "tudo bem?", "Oi, tudo bem?", "Olá Aquila, como você está?", "how are you?", "hi, how are you today?")
        all(Courtesy.THANKS, "obrigado", "Muito obrigada, Aquila", "valeu!", "thanks", "thank you very much")
        all(Courtesy.BYE, "tchau", "até amanhã", "Até logo, Aquila", "goodbye", "good night")
        check(*listOf("bom dia Vietnã", "olá mundo", "o que é ola?", "a ola no estádio", "quem canta Valeu", "obrigado em japonês", "hello kitty").map { it to null }.toTypedArray())
        check("oi, abre o WhatsApp" to OpenApp("WhatsApp"), "bom dia, me lembra" to null)
    }

    @Test fun welcomeExamplesWork() = check(
        "timer de 10 minutos" to SetTimer(600),
        "timer de 24 horas" to SetTimer(86400),
        "timer de 30 horas" to TimerTooLong,
        "set a 10 minute timer" to SetTimer(600),
        "remind me to pay the bill tomorrow at 9" to remind("Pay the bill", day(1, 9)),
        "me lembra de pagar a conta amanhã às 9" to remind("Pagar a conta", day(1, 9)),
    )

    @Test fun tastes() = check(
        "toca algo que eu gosto" to PlayFavorite,
        "toca uma música que eu gosto" to PlayFavorite,
        "play something I like" to PlayFavorite,
        "o que você sabe sobre mim?" to TellHabits,
        "what do you know about me" to TellHabits,
        "toca Eu Gosto de Você" to PlayMusic("Eu Gosto de Você", null),
    )

    @Test fun mediaKeys() = check(
        "pausa" to Media(MediaKey.PAUSE),
        "para a música" to Media(MediaKey.PAUSE),
        "pause the music" to Media(MediaKey.PAUSE),
        "próxima música" to Media(MediaKey.NEXT),
        "toca a próxima" to Media(MediaKey.NEXT),
        "next song" to Media(MediaKey.NEXT),
        "pula essa música" to Media(MediaKey.NEXT),
        "música anterior" to Media(MediaKey.PREVIOUS),
        "previous song" to Media(MediaKey.PREVIOUS),
        "continua a música" to Media(MediaKey.RESUME),
        "resume" to Media(MediaKey.RESUME),
    )

    @Test fun alarms() = check(
        "me acorda às 7" to alarm(day(1, 7)),
        "me acorde amanhã às 6 e meia" to alarm(day(1, 6, 30)),
        "coloca um alarme para as 18h30" to alarm(day(0, 18, 30)),
        "alarme para 7:15" to alarm(day(1, 7, 15)),
        "cria um alarme para sete e quinze da noite" to alarm(day(0, 19, 15)),
        "despertador às vinte e duas horas" to alarm(day(0, 22)),
        "alarme meio-dia e meia" to alarm(day(0, 12, 30)),
        "alarme à meia-noite" to alarm(day(1, 0)),
        "alarme às 6 de segunda a sexta" to alarm(day(1, 6), workDays),
        "me acorda todo dia às 5h40" to alarm(day(1, 5, 40), everyDay),
        "alarme toda segunda e quarta às 7h" to alarm(day(1, 7), setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)),
        "wake me up at 7:30" to alarm(day(1, 7, 30)),
        "wake me up at half past six" to alarm(day(1, 6, 30)),
        "set an alarm for 6 am" to alarm(day(1, 6)),
        "set an alarm for 6:45 p.m." to alarm(day(0, 18, 45)),
        "me acorda daqui a 20 minutos" to alarm(day(0, 10, 20)),
        "coloca um alarme" to Ask(Missing.ALARM_TIME),
        "alarme amanhã às 22h" to AlarmTooFar,
        "alarme sexta-feira às 7" to AlarmTooFar,
        "alarme hoje às 8 da manhã" to TimeHasPassed,
    )

    @Test fun timers() = check(
        "timer de 10 minutos" to SetTimer(600),
        "coloca um timer de uma hora e meia" to SetTimer(5400),
        "timer de 1 hora e 20 minutos" to SetTimer(4800),
        "timer de meia hora" to SetTimer(1800),
        "cronômetro de quarenta e cinco segundos" to SetTimer(45),
        "timer de dois minutos e meio" to SetTimer(150),
        "set a timer for 5 minutes" to SetTimer(300),
        "set a 10 minute timer" to SetTimer(600),
        "timer for half an hour" to SetTimer(1800),
        "timer for an hour and a half" to SetTimer(5400),
        "coloca um timer" to Ask(Missing.TIMER_LENGTH),
    )

    @Test fun reminders() = check(
        "me lembra de tomar o remédio às 20h" to remind("Tomar o remédio", day(0, 20)),
        "me lembre de pagar a conta de luz amanhã às 9" to remind("Pagar a conta de luz", day(1, 9)),
        "me lembra amanhã às 9 da manhã que tenho médico" to remind("Tenho médico", day(1, 9)),
        "me lembre daqui a 10 minutos de olhar o forno" to remind("Olhar o forno", day(0, 10, 10)),
        "me lembra em 2 horas de ligar para o João" to remind("Ligar para o João", day(0, 12)),
        "me lembra de ligar para a Ana às 3" to remind("Ligar para a Ana", day(0, 15)),
        "lembrete: reunião às 15:30" to remind("Reunião", day(0, 15, 30)),
        "cria um lembrete para sexta às 14h para enviar o relatório" to remind("Enviar o relatório", day(3, 14)),
        "me lembra de pagar as 3 contas às 11" to remind("Pagar as 3 contas", day(0, 11)),
        "me lembra de ir a uma reunião às 16h" to remind("Ir a uma reunião", day(0, 16)),
        "me lembra do aniversário da Bia dia 15 de março" to remind("Aniversário da Bia", LocalDateTime.of(2027, 3, 15, 9, 0)),
        "me lembra amanhã de manhã de regar as plantas" to remind("Regar as plantas", day(1, 9)),
        "me lembra hoje à noite de levar o lixo" to remind("Levar o lixo", day(0, 20)),
        "me lembra todo dia às 8 de tomar vitamina" to remind("Tomar vitamina", day(1, 8), everyDay),
        "me lembra de beber água à uma da tarde" to remind("Beber água", day(0, 13)),
        "me lembra depois de amanhã às 10 de buscar o carro" to remind("Buscar o carro", day(2, 10)),
        "remind me to call mom at 5 pm" to remind("Call mom", day(0, 17)),
        "remind me in 15 minutes to check the oven" to remind("Check the oven", day(0, 10, 15)),
        "remind me tomorrow at 9 to send the report" to remind("Send the report", day(1, 9)),
        "remind me to take out the trash tonight" to remind("Take out the trash", day(0, 20)),
        "set a reminder for Friday at 2 pm to pay rent" to remind("Pay rent", day(3, 14)),
        "me lembra de comprar pão" to Ask(Missing.REMINDER_TIME),
        "me lembra às 18h" to Ask(Missing.REMINDER_TEXT),
        "me lembra de correr hoje às 8 da manhã" to TimeHasPassed,
        "quais são os meus lembretes" to ListReminders,
        "show my reminders" to ListReminders,
    )

    @Test fun questions() = check(
        "que horas são?" to TellTime,
        "what time is it" to TellTime,
        "que dia é hoje" to TellDate,
        "ajuda" to Help,
        "que horas o banco abre" to null,
        "qual a capital da França" to null,
        "" to null,
        "por favor" to null,
    )

    @Test fun languageOfTheRequest() {
        assertEquals(Lang.PT, detectLang("toca Legião Urbana", Lang.EN))
        assertEquals(Lang.EN, detectLang("open Spotify", Lang.PT))
        assertEquals(Lang.EN, detectLang("resume", Lang.EN))
        assertEquals(Lang.PT, detectLang("me lembra de comprar pão", Lang.EN))
    }

    @Test fun appNames() {
        val apps = listOf("YouTube Music", "YouTube", "WhatsApp", "WhatsApp Business", "Câmera", "Banco do Brasil", "Spotify", "Galeria")
        fun match(q: String) = bestMatch(q, apps)?.let { apps[it] }
        assertEquals("YouTube", match("youtube"))
        assertEquals("YouTube Music", match("YouTube Music"))
        assertEquals("WhatsApp", match("whats app"))
        assertEquals("Câmera", match("camera"))
        assertEquals("Banco do Brasil", match("banco"))
        assertEquals("Spotify", match("espotify"))
        assertNull(match("Netflix"))
    }
}
