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

/** [fresh] ignora o que está salvo; [city] só vale para previsão do tempo. */
class Question(val text: String, val fresh: Boolean = false, val city: String? = null)

class InstalledApp(val label: String, val packageName: String, val component: ComponentName)

/** Decide o que fazer com cada pedido. Só o que a pessoa fala ou escreve no aplicativo chega aqui. */
class Brain(private val context: Context, private val prefs: Prefs, private val reminders: Reminders, private val habits: Habits = Habits(context)) {
    private var pending: String? = null
    private var pendingWeather: String? = null
    private var lastQuestion: Question? = null

    /** O que falta responder e o assunto atual, para quando o Android recria a tela. */
    var state: Array<String?>
        get() = arrayOf(pending, pendingWeather, lastQuestion?.text, lastQuestion?.city)
        set(value) {
            pending = value[0]
            pendingWeather = value[1]
            lastQuestion = value[2]?.let { Question(it, city = value[3]) }
        }

    fun answer(input: String, now: LocalDateTime = LocalDateTime.now()): Reply {
        val waiting = pending
        pending = null
        val weather = pendingWeather
        pendingWeather = null
        val parser = CommandParser(now)
        val direct = parser.parse(input)
        // "ligar para a mãe" pode ser o texto do lembrete que faltava
        if (waiting != null && (direct == null || direct == Command.Unsupported)) {
            val full = "$waiting $input"
            val command = parser.parse(full)
            if (command != null && command !is Command.Ask && command != Command.Unsupported) return run(command, full, detectLang(waiting, prefs.lang), now)
        }
        val lang = detectLang(input, prefs.lang)
        if (direct != null) return run(direct, input, lang, now)
        if (weather != null) {
            val city = Weather.cleanCity(input)
            prefs.city = city
            return ask(Question(weather, city = city), detectLang(weather, prefs.lang))
        }
        return question(input.trim(), lang)
    }

    private fun question(input: String, lang: Lang): Reply {
        val f = fold(input).trimEnd('.', '!', '?', ' ')
        if (AGAIN.matches(f)) {
            val last = lastQuestion ?: return Reply(if (lang == Lang.PT) "O que devo pesquisar?" else "What should I look up?", lang)
            return ask(Question(last.text, fresh = true, city = last.city), detectLang(last.text, lang))
        }
        if (Weather.matches(input)) {
            val city = Weather.cityIn(input) ?: prefs.city
            if (city == null) {
                pendingWeather = input
                return Reply(if (lang == Lang.PT) "De qual cidade?" else "For which city?", lang, asks = true)
            }
            return ask(Question(input, city = city), lang)
        }
        val search = SEARCH.find(f)
        return if (search == null) ask(Question(input), lang)
        else ask(Question(input.substring(search.range.last + 1), fresh = true), lang)
    }

    private fun ask(question: Question, lang: Lang): Reply {
        lastQuestion = question
        val habit = question.city?.let { city ->
            if (lang == Lang.PT) Habit(HabitKind.WEATHER, "Tempo em $city", "previsão do tempo em $city") else Habit(HabitKind.WEATHER, "Weather in $city", "weather in $city")
        }
        return Reply("", lang, question = question, habit = habit)
    }

