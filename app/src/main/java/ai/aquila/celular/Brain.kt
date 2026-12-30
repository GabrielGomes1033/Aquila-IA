package ai.aquila.celular

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.view.KeyEvent
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** [open] é a tela a abrir; se ela falhar, vale o texto [failure]. [asks] indica que a AQUILA espera uma resposta. */
class Reply(
    val text: String,
    val lang: Lang,
    val open: Intent? = null,
    val failure: String = "",
    val asks: Boolean = false,
    val needsNotifications: Boolean = false,
    /** Não é uma ação: é uma pergunta para [Answers] */
    val question: Question? = null,
    /** O que anotar se a ação der certo */
    val habit: Habit? = null,
)

/** [fresh] ignora o que está salvo; [city] só vale para previsão do tempo; [chat] é conversa, sem pesquisa; [newCity] guarda a cidade se ela existir. */
class Question(val text: String, val fresh: Boolean = false, val city: String? = null, val chat: Boolean = false, val newCity: Boolean = false)

class InstalledApp(val label: String, val packageName: String, val component: ComponentName)

/** Decide o que fazer com cada pedido. Só o que a pessoa fala ou escreve no aplicativo chega aqui. */
class Brain(private val context: Context, private val prefs: Prefs, private val reminders: Reminders, private val habits: Habits = Habits(context)) {
    private val talker = Talker(prefs::style)
    private var pending: String? = null
    private var pendingWeather: String? = null
    private var lastQuestion: Question? = null
    /** O que a AQUILA acabou de oferecer, como um pedido: "sim" aceita. */
    private var offer: String? = null

    /** O que falta responder e o assunto atual, para quando o Android recria a tela. */
    var state: Array<String?>
        get() = arrayOf(pending, pendingWeather, lastQuestion?.text, lastQuestion?.city, offer)
        set(value) {
            pending = value[0]
            pendingWeather = value[1]
            lastQuestion = value[2]?.let { Question(it, city = value[3]) }
            offer = value.getOrNull(4)
        }

    fun answer(input: String, now: LocalDateTime = LocalDateTime.now()): Reply {
        val waiting = pending
        pending = null
        val weather = pendingWeather
        pendingWeather = null
        val offered = offer
        offer = null
        val short = fold(input).replace(',', ' ').replace(SPACES, " ").trim(' ', '.', '!', '?')
        if (offered != null && YES.matches(short)) return answer(offered, now)
        // um "sim" ou "não" solto não é assunto para pesquisar
        if ((waiting != null || weather != null || offered != null || short in LOOSE) && CANCEL.matches(short) || waiting == null && weather == null && short in LOOSE)
            return Reply(talker.say(Say.OK, detectLang(input, prefs.lang)), detectLang(input, prefs.lang))
        val parser = CommandParser(now)
        // "Pará" é uma cidade; sem o acento, é um pedido para parar a música
        val direct = if (weather != null && input.trim(' ', '.').equals("Pará", ignoreCase = true)) null else parser.parse(input)
        // "ligar para a mãe" pode ser o texto do lembrete que faltava
        if (waiting != null && (direct == null || direct == Command.Unsupported)) {
            val full = "$waiting $input"
            val command = parser.parse(full)
            if (command != null && command !is Command.Ask && command != Command.Unsupported) return run(command, full, detectLang(waiting, prefs.lang), now)
            // a resposta não completou o pedido: pergunta de novo, a menos que seja outro assunto
            if (command is Command.Ask && direct == null && !changesSubject(input)) {
                val lang = detectLang(waiting, prefs.lang)
                if (command != parser.parse(waiting)) return run(command, full, lang, now)
                pending = waiting
                return Reply(if (lang == Lang.PT) "Não entendi. ${example(command.missing, lang)} Para desistir, diga \"cancela\"."
                    else "I didn't get that. ${example(command.missing, lang)} To give up, say \"cancel\".", lang, asks = true)
            }
        }
        val lang = detectLang(input, prefs.lang)
        if (direct != null) return run(direct, input, lang, now)
        Calc.solve(Talk.withoutGreeting(input), lang)?.let { return Reply(it, lang) }
        // só guarda a cidade depois que a previsão confirmar que ela existe
        if (weather != null && !changesSubject(input)) return ask(Question(weather, city = Weather.cleanCity(input), newCity = true), detectLang(weather, prefs.lang))
        return question(input.trim(), lang)
    }

