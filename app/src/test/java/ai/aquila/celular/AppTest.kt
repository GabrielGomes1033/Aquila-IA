package ai.aquila.celular

import android.Manifest
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h892dp-420dpi")
class AppTest {
    private lateinit var app: Application
    private val now = LocalDateTime.of(2026, 12, 29, 10, 0)
    private val spotify = "com.spotify.music"

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
        Session.reset(1)
        install("Spotify", spotify, plays = true)
        install("WhatsApp", "com.whatsapp", plays = false)
        install("YouTube Music", "com.google.android.apps.youtube.music", plays = true)
        Prefs(app).learn = true
    }

    private fun press(button: Int) {
        ShadowAlertDialog.getLatestAlertDialog().getButton(button).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun install(label: String, pkg: String, plays: Boolean) {
        val pm = shadowOf(app.packageManager)
        val component = ComponentName(pkg, "$pkg.Main")
        pm.installPackage(PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply { packageName = pkg; name = label; nonLocalizedLabel = label }
        })
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        if (plays) pm.addIntentFilterForActivity(component, IntentFilter(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply { addCategory(Intent.CATEGORY_DEFAULT) })
    }

    private fun brain() = Brain(app, Prefs(app), Reminders(app))

    @Test fun opensInstalledApp() {
        val reply = brain().answer("abre o zap", now)
        assertEquals("Abrindo WhatsApp.", reply.text)
        assertEquals("com.whatsapp", reply.open!!.component!!.packageName)
        assertNull(brain().answer("abre o Netflix", now).open)
    }

    @Test fun musicGoesToChosenApp() {
        assertEquals(spotify, brain().answer("toca Djavan", now).open!!.`package`)
        Prefs(app).musicApp = "com.google.android.apps.youtube.music"
        val reply = brain().answer("toca Djavan", now)
        assertEquals("com.google.android.apps.youtube.music", reply.open!!.`package`)
        assertEquals("Djavan", reply.open!!.getStringExtra("query"))
        assertEquals(spotify, brain().answer("play Adele on Spotify", now).open!!.`package`)
        assertNull(brain().answer("toca Djavan no Deezer", now).open)
    }

    @Test fun alarmUsesClockDays() {
        val intent = brain().answer("me acorda às 6h de segunda a sexta", now).open!!
        assertEquals(AlarmClock.ACTION_SET_ALARM, intent.action)
        assertEquals(6, intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(listOf(2, 3, 4, 5, 6), intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS))
    }

    @Test fun asksForWhatIsMissing() {
        val brain = brain()
        val question = brain.answer("me lembra de comprar pão", now)
        assertTrue(question.asks)
        assertEquals("Vou lembrar hoje às 18:00: Comprar pão", brain.answer("às 18h", now).text)
        // mudar de assunto abandona a pergunta
        brain.answer("coloca um alarme", now)
        assertEquals("Abrindo WhatsApp.", brain.answer("abre o WhatsApp", now).text)
        assertTrue(brain.answer("às 7", now).open == null)
    }

    @Test fun reminderNotifiesOnceAndRepeats() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val reminders = Reminders(app)
        val once = reminders.add("Uma vez", now.plusHours(1), emptySet())
        val daily = reminders.add("Todo dia", now.withHour(9), DayOfWeek.entries.toSet())
        assertEquals(2, shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.size)
        reminders.fire(once.id, now)
        reminders.fire(daily.id, now)
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(listOf("Uma vez", "Todo dia"), shown.map { it.extras.getString("android.title") })
        assertEquals(listOf(daily.copy(at = now.withHour(9).plusDays(1))), reminders.all())
    }

    @Test fun reminderIsKeptWhenItCannotNotify() {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        val reminders = Reminders(app)
        reminders.fire(reminders.add("Importante", now, emptySet()).id, now)
        assertEquals(1, reminders.all().size)
    }

    @Test fun deleteCancelsAndRebootRestores() {
        val reminders = Reminders(app)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val a = reminders.add("A", now.plusDays(1), emptySet())
        reminders.add("B", now.plusDays(2), emptySet())
        reminders.delete(a.id)
        assertEquals(1, alarms.scheduledAlarms.size)
        alarms.scheduledAlarms.toList().forEach { app.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
        RescheduleReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(1, alarms.scheduledAlarms.size)
    }

    @Test fun openingRestoresWhatForceStopCancelled() {
        val manager = app.getSystemService(AlarmManager::class.java)
        val ana = Profiles(app).create("Ana", "12345"); val bia = Profiles(app).create("Bia", null)
        val real = LocalDateTime.now()
        Reminders(app, ana.id).add("Da Ana", real.plusDays(1), emptySet())
        Reminders(app, bia.id).add("Da Bia", real.plusDays(2), setOf(DayOfWeek.MONDAY))
        val before = shadowOf(manager).scheduledAlarms.map { it.triggerAtMs }.sorted()
        assertEquals(2, before.size)
        shadowOf(manager).scheduledAlarms.toList().forEach { manager.cancel(it.operation!!) }
        Session.reset(null)
        val main = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertEquals("ainda pede o PIN", LoginActivity::class.java.name, shadowOf(main).nextStartedActivity.component!!.className)
        assertEquals("os de todos, na mesma hora", before, shadowOf(manager).scheduledAlarms.map { it.triggerAtMs }.sorted())
        Session.reset(null)
        Robolectric.buildActivity(MainActivity::class.java).create()
        assertEquals("abrir de novo não repete", before, shadowOf(manager).scheduledAlarms.map { it.triggerAtMs }.sorted())
    }

    @Test fun openingShowsALateReminderOnce() {
        val reminders = Reminders(app)
        val real = LocalDateTime.now()
        reminders.add("Atrasado", real.minusHours(1), emptySet())
        val daily = reminders.add("Todo dia", real.minusHours(2), DayOfWeek.entries.toSet())
        repeat(2) {
            Robolectric.buildActivity(MainActivity::class.java).setup()
            // o que já passou da hora o Android entrega logo
            shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.filter { it.triggerAtMs <= System.currentTimeMillis() }.forEach { it.operation!!.send() }
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals(setOf("Atrasado", "Todo dia"), shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.map { it.extras.getString("android.title") }.toSet())
        assertEquals(2, shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.size)
        assertEquals(daily.id, reminders.all().single().id)
        assertTrue(reminders.all().single().at > real)
    }

    @Test fun screens() {
        val main = Robolectric.buildActivity(MainActivity::class.java).setup()
        val root = main.get().findViewById<ViewGroup>(android.R.id.content)
        picture(root, "inicio")
        for (text in listOf("abre o WhatsApp", "me lembra de pagar a conta de luz amanhã às 9")) {
            views(root).filterIsInstance<EditText>().first().setText(text)
            views(root).first { it.contentDescription == app.getString(R.string.send) }.performClick()
            shadowOf(Looper.getMainLooper()).idle()
        }
        val texts = views(root).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue("Abrindo WhatsApp." in texts)
        assertTrue(texts.any { it.startsWith("Vou lembrar amanhã às 09:00") })
        assertEquals("com.whatsapp", shadowOf(main.get()).nextStartedActivity.component!!.packageName)
        picture(root, "conversa")

        val menu = Robolectric.buildActivity(MenuActivity::class.java).setup()
        val menuRoot = menu.get().findViewById<ViewGroup>(android.R.id.content)
        picture(menuRoot, "menu")
        views(menuRoot).first { it.contentDescription?.startsWith("Apagar") == true }.performClick()
        press(AlertDialog.BUTTON_NEGATIVE)
        assertEquals(1, Reminders(app).all().size)
        views(menuRoot).first { it.contentDescription?.startsWith("Apagar") == true }.performClick()
        press(AlertDialog.BUTTON_POSITIVE)
        assertTrue(Reminders(app).all().isEmpty())
    }

    @Test fun menuListsMusicAppsAfterOpening() {
        Prefs(app).musicApp = spotify
        val root = Robolectric.buildActivity(MenuActivity::class.java).setup().get().findViewById<ViewGroup>(android.R.id.content)
        fun choices() = views(root).filterIsInstance<android.widget.RadioButton>()
        val end = System.currentTimeMillis() + 5000
        while (choices().size < 2 && System.currentTimeMillis() < end) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }
        assertEquals("Automático", choices().first().text)
        assertEquals("Spotify", choices().single { it.isChecked }.text)
    }

    private fun repeat(brain: Brain, text: String, vararg at: LocalDateTime) = at.forEach { Habits(app).record(brain.answer(text, it).habit!!, it) }

    @Test fun suggestsByTimeOfDay() {
        val brain = brain()
        val days = (1L..4L)
        days.forEach { repeat(brain, "toca Djavan", now.minusDays(it).withHour(8)) }
        days.forEach { repeat(brain, "abre o WhatsApp", now.minusDays(it).withHour(20)) }
        repeat(brain, "abre o Spotify", now.minusDays(1))
        val habits = Habits(app)
        assertEquals(listOf("Djavan", "WhatsApp"), habits.suggest(now.withHour(8)).map { it.label })
        assertEquals(listOf("WhatsApp", "Djavan"), habits.suggest(now.withHour(21)).map { it.label })
        // o que acabou de ser usado não é sugerido de novo
        repeat(brain, "abre o zap", now)
        assertEquals(listOf("Djavan"), habits.suggest(now).map { it.label })
    }

    @Test fun suggestionsRepeatTheSameAction() {
        val brain = brain()
        for (text in listOf("toca Djavan", "toca Adele no YouTube Music", "abre o zap", "timer de 1 hora e 20 minutos", "me acorda às 7", "vai chover em Curitiba?", "open WhatsApp", "play Adele on Spotify")) {
            val first = brain.answer(text, now)
            val again = brain.answer(first.habit!!.phrase, now)
            assertEquals(text, first.habit!!.key, again.habit?.key)
            assertEquals(text, first.open?.`package`, again.open?.`package`)
            assertEquals(text, first.open?.action, again.open?.action)
        }
        assertNull(brain.answer("me acorda às 6 todo dia", now).habit)
        assertNull("perguntas não são anotadas", brain.answer("sintomas de gripe", now).habit)
    }

    @Test fun favoriteAndForget() {
        val brain = brain()
        assertNull(brain.answer("toca algo que eu gosto", now).open)
        repeat(brain, "toca Djavan", now.minusDays(1), now.minusDays(2))
        assertEquals("Djavan", brain.answer("toca algo que eu gosto", now).open!!.getStringExtra("query"))
        assertTrue("Djavan, 2x" in brain.answer("o que você sabe sobre mim", now).text)
        val habits = Habits(app)
        habits.record(habits.all().single().habit, now.minusDays(200))
        habits.record(Habit(HabitKind.APP, "X", "abre X"), now)
        assertEquals("o antigo sai", 2, habits.all().first().times.size)
        habits.delete(habits.all().first().habit)
        assertEquals(listOf("X"), habits.all().map { it.habit.label })
        habits.clear()
        assertTrue(habits.all().isEmpty())
    }

    @Test fun chipsShowAndLearningCanBeTurnedOff() {
        val real = LocalDateTime.now()
        repeat(brain(), "abre o WhatsApp", real.minusDays(1), real.minusDays(2))
        repeat(brain(), "toca Djavan", real.minusDays(1), real.minusDays(2), real.minusDays(3))
        val main = Robolectric.buildActivity(MainActivity::class.java).setup()
        val root = main.get().findViewById<ViewGroup>(android.R.id.content)
        fun chip(name: String) = views(root).find { it.contentDescription == "Sugestão: $name" }
        picture(root, "sugestoes")
        chip("WhatsApp")!!.performClick()
        assertEquals("com.whatsapp", shadowOf(main.get()).nextStartedActivity.component!!.packageName)
        assertEquals(3, Habits(app).all().find { it.habit.label == "WhatsApp" }!!.times.size)
        assertNull(chip("WhatsApp"))
        Prefs(app).learn = false
        main.pause().resume()
        assertNull(chip("Djavan"))
        views(root).filterIsInstance<EditText>().first().setText("toca Djavan")
        views(root).first { it.contentDescription == app.getString(R.string.send) }.performClick()
        assertEquals("desligado não anota", 3, Habits(app).all().find { it.habit.label == "Djavan" }!!.times.size)
        picture(Robolectric.buildActivity(MenuActivity::class.java).setup().get().findViewById(android.R.id.content), "menu")
    }

    @Test fun assistButtonAsksForMicrophone() {
        val activity = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_ASSIST)).setup().get()
        assertNull("explica antes de pedir", shadowOf(activity).lastRequestedPermission)
        press(AlertDialog.BUTTON_POSITIVE)
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), shadowOf(activity).lastRequestedPermission.requestedPermissions.toList())
    }

    @Test fun asksOnceBeforeLearning() {
        Prefs(app).clear()
        val main = Robolectric.buildActivity(MainActivity::class.java).setup()
        val root = main.get().findViewById<ViewGroup>(android.R.id.content)
        fun open() {
            views(root).filterIsInstance<EditText>().first().setText("abre o WhatsApp")
            views(root).first { it.contentDescription == app.getString(R.string.send) }.performClick()
        }
        open()
        assertTrue("sem resposta não anota", Habits(app).all().isEmpty())
        press(AlertDialog.BUTTON_POSITIVE) // boas-vindas
        press(AlertDialog.BUTTON_POSITIVE) // aprender
        assertTrue(Prefs(app).learn)
        open()
        assertEquals(1, Habits(app).all().size)
        ShadowAlertDialog.reset()
        main.pause().resume()
        assertNull(ShadowAlertDialog.getLatestAlertDialog())
    }

    @Test fun unsupportedOrderIsNotAQuestionButCanBeAReminder() {
        val brain = brain()
        val reply = brain.answer("liga para a mãe", now)
        assertNull(reply.question)
        assertTrue(reply.text.startsWith("Isso eu ainda não faço"))
        brain.answer("me lembra amanhã às 9", now)
        assertEquals("Vou lembrar amanhã às 09:00: Ligar para a mãe", brain.answer("ligar para a mãe", now).text)
        assertEquals("liga para a mãe", brain.answer("pesquisa liga para a mãe", now).question!!.text)
    }

    @Test fun greetingIsAnsweredWithoutSearching() {
        fun say(text: String) = brain().answer(text, now).also { assertNull(it.question) }.text
        assertEquals("Oi! Como posso ajudar?", say("Olá"))
        assertEquals("Boa noite! Como posso ajudar?", say("oi, boa noite"))
        assertEquals("Good morning! How can I help?", say("Good morning"))
        assertEquals("De nada!", say("obrigado"))
        assertEquals("See you!", say("bye"))
        assertEquals("a ola", brain().answer("pesquisa a ola", now).question!!.text)
        assertEquals(true, brain().answer("hoje foi um dia difícil", now).question!!.chat)
        assertEquals(false, brain().answer("bom dia, quem inventou o telefone?", now).question!!.chat)
        assertEquals("quem inventou o telefone?", brain().answer("bom dia, quem inventou o telefone?", now).question!!.text)
    }

    @Test fun missedReminderIsKeptAndShownLater() {
        val manager = app.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationsEnabled(false)
        val reminders = Reminders(app)
        val real = LocalDateTime.now()
        val daily = reminders.add("Remédio", real.minusHours(1), DayOfWeek.entries.toSet())
        reminders.fire(daily.id, real)
        reminders.fire(daily.id, real)
        assertEquals("um só item perdido", listOf(true, false), reminders.all().map { it.missed(real) })
        val menu = Robolectric.buildActivity(MenuActivity::class.java).setup()
        assertTrue(views(menu.get().findViewById(android.R.id.content)).any { (it as? TextView)?.text == app.getString(R.string.notify_off) })
        shadowOf(manager).setNotificationsEnabled(true)
        menu.pause().resume()
        assertEquals(1, shadowOf(manager).allNotifications.size)
        assertEquals(listOf(daily.id), reminders.all().map { it.id })
        assertFalse(views(menu.get().findViewById(android.R.id.content)).any { (it as? TextView)?.text == app.getString(R.string.notify_off) })
    }

    @Test fun wipeRemovesEverything() {
        val prefs = Prefs(app); prefs.city = "Curitiba"
        Reminders(app).add("A", now.plusYears(1), emptySet())
        Habits(app).record(Habit(HabitKind.APP, "X", "abre X"))
        val t = System.currentTimeMillis()
        SavedAnswers(app).save("k", "q", "a", emptyList(), t, t)
        Misses(app).add(Miss("a", null, "b", Want.CHAT, now))
        val menu = Robolectric.buildActivity(MenuActivity::class.java).setup().get()
        views(menu.findViewById(android.R.id.content)).first { (it as? TextView)?.text == app.getString(R.string.wipe) }.performClick()
        press(AlertDialog.BUTTON_POSITIVE)
        assertTrue(Reminders(app).all().isEmpty() && Habits(app).all().isEmpty() && SavedAnswers(app).all().isEmpty() && Misses(app).all().isEmpty())
        assertTrue(shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.isEmpty())
        assertNull(prefs.city)
        assertFalse(prefs.learnAnswered)
        val next = shadowOf(menu).nextStartedActivity
        assertEquals(MainActivity::class.java.name, next.component!!.className)
        assertTrue(next.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
    }

    @Test fun localOnlyRefusesVoiceThatNeedsTheInternet() {
        var message: String? = null
        val events = object : Voice.Events {
            override fun onPartial(text: String) = Unit
            override fun onHeard(text: String) = Unit
            override fun onListenEnd(text: String?) { message = text }
            override fun onSpeakEnd() = Unit
        }
        org.robolectric.shadows.ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)
        val voice = Voice(app, events) { true }
        voice.listen(Lang.PT)
        assertTrue(message!!.startsWith("Este celular não reconhece voz sem usar a internet"))
        assertFalse(voice.listening)
        org.robolectric.shadows.ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        voice.listen(Lang.PT)
        assertTrue(voice.listening)
        voice.close()
    }

    @Test fun conversationSurvivesRecreation() {
        val main = Robolectric.buildActivity(MainActivity::class.java).setup()
        fun all() = views(main.get().findViewById(android.R.id.content))
        fun type(text: String) = all().filterIsInstance<EditText>().first().setText(text)
        type("me lembra de comprar pão")
        all().first { it.contentDescription == app.getString(R.string.send) }.performClick()
        type("às 1")
        main.recreate()
        shadowOf(Looper.getMainLooper()).idle()
        val texts = all().filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts.toString(), "me lembra de comprar pão" in texts && "Quando devo lembrar?" in texts && "às 1" in texts)
        type("amanhã às 18h")
        all().first { it.contentDescription == app.getString(R.string.send) }.performClick()
        assertEquals("Comprar pão", Reminders(app).all().single().text)
    }

    @Test fun wrongAnswersAreKeptOnlyWhenThePersonAsks() {
        val main = Robolectric.buildActivity(MainActivity::class.java).setup()
        fun all() = views(main.get().findViewById(android.R.id.content))
        fun say(text: String) {
            all().filterIsInstance<EditText>().first().setText(text)
            all().first { it.contentDescription == app.getString(R.string.send) }.performClick()
        }
        fun texts(id: Int) = all().filter { (it as? TextView)?.text?.toString() == app.getString(id) }
        say("ajuda")
        say("quanto é 2 mais 2")
        assertEquals("só na última resposta", 1, texts(R.string.miss).size)
        val button = texts(R.string.miss).single()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(button.height >= 48 * app.resources.displayMetrics.density - 1)
        button.performClick()
        press(AlertDialog.BUTTON_NEGATIVE)
        assertTrue("cancelar não guarda", Misses(app).all().isEmpty())
        button.performClick()
        shadowOf(ShadowAlertDialog.getLatestAlertDialog()).clickOnItem(Want.CHAT.ordinal)
        shadowOf(Looper.getMainLooper()).idle()
        val miss = Misses(app).all().single()
        assertEquals(listOf("quanto é 2 mais 2", "ajuda", Want.CHAT), listOf(miss.phrase, miss.before, miss.want))
        assertTrue(miss.reply, "4" in miss.reply)
        assertEquals(0, texts(R.string.miss).size)
        picture(main.get().findViewById(android.R.id.content), "nao-era-isso")
        main.recreate()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("continua marcada", listOf(0, 1), listOf(texts(R.string.miss).size, texts(R.string.miss_noted).size))
        say("ajuda")
        assertEquals(1, texts(R.string.miss).size)
        main.recreate()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("volta com a tela", 1, texts(R.string.miss).size)
    }

    @Test fun wrongAnswersCanBeSharedAndDeleted() {
        Misses(app).add(Miss("a|b\nc", null, "r", Want.ACTION, now))
        Misses(app).add(Miss("segunda", "primeira", "resposta", Want.REPLY, now))
        val menu = Robolectric.buildActivity(MenuActivity::class.java).setup().get()
        fun button(text: String) = views(menu.findViewById(android.R.id.content)).first { (it as? TextView)?.text?.toString() == text || it.contentDescription == text }
        picture(menu.findViewById(android.R.id.content), "menu-nao-era-isso")
        button(app.getString(R.string.misses_share, 2)).performClick()
        assertNull("avisa antes", shadowOf(menu).nextStartedActivity)
        press(AlertDialog.BUTTON_POSITIVE)
        @Suppress("DEPRECATION") val sent = shadowOf(menu).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("AQUILA ${BuildConfig.VERSION_NAME}\nACTION||a/b c|r\nREPLY|primeira|segunda|resposta", sent.getStringExtra(Intent.EXTRA_TEXT))
        button("${app.getString(R.string.delete)}: segunda").performClick()
        assertEquals("a|b c", Misses(app).all().single().phrase)
        button(app.getString(R.string.misses_clear)).performClick()
        press(AlertDialog.BUTTON_POSITIVE)
        assertTrue(Misses(app).all().isEmpty())
    }

    @Test fun updatingKeepsWhatWasThere() {
        val file = app.getDatabasePath(Database.file(1)).apply { parentFile!!.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, at TEXT NOT NULL, days TEXT NOT NULL)")
            db.execSQL("CREATE TABLE answers (id INTEGER PRIMARY KEY AUTOINCREMENT, key TEXT NOT NULL UNIQUE, question TEXT NOT NULL, text TEXT NOT NULL, sources TEXT NOT NULL, created INTEGER NOT NULL, expires INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE habits (id INTEGER PRIMARY KEY AUTOINCREMENT, key TEXT NOT NULL, kind TEXT NOT NULL, label TEXT NOT NULL, phrase TEXT NOT NULL, at TEXT NOT NULL)")
            db.execSQL("INSERT INTO reminders (text, at, days) VALUES ('Pão', '2030-01-01T10:00', '')")
            db.version = 3
        }
        Misses(app).add(Miss("a", null, "b", Want.CHAT, now))
        assertEquals(1, Misses(app).all().size)
        assertEquals("Pão", Reminders(app).all().single().text)
    }

    @Test fun fieldKeepsFocusWhenTheKeyboardOpens() {
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = main.findViewById<ViewGroup>(android.R.id.content)
        val field = views(content).filterIsInstance<EditText>().first()
        repeat(6) {
            field.setText("ajuda")
            views(content).first { it.contentDescription == app.getString(R.string.send) }.performClick()
        }
        shadowOf(Looper.getMainLooper()).idle()
        field.requestFocus()
        val root = content.getChildAt(0)
        root.setPadding(0, 0, 0, content.height / 3)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(field.isFocused)
        val scroll = views(content).filterIsInstance<android.widget.ScrollView>().first()
        assertFalse("mostra o fim da conversa", scroll.canScrollVertically(1))
    }

    @Test fun sourcesAreButtons() {
        val state = android.os.Bundle().apply {
            putParcelableArrayList("messages", arrayListOf(android.os.Bundle().apply {
                putString("text", "É Paris."); putStringArray("titles", arrayOf("França")); putStringArray("urls", arrayOf("https://a.example/")); putString("note", "Salvo.")
            }))
        }
        val main = Robolectric.buildActivity(MainActivity::class.java).create(state).start().resume().visible().get()
        val root = main.findViewById<ViewGroup>(android.R.id.content)
        shadowOf(Looper.getMainLooper()).idle()
        picture(root, "fontes")
        val link = views(root).first { it.contentDescription == "Abrir fonte: França" }
        assertTrue(link.height >= 48 * root.resources.displayMetrics.density - 1)
        link.performClick()
        assertEquals("https://a.example/", shadowOf(main).nextStartedActivity.dataString)
    }

    @Test fun interfaceFollowsTheChosenLanguage() {
        Prefs(app).lang = Lang.EN
        Reminders(app).add("Pay", LocalDateTime.now().plusDays(1), emptySet())
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get().findViewById<ViewGroup>(android.R.id.content)
        assertTrue(views(main).any { it.contentDescription == "Send" })
        picture(main, "ingles")
        val menu = Robolectric.buildActivity(MenuActivity::class.java).setup().get().findViewById<ViewGroup>(android.R.id.content)
        val texts = views(menu).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts.toString(), "Your data" in texts && texts.any { it.startsWith("tomorrow at") })
        assertTrue(texts.filter { Regex("[ãçõ]|você|Apagar").containsMatchIn(it) }.toString(), texts.none { Regex("[ãçõ]|você|Apagar").containsMatchIn(it) })
        assertTrue(views(menu).filterIsInstance<TextView>().count { it.isAccessibilityHeading } >= 10)
        picture(menu, "ingles-menu")
    }

    @Test fun oldAnswersLeaveOnTheirOwn() {
        val saved = SavedAnswers(app)
        val day = 24 * 60 * 60 * 1000L; val t = 1_000 * day
        saved.save("PT|velha", "velha", "a", emptyList(), t - 91 * day, t)
        saved.save("PT|fato", "fato", "a", emptyList(), t - 80 * day, t - 50 * day)
        saved.save("tempo|curitiba", "tempo", "a", emptyList(), t - 3 * day, t)
        saved.prune(t)
        assertEquals(listOf("fato"), saved.all().map { it.question })
    }

    /** O campo de texto e a conversa cabem em qualquer tela, e nenhum botão some. */
    private fun fits(name: String, conversation: Int) {
        val real = LocalDateTime.now()
        repeat(brain(), "abre o WhatsApp", real.minusDays(1), real.minusDays(2))
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = main.findViewById<ViewGroup>(android.R.id.content)
        val density = root.resources.displayMetrics.density
        fun check(stage: String) {
            shadowOf(Looper.getMainLooper()).idle()
            picture(root, "$name-$stage")
            val at = IntArray(2)
            val send = views(root).first { it.contentDescription == app.getString(R.string.send) }.also { it.getLocationInWindow(at) }
            assertTrue("$name $stage: enviar fora da tela", at[1] + send.height <= root.height)
        }
        check("inicio")
        views(root).filterIsInstance<EditText>().first().setText("ajuda")
        views(root).first { it.contentDescription == app.getString(R.string.send) }.performClick()
        check("conversa")
        val space = views(root).filterIsInstance<android.widget.ScrollView>().first().height / density
        assertTrue("$name: conversa com ${space}dp", space >= conversation)
        val menu = Robolectric.buildActivity(MenuActivity::class.java).setup().get().findViewById<ViewGroup>(android.R.id.content)
        picture(menu, "$name-menu")
        views(menu).filterIsInstance<android.widget.Button>().filter { it.isShown && it.hasOnClickListeners() }.forEach {
            assertTrue("$name: ${it.contentDescription ?: it.text} ${it.width}x${it.height}", it.width >= 47 * density && it.height >= 47 * density && it.layout.height <= it.height)
            assertTrue("$name: ${it.contentDescription ?: it.text} sai da linha", it.right <= (it.parent as View).width)
        }
    }

    @Test @Config(qualifiers = "pt-rBR-w320dp-h534dp-xhdpi") fun fitsSmall() = fits("pequena", 150)
    @Test @Config(qualifiers = "pt-rBR-w360dp-h740dp-xhdpi", fontScale = 2f) fun fitsLargeFont() = fits("fonte200", 200)
    @Test @Config(qualifiers = "pt-rBR-w740dp-h360dp-land-xhdpi") fun fitsLandscape() = fits("deitada", 150)
    /** Mais ou menos o que sobra com o teclado aberto. */
    @Test @Config(qualifiers = "pt-rBR-w320dp-h280dp-xhdpi") fun fitsKeyboard() = fits("teclado", 100)
    @Test @Config(qualifiers = "pt-rBR-w740dp-h170dp-land-xhdpi") fun fitsLandscapeKeyboard() = fits("deitada-teclado", 60)

    private fun views(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private fun picture(view: View, name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/telas/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