    private fun run(command: Command, input: String, lang: Lang, now: LocalDateTime): Reply {
        fun say(pt: String, en: String) = if (lang == Lang.PT) pt else en
        fun reply(pt: String, en: String) = Reply(say(pt, en), lang)
        return when (command) {
            is Command.Greet -> greet(command.kind, fold(input), lang)
            is Command.OpenApp -> openApp(command.name, lang)
            is Command.PlayMusic -> play(command, lang)
            Command.PlayFavorite -> {
                val favorite = habits.suggest(now, 1, HabitKind.MUSIC).firstOrNull()?.let { CommandParser(now).parse(it.phrase) as? Command.PlayMusic }
                if (favorite == null) reply("Ainda não sei do que você gosta. Peça algumas músicas primeiro.", "I don't know what you like yet. Ask me for some music first.")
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
                val (code, pt, en) = when (command.key) {
                    MediaKey.PAUSE -> Triple(KeyEvent.KEYCODE_MEDIA_PAUSE, "Pausei.", "Paused.")
                    MediaKey.RESUME -> Triple(KeyEvent.KEYCODE_MEDIA_PLAY, "Continuando.", "Resuming.")
                    MediaKey.NEXT -> Triple(KeyEvent.KEYCODE_MEDIA_NEXT, "Próxima.", "Next one.")
                    MediaKey.PREVIOUS -> Triple(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Voltando uma.", "Going back one.")
                }
                val audio = context.getSystemService(AudioManager::class.java)
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                reply(pt, en)
            }
            is Command.SetAlarm -> Reply(
                say("Alarme para ${moment(command.at, command.days, lang, now)}.", "Alarm set for ${moment(command.at, command.days, lang, now)}."),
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
                say("Timer de ${length(command.seconds, lang)}.", "Timer set for ${length(command.seconds, lang)}."),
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
                Reply(say("Vou lembrar $moment: ${command.text}", "I'll remind you $moment: ${command.text}"), lang, needsNotifications = true)
            }
            is Command.Ask -> {
                pending = input
                val question = when (command.missing) {
                    Missing.REMINDER_TIME -> say("Quando devo lembrar?", "When should I remind you?")
                    Missing.REMINDER_TEXT -> say("Do que devo lembrar?", "What should I remind you about?")
                    Missing.ALARM_TIME -> say("Para que horas?", "For what time?")
                    Missing.TIMER_LENGTH -> say("De quanto tempo?", "For how long?")
                }
                Reply(question, lang, asks = true)
            }
            Command.TimeHasPassed -> reply("Esse horário de hoje já passou. Diga outro.", "That time has already passed today. Try another one.")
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
                if (all.isEmpty()) reply("Você não tem lembretes.", "You have no reminders.")
                else Reply(
                    say("Seus lembretes:", "Your reminders:") +
                        all.joinToString("") { "\n• ${it.text}, ${if (it.missed(now)) say("não avisado: ", "missed: ") else ""}${moment(it.at, it.days, lang, now)}" } +
                        say("\nPara apagar, abra o menu.", "\nTo delete one, open the menu."),
                    lang,
                )
            }
            Command.TellTime -> now.format(HOUR).let { reply("São $it.", "It's $it.") }
            Command.TellDate -> {
                val locale = locale(lang)
                val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
                val month = now.month.getDisplayName(TextStyle.FULL, locale)
                reply("Hoje é $day, ${now.dayOfMonth} de $month de ${now.year}.", "Today is $day, $month ${now.dayOfMonth}, ${now.year}.")
            }
            Command.Unsupported -> reply(
                "Isso eu ainda não faço, e o pedido não saiu do celular. Se era uma pergunta, comece com \"pesquisa\".",
                "I can't do that yet, and your request didn't leave this phone. If it was a question, start with \"search\".",
            )
            Command.Help -> reply("Eu posso:\n$EXAMPLES_PT", "I can:\n$EXAMPLES_EN")
        }
    }

    private fun greet(kind: Courtesy, f: String, usual: Lang): Reply {
        val lang = when {
            ENGLISH.containsMatchIn(f) -> Lang.EN
            f.trim(' ', '.', '!', '?') == "aquila" -> usual
            else -> Lang.PT
        }
        val pt = lang == Lang.PT
        return Reply(when (kind) {
            Courtesy.HELLO -> {
                val time = GREETINGS.entries.firstOrNull { it.key in f }?.value ?: if (pt) "Oi!" else "Hi!"
                if (pt) "$time Como posso ajudar?" else "$time How can I help?"
            }
            Courtesy.HOW_ARE_YOU -> if (pt) "Tudo certo por aqui. Como posso ajudar?" else "All good here. How can I help?"
            Courtesy.THANKS -> if (pt) "De nada!" else "You're welcome!"
            Courtesy.BYE -> if (pt) "Até logo!" else "See you!"
        }, lang)
    }

    fun installedApps(): List<InstalledApp> {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName, ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
    }