    private fun example(missing: Missing, lang: Lang): String {
        val pt = lang == Lang.PT
        return when (missing) {
            Missing.REMINDER_TIME -> if (pt) "Diga quando, por exemplo \"amanhã às 9\"." else "Say when, for example \"tomorrow at 9\"."
            Missing.REMINDER_TEXT -> if (pt) "Diga do que devo lembrar." else "Say what to remind you about."
            Missing.ALARM_TIME -> if (pt) "Diga a hora, por exemplo \"às 7\"." else "Say the time, for example \"at 7\"."
            Missing.TIMER_LENGTH -> if (pt) "Diga o tempo, por exemplo \"10 minutos\"." else "Say how long, for example \"10 minutes\"."
        }
    }

    /** A pessoa deixou a pergunta da AQUILA de lado e falou de outra coisa? */
    private fun changesSubject(input: String): Boolean {
        val f = fold(input).trim()
        return '?' in f || NEW_QUESTION.containsMatchIn(f) || SEARCH.containsMatchIn(f) || AGAIN.matches(f) || Weather.matches(input) || Talk.isChat(input) || f.split(' ').size > 7
    }

    private fun question(said: String, lang: Lang): Reply {
        val input = Talk.withoutGreeting(said)
        val f = fold(input).trimEnd('.', '!', '?', ' ')
        if (AGAIN.matches(f)) {
            val last = lastQuestion ?: return Reply(talker.say(Say.SEARCH_WHAT, lang), lang)
            return ask(Question(last.text, fresh = true, city = last.city), detectLang(last.text, lang))
        }
        Weather.timeCity(input)?.let { return ask(Question(input, city = it), lang) }
        if (Weather.matches(input)) {
            if (Weather.unclearDay(input)) return Reply(
                if (lang == Lang.PT) "Não sei em que dia isso cai. Peça pela data, por exemplo \"vai chover no dia 5?\"." else "I don't know which day that is. Ask with a date, for example \"will it rain on Friday?\".", lang)
            val city = Weather.cityIn(input) ?: prefs.city
            if (city == null) {
                pendingWeather = input
                return Reply(talker.say(Say.WHICH_CITY, lang), lang, asks = true)
            }
            return ask(Question(input, city = city), lang)
        }
        val search = SEARCH.find(f)
        // conversa não vira o assunto do "pesquisa de novo"
        if (search == null && Talk.isChat(input)) return Reply("", lang, question = Question(input, chat = true))
        return if (search == null) ask(Question(input), lang)
        else ask(Question(input.substring(search.range.last + 1), fresh = true), lang)
    }

    private fun ask(question: Question, lang: Lang): Reply {
        lastQuestion = question
        val habit = question.city?.takeIf { Weather.timeCity(question.text) == null }?.let { city ->
            if (lang == Lang.PT) Habit(HabitKind.WEATHER, "Tempo em $city", "previsão do tempo em $city") else Habit(HabitKind.WEATHER, "Weather in $city", "weather in $city")
        }
        return Reply("", lang, question = question, habit = habit)
    }

    private fun run(command: Command, input: String, lang: Lang, now: LocalDateTime): Reply {
        fun say(pt: String, en: String) = if (lang == Lang.PT) pt else en
        fun reply(pt: String, en: String) = Reply(say(pt, en), lang)
        return when (command) {
            is Command.Greet -> greet(command.kind, fold(input), lang, now)
            is Command.OpenApp -> openApp(command.name, lang)
            is Command.PlayMusic -> play(command, lang)
            Command.PlayFavorite -> {
                val favorite = habits.suggest(now, 1, HabitKind.MUSIC).firstOrNull()?.let { CommandParser(now).parse(it.phrase) as? Command.PlayMusic }
                if (favorite == null) Reply(talker.say(Say.NO_FAVORITE, lang), lang)
                else play(favorite, lang)
            }
            Command.TellHabits -> {
                val all = habits.all().filter { it.times.size >= 2 }.take(6)
                when {
                    !prefs.learn -> reply("O aprendizado está desligado no menu.", "Learning is turned off in the menu.")
                    all.isEmpty() -> reply("Ainda não aprendi nada. Anoto o que você abre, ouve e pede, só neste celular.", "I haven't learned anything yet. I note what you open, play and ask for, only on this phone.")
                    else -> Reply(
                        say("O que você mais pede:", "What you ask for most:") + all.joinToString("") { "\n• ${it.habit.label}, ${it.times.size}x" } +
                            say("\nIsso fica só neste celular. Para apagar, abra o menu.", "\nThis stays on this phone. To delete it, open the menu."),
                        lang,
                    )
                }
            }
            is Command.Media -> {
                val (code, said) = when (command.key) {
                    MediaKey.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE to Say.PAUSED
                    MediaKey.RESUME -> KeyEvent.KEYCODE_MEDIA_PLAY to Say.RESUMED
                    MediaKey.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT to Say.NEXT
                    MediaKey.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to Say.PREVIOUS
                }
                val audio = context.getSystemService(AudioManager::class.java)
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                Reply(talker.say(said, lang), lang)
            }
            is Command.SetAlarm -> Reply(
                talker.say(Say.ALARM, lang, moment(command.at, command.days, lang, now)),
                lang,
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, command.at.hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, command.at.minute)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .apply {
                        // o relógio conta os dias a partir de domingo = 1
                        if (command.days.isNotEmpty()) putExtra(AlarmClock.EXTRA_DAYS, ArrayList(command.days.map { it.value % 7 + 1 }))
                    },
                say("Não consegui criar o alarme no relógio do celular.", "I couldn't create the alarm in your clock app."),
                // o repetido toca sozinho: não há o que sugerir
                habit = if (command.days.isNotEmpty()) null else command.at.format(HOUR).let { h ->
                    if (lang == Lang.PT) Habit(HabitKind.CLOCK, "Alarme às $h", "alarme às $h") else Habit(HabitKind.CLOCK, "Alarm at $h", "alarm at $h")
                },
            )
            is Command.SetTimer -> Reply(
                talker.say(Say.TIMER, lang, length(command.seconds, lang)),
                lang,
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, command.seconds)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                say("Não consegui criar o timer no relógio do celular.", "I couldn't create the timer in your clock app."),
                habit = Habit(HabitKind.CLOCK, say("Timer de ${length(command.seconds, lang)}", "${length(command.seconds, lang)} timer"), input),
            )
            is Command.Remind -> {
                reminders.add(command.text, command.at, command.days)
                val moment = moment(command.at, command.days, lang, now)
                Reply(talker.say(Say.REMIND, lang, moment, command.text), lang, needsNotifications = true)
            }
            is Command.RemindEvery -> {
                val everyDay = DayOfWeek.entries.toSet()
                for (time in command.times) reminders.add(command.text, nextOccurrence(time, everyDay, now), everyDay)
                val moment = moment(now, everyDay, lang, now, command.times)
                Reply(say("Vou lembrar $moment: ${command.text}\nPara parar, apague no menu.", "I'll remind you $moment: ${command.text}\nTo stop, delete it in the menu."),
                    lang, needsNotifications = true)
            }
            Command.RepeatUnsupported -> reply(
                "Ainda não sei repetir assim. Consigo todo dia, em dias da semana ou a cada 2, 3, 4, 6, 8, 12 ou 24 horas, sempre como lembrete.",
                "I can't repeat like that yet. I can do every day, days of the week, or every 2, 3, 4, 6, 8, 12 or 24 hours, always as a reminder.",
            )
            Command.BadDate -> reply("Essa data não existe ou já passou. Diga outra.", "That date doesn't exist or has already passed. Try another one.")
            is Command.Ask -> {
                pending = input
                val question = when (command.missing) {
                    Missing.REMINDER_TIME -> Say.WHEN
                    Missing.REMINDER_TEXT -> Say.WHAT
                    Missing.ALARM_TIME -> Say.ALARM_TIME
                    Missing.TIMER_LENGTH -> Say.HOW_LONG
                }
                Reply(talker.say(question, lang), lang, asks = true)
            }
            Command.TimeHasPassed -> Reply(talker.say(Say.PASSED, lang), lang)
            Command.AlarmTooFar -> reply(
                "O relógio do celular só aceita alarme para as próximas 24 horas. Para outro dia, peça um lembrete.",
                "Your clock app only takes alarms for the next 24 hours. For another day, ask me for a reminder.",
            )
            Command.TimerTooLong -> reply(
                "O timer vai até 24 horas. Para mais tempo, peça um lembrete.",
                "Timers go up to 24 hours. For longer, ask me for a reminder.",
            )
            Command.ListReminders -> {
                val all = reminders.all()
                if (all.isEmpty()) Reply(talker.say(Say.NO_REMINDERS, lang), lang)
                else Reply(
                    say("Seus lembretes:", "Your reminders:") +
                        Reminders.together(all).joinToString("") { same ->
                            val it = same[0]
                            "\n• ${it.text}, ${if (it.missed(now)) say("não avisado: ", "missed: ") else ""}${moment(it.at, it.days, lang, now, same.map { r -> r.at.toLocalTime() })}"
                        } +
                        say("\nPara apagar, abra o menu.", "\nTo delete one, open the menu."),
                    lang,
                )
            }
            Command.TellTime -> Reply(talker.say(Say.TIME, lang, now.format(HOUR)), lang)
            Command.TellDate -> {
                val locale = locale(lang)
                val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
                val month = now.month.getDisplayName(TextStyle.FULL, locale)
                reply("Hoje é $day, ${now.dayOfMonth} de $month de ${now.year}.", "Today is $day, $month ${now.dayOfMonth}, ${now.year}.")
            }
            Command.Unsupported -> Reply(talker.say(Say.UNSUPPORTED, lang), lang)
            Command.Help -> reply("Eu posso:\n$EXAMPLES_PT", "I can:\n$EXAMPLES_EN")
        }
    }

    private fun greet(kind: Courtesy, f: String, usual: Lang, now: LocalDateTime): Reply {
        val lang = when {
            ENGLISH.containsMatchIn(f) -> Lang.EN
            f.trim(' ', '.', '!', '?') in setOf("aquila", "ok", "okay") -> usual
            else -> Lang.PT
        }
        val pt = lang == Lang.PT
        val said = when (kind) {
            Courtesy.HELLO -> {
                val start = GREETINGS.entries.firstOrNull { it.key in f }?.value ?: when (prefs.style?.tone) {
                    Tone.CASUAL -> if (pt) "E aí" else "Hey"
                    Tone.FORMAL -> when (now.hour) {
                        in 5..11 -> if (pt) "Bom dia" else "Good morning"
                        in 12..17 -> if (pt) "Boa tarde" else "Good afternoon"
                        else -> if (pt) "Boa noite" else "Good evening"
                    }
                    else -> if (pt) "Oi" else "Hi"
                }
                talker.say(Say.HELLO, lang, start)
            }
            Courtesy.HOW_ARE_YOU -> talker.say(Say.HOW_ARE_YOU, lang)
            Courtesy.DAY -> talker.say(Say.DAY, lang)
            Courtesy.THANKS -> talker.say(Say.THANKS, lang)
            Courtesy.BYE -> talker.say(Say.BYE, lang)
            Courtesy.OK -> talker.say(Say.OK, lang)
            Courtesy.WHO -> talker.say(Say.WHO, lang)
            Courtesy.TIRED -> talker.say(Say.TIRED, lang)
            Courtesy.SAD -> talker.say(Say.SAD, lang)
            Courtesy.HAPPY -> talker.say(Say.HAPPY, lang)
            Courtesy.JOKE -> talker.joke(lang)
            Courtesy.CRISIS -> Lines.crisis(lang)
            Courtesy.URGENT -> Lines.urgent(lang)
        }
        if (kind == Courtesy.TIRED || kind == Courtesy.SAD) offer = when {
            "timer" in said -> if (pt) "cria um timer" else "set a timer"
            "música" in said -> "toca música"
            "music" in said -> "play music"
            else -> null
        }
        return Reply(said, lang, asks = offer != null)
    }

    fun installedApps() = launchers { true }

    /** Ler o nome de cada aplicativo é o que demora: [wanted] escolhe antes. */
    private fun launchers(wanted: (String) -> Boolean): List<InstalledApp> {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != context.packageName && wanted(it.activityInfo.packageName) }
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName, ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
    }

    /** Aplicativos que aceitam o pedido "toque isto". */
    fun musicApps(): List<InstalledApp> {
        val able = context.packageManager.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0)
            .map { it.activityInfo.packageName }.toSet()
        return launchers { it in able }.distinctBy { it.packageName }.sortedBy { it.label }
    }

    private fun launch(app: InstalledApp) = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    private fun openApp(name: String, lang: Lang): Reply {
        val apps = installedApps()
        val app = NICKNAMES[fold(name)]?.let { pkg -> apps.find { it.packageName == pkg } }
            ?: bestMatch(name, apps.map { it.label })?.let { apps[it] }
        val pt = lang == Lang.PT
        return if (app == null) Reply(talker.say(Say.NO_APP, lang, name), lang)
        else Reply(
            talker.say(Say.OPENING, lang, app.label), lang, launch(app),
            if (pt) "Não consegui abrir ${app.label}." else "I couldn't open ${app.label}.",
            habit = Habit(HabitKind.APP, app.label, if (pt) "abre ${app.label}" else "open ${app.label}"),
        )
    }

    private fun play(command: Command.PlayMusic, lang: Lang): Reply {
        val pt = lang == Lang.PT
        val able = musicApps()
        val app = if (command.app != null) {
            val wanted = MUSIC_PACKAGES[command.app]
            launchers { it == wanted }.firstOrNull()
                ?: able.find { fold(it.label) == command.app }
                ?: return Reply(if (pt) "Não encontrei esse aplicativo de música no celular." else "I couldn't find that music app on this phone.", lang)
        } else {
            able.find { it.packageName == prefs.musicApp }
                ?: PREFERRED.firstNotNullOfOrNull { pkg -> able.find { it.packageName == pkg } }
                ?: able.firstOrNull()
                ?: return Reply(if (pt) "Não encontrei um aplicativo de música que aceite pedidos." else "I couldn't find a music app that takes requests.", lang)
        }
        val habit = command.query?.let { music ->
            val where = command.app?.let { if (pt) " no $it" else " on $it" }.orEmpty()
            Habit(HabitKind.MUSIC, music, (if (pt) "toca " else "play ") + music + where)
        }
        val what = command.query ?: if (pt) "música" else "music"
        val failure = if (pt) "O ${app.label} não aceitou o pedido." else "${app.label} didn't accept the request."
        val intent = when {
            app.packageName in able.map { it.packageName } -> Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                .putExtra(SearchManager.QUERY, command.query.orEmpty())
            command.query != null -> Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, command.query)
            else -> return Reply(talker.say(Say.OPENING, lang, app.label), lang, launch(app), failure)
        }.setPackage(app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // quem toca é o outro aplicativo: aqui só dá para dizer que o pedido foi feito
        return Reply(talker.say(Say.MUSIC, lang, what, app.label), lang, intent, failure, habit = habit)
    }

    companion object {
        private val HOUR = DateTimeFormatter.ofPattern("HH:mm")
        private const val EXAMPLES_PT = "• abrir aplicativos: \"abre o WhatsApp\"\n• tocar música: \"toca Djavan\", \"pausa\", \"próxima\"\n" +
            "• alarme e timer: \"me acorda às 7\", \"timer de 10 minutos\"\n• lembretes: \"me lembra de pagar a conta amanhã às 9\"\n• dizer a hora e a data\n• responder perguntas: \"quem inventou o telefone?\", \"vai chover amanhã?\""
        private const val EXAMPLES_EN = "• open apps: \"open WhatsApp\"\n• play music: \"play Coldplay\", \"pause\", \"next\"\n" +
            "• alarms and timers: \"wake me up at 7\", \"set a timer for 10 minutes\"\n• reminders: \"remind me to call mom tomorrow at 9\"\n• tell the time and date\n• answer questions: \"who invented the telephone?\", \"will it rain tomorrow?\""

        private val SPACES = Regex("\\s+")
        private val CANCEL = Regex(
            "(?:(?:nao|ah|ok|entao|no) )*(?:cancel(?:a|ar|e)?|deix[ae](?: isso)?(?: (?:pra|para) la| quieto)?|esquec[ae](?: isso)?|nao precis[ao](?: mais)?|nao quero(?: mais)?|desist[oi]\\w*|nada|nao|" +
                "never ?mind|forget it|no|stop)(?: (?:aquila|obrigad[oa]|por favor|thanks|please))?",
        )
        private val YES = Regex("(?:(?:sim|quero|pode(?: ser)?|claro|aceito|isso|bora|manda|coloca|toca|com certeza|por favor|yes|yeah|yep|sure|please|ok|okay|go ahead)(?: |$))+(?:sim|obrigad[oa]|aquila|thanks)?")
        private val LOOSE = setOf("sim", "nao", "yes", "no", "nope")
        private val NEW_QUESTION = Regex("^(?:quem|qual|quais|quando|onde|quanto|quantos|quantas|por ?que|o que|como|me (?:diz|diga|fala|conta|explica)|who|what|when|where|how|why|which)\\b")
        private val AGAIN = Regex("(?:pesquis[ae]r?|procur[ae]r?|busc[ae]r?|busque|atualiz[ae]r?|search|refresh|look it up)(?: isso| this| it)?(?: de novo| novamente| outra vez| again)?")
        private val SEARCH = Regex("^(?:(?:pesquis[ae]r?|procur[ae]r?|busc[ae]r?|busque)\\s+(?:na internet\\s+)?(?:(?:sobre|por)\\s+)?|(?:search|look up|google)\\s+(?:the web\\s+)?(?:for\\s+)?)(?=\\S)")

        private val ENGLISH = Regex("\\b(?:hey|hi|hello|good|how|what|thanks?|bye|goodbye|see|who|are|your?|joke|laugh|i'?m|am|i|never|got|cool|great|al(?:l )?right|die|myself|my|don'?t)\\b")
        private val GREETINGS = mapOf(
            "bom dia" to "Bom dia", "boa tarde" to "Boa tarde", "boa noite" to "Boa noite",
            "good morning" to "Good morning", "good afternoon" to "Good afternoon", "good evening" to "Good evening",
        )

        private val NICKNAMES = mapOf(
            "zap" to "com.whatsapp", "zapzap" to "com.whatsapp", "whats" to "com.whatsapp", "insta" to "com.instagram.android",
            "face" to "com.facebook.katana", "navegador" to "com.android.chrome", "browser" to "com.android.chrome",
            "configuracoes" to "com.android.settings", "ajustes" to "com.android.settings", "settings" to "com.android.settings",
        )
        private val MUSIC_PACKAGES = mapOf(
            "spotify" to "com.spotify.music", "youtube music" to "com.google.android.apps.youtube.music",
            "youtube" to "com.google.android.youtube", "deezer" to "deezer.android.app", "amazon music" to "com.amazon.mp3",
            "apple music" to "com.apple.android.music", "tidal" to "com.aspiro.tidal", "soundcloud" to "com.soundcloud.android",
            "samsung music" to "com.sec.android.app.music",
        )
        private val PREFERRED = listOf("com.spotify.music", "com.google.android.apps.youtube.music", "deezer.android.app")

        fun locale(lang: Lang): Locale = if (lang == Lang.PT) Locale.forLanguageTag("pt-BR") else Locale.US

        fun moment(at: LocalDateTime, days: Set<DayOfWeek>, lang: Lang, now: LocalDateTime, times: List<LocalTime> = listOf(at.toLocalTime())): String {
            val pt = lang == Lang.PT
            fun name(day: DayOfWeek) = day.getDisplayName(TextStyle.FULL, locale(lang)).removeSuffix("-feira")
            val date = at.toLocalDate()
            val day = when {
                days.size == 7 -> if (pt) "todo dia" else "every day"
                days.isNotEmpty() -> (if (pt) "toda semana: " else "every ") + days.sorted().joinToString(", ", transform = ::name)
                date == now.toLocalDate() -> if (pt) "hoje" else "today"
                date == now.toLocalDate().plusDays(1) -> if (pt) "amanhã" else "tomorrow"
                pt -> "${name(at.dayOfWeek)}, ${date.format(DateTimeFormatter.ofPattern("dd/MM"))}"
                else -> "${name(at.dayOfWeek)}, ${date.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))}"
            }
            val hours = times.sorted().map { it.format(HOUR) }
            val list = if (hours.size == 1) hours[0] else hours.dropLast(1).joinToString(", ") + (if (pt) " e " else " and ") + hours.last()
            return "$day ${if (pt) "às" else "at"} $list"
        }

        fun length(seconds: Int, lang: Lang): String {
            val pt = lang == Lang.PT
            fun part(n: Int, one: String, many: String) = if (n == 0) null else "$n ${if (n == 1) one else many}"
            return listOfNotNull(
                part(seconds / 3600, if (pt) "hora" else "hour", if (pt) "horas" else "hours"),
                part(seconds / 60 % 60, if (pt) "minuto" else "minute", if (pt) "minutos" else "minutes"),
                part(seconds % 60, if (pt) "segundo" else "second", if (pt) "segundos" else "seconds"),
            ).joinToString(if (pt) " e " else " and ")
        }
    }
}