    /** Aplicativos que aceitam o pedido "toque isto". */
    fun musicApps(): List<InstalledApp> {
        val able = context.packageManager.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0)
            .map { it.activityInfo.packageName }.toSet()
        return installedApps().filter { it.packageName in able }.distinctBy { it.packageName }.sortedBy { it.label }
    }

    private fun launch(app: InstalledApp) = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    private fun openApp(name: String, lang: Lang): Reply {
        val apps = installedApps()
        val app = NICKNAMES[fold(name)]?.let { pkg -> apps.find { it.packageName == pkg } }
            ?: bestMatch(name, apps.map { it.label })?.let { apps[it] }
        val pt = lang == Lang.PT
        return if (app == null) Reply(if (pt) "Não encontrei \"$name\" no celular." else "I couldn't find \"$name\" on this phone.", lang)
        else Reply(
            if (pt) "Abrindo ${app.label}." else "Opening ${app.label}.", lang, launch(app),
            if (pt) "Não consegui abrir ${app.label}." else "I couldn't open ${app.label}.",
            habit = Habit(HabitKind.APP, app.label, if (pt) "abre ${app.label}" else "open ${app.label}"),
        )
    }

    private fun play(command: Command.PlayMusic, lang: Lang): Reply {
        val pt = lang == Lang.PT
        val able = musicApps()
        val app = if (command.app != null) {
            val wanted = MUSIC_PACKAGES[command.app]
            installedApps().find { it.packageName == wanted }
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
            else -> return Reply(if (pt) "Abrindo ${app.label}." else "Opening ${app.label}.", lang, launch(app), failure)
        }.setPackage(app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // quem toca é o outro aplicativo: aqui só dá para dizer que o pedido foi feito
        return Reply(if (pt) "Pedi $what no ${app.label}." else "Asked ${app.label} for $what.", lang, intent, failure, habit = habit)
    }

    companion object {
        private val HOUR = DateTimeFormatter.ofPattern("HH:mm")
        private const val EXAMPLES_PT = "• abrir aplicativos: \"abre o WhatsApp\"\n• tocar música: \"toca Djavan\", \"pausa\", \"próxima\"\n" +
            "• alarme e timer: \"me acorda às 7\", \"timer de 10 minutos\"\n• lembretes: \"me lembra de pagar a conta amanhã às 9\"\n• dizer a hora e a data\n• responder perguntas: \"quem inventou o telefone?\", \"vai chover amanhã?\""
        private const val EXAMPLES_EN = "• open apps: \"open WhatsApp\"\n• play music: \"play Coldplay\", \"pause\", \"next\"\n" +
            "• alarms and timers: \"wake me up at 7\", \"set a timer for 10 minutes\"\n• reminders: \"remind me to call mom tomorrow at 9\"\n• tell the time and date\n• answer questions: \"who invented the telephone?\", \"will it rain tomorrow?\""

        private val AGAIN = Regex("(?:pesquis[ae]r?|procur[ae]r?|busc[ae]r?|busque|atualiz[ae]r?|search|refresh|look it up)(?: isso| this| it)?(?: de novo| novamente| outra vez| again)?")
        private val SEARCH = Regex("^(?:(?:pesquis[ae]r?|procur[ae]r?|busc[ae]r?|busque)\\s+(?:na internet\\s+)?(?:(?:sobre|por)\\s+)?|(?:search|look up|google)\\s+(?:the web\\s+)?(?:for\\s+)?)(?=\\S)")

        private val ENGLISH = Regex("\\b(?:hey|hi|hello|good|how|what|thanks?|bye|goodbye|see)\\b")
        private val GREETINGS = mapOf(
            "bom dia" to "Bom dia!", "boa tarde" to "Boa tarde!", "boa noite" to "Boa noite!",
            "good morning" to "Good morning!", "good afternoon" to "Good afternoon!", "good evening" to "Good evening!",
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

        fun moment(at: LocalDateTime, days: Set<DayOfWeek>, lang: Lang, now: LocalDateTime): String {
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
            return "$day ${if (pt) "às" else "at"} ${at.format(HOUR)}"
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
