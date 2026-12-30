package ai.aquila.celular

import android.Manifest
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h892dp-420dpi")
class ProfileTest {
    private lateinit var app: Application
    private val now = LocalDateTime.of(2026, 12, 29, 10, 0)

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
        Session.reset(null)
        Microsoft.client = ""
    }

    private fun login(action: String = Intent.ACTION_MAIN) = Robolectric.buildActivity(LoginActivity::class.java, Intent(action)).setup().get()
    private fun chosen(email: String) = Intent().putExtra("accountType", "com.google").putExtra("authAccount", email)
    private fun LoginActivity.google(email: String) = shadowOf(this).run { receiveResult(nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, chosen(email)) }

    @Test fun googleAccountCreatesOneProfileAndPinStillCounts() {
        var login = login()
        login.tap("Entrar com Google")
        login.google("Ana@gmail.com")
        assertTrue(login.says("Conta Google: Ana@gmail.com\nComo quer que este perfil se chame?"))
        login.all().filterIsInstance<EditText>().first().setText("Ana")
        login.tap("Continuar"); login.pin("12345"); login.pin("12345")
        until { login.isFinishing }
        assertEquals(Account(Provider.GOOGLE, "ana@gmail.com", "Ana@gmail.com"), Profiles(app).all().single().account)
        // a mesma conta volta ao mesmo perfil, sem pular o PIN
        Session.reset(null)
        login = login(); login.tap("Outro perfil"); login.tap("+ Novo perfil"); login.tap("Entrar com Google")
        login.google("ana@gmail.com")
        assertTrue(login.says("Ana, DIGITE SEU PIN"))
        assertNull(Session.user)
        assertEquals(1, Profiles(app).all().size)
        assertNull("só contas do Google", Google.chosen(Intent().putExtra("accountType", "outra").putExtra("authAccount", "x")))
    }

    @Test fun accountCanBeLinkedOnlyOnce() {
        val profiles = Profiles(app)
        profiles.create("Ana", null, Account(Provider.GOOGLE, "ana@gmail.com", "ana@gmail.com")); val bia = profiles.create("Bia", "12345")
        Session.enter(app, bia)
        val login = login(LoginActivity.LINK)
        assertFalse(login.says("Criar perfil com nick"))
        login.tap("Entrar com Google"); login.google("ana@gmail.com")
        assertTrue(login.says("ESSA CONTA JÁ TEM OUTRO PERFIL"))
        login.tap("Entrar com Google"); login.google("bia@gmail.com")
        assertTrue(login.isFinishing)
        assertEquals("bia@gmail.com", profiles.find(bia.id)!!.account!!.email)
        assertTrue("ligar não mexe no PIN", profiles.check(bia.id, "12345"))
        profiles.setPin(bia.id, "54321")
        assertEquals("mudar o PIN não desliga a conta", "bia@gmail.com", profiles.find(bia.id)!!.account!!.email)
    }

    @Test fun nameNickAndIdOpenTheSameProfile() {
        val profiles = Profiles(app)
        val ana = profiles.create("Ana Lúcia", null, nick = "aninha"); val bia = profiles.create("Bia", null)
        for (text in listOf("ana lucia", " ANA LÚCIA ", "@Aninha", "aninha", ana.code, ana.code.lowercase().replace("-", ""))) assertEquals(text, ana.id, profiles.find(text)?.id)
        assertNull(profiles.find("ana")); assertNull(profiles.find(" ")); assertNull(profiles.find("@"))
        assertTrue(Regex("AQ-[2-9A-Z]{5}").matches(ana.code)); assertNotEquals(ana.code, bia.code)
        // nome, nick e ID de uma pessoa não servem para outra
        for (text in listOf("aninha", "Ana Lucia", ana.code)) { assertTrue(text, profiles.taken(text, bia.id)); assertFalse(text, profiles.taken(text, ana.id)) }
        assertEquals("bia2", profiles.create("Bia Reis", null).nick)
        assertEquals("ze.1_", Profiles.nick("@Zé.1_"))
        for (bad in listOf("ab", "a b c", "a-b-c", "😀😀😀", "a".repeat(21), "")) assertNull(bad, Profiles.nick(bad))
        profiles.rename(ana.id, "Lu", "lulu")
        assertNull(profiles.find("aninha"))
        assertEquals("o ID não muda", ana.id, profiles.find(ana.code)!!.id)
    }

    @Test fun olderProfilesGetNickAndIdOnce() {
        app.getSharedPreferences("profiles", 0).edit().putString("list", """[{"id":1,"name":"Ana Lima"},{"id":2,"name":"Ana"},{"id":3,"name":"李"}]""").commit()
        val first = Profiles(app).all()
        assertEquals(3, first.map { it.nick }.toSet().size)
        assertEquals("ana2", first[0].nick); assertEquals("ana", first[1].nick)
        assertTrue(first.all { it.code.isNotEmpty() && Profiles.nick(it.nick) == it.nick })
        assertEquals(first, Profiles(app).all())
    }

    @Test fun signInByNickAndRename() {
        val profiles = Profiles(app)
        profiles.create("Ana", "12345", nick = "aninha"); profiles.create("Bia", null)
        val login = login()
        login.tap("Entrar com nome, nick ou ID")
        fun type(text: String) { login.all().filterIsInstance<EditText>().first().setText(text); login.tap("Entrar") }
        type("ninguem"); assertTrue(login.says("PERFIL NÃO ENCONTRADO"))
        picture(login.findViewById(android.R.id.content), "entrada-nick")
        type("@aninha"); assertTrue(login.says("Ana, DIGITE SEU PIN")); assertNull(Session.user)
        login.pin("12345"); until { login.isFinishing }
        val edit = login(LoginActivity.RENAME)
        val (name, nick) = edit.all().filterIsInstance<EditText>()
        assertEquals("Ana" to "aninha", name.text.toString() to nick.text.toString())
        nick.setText("bia"); edit.tap("Salvar"); assertTrue(edit.says("ESSE NICK JÁ ESTÁ EM USO"))
        nick.setText("x"); edit.tap("Salvar"); assertTrue(edit.says("NICK: DE 3 A 20 LETRAS, NÚMEROS, PONTO OU _"))
        name.setText("Ana Lima"); assertEquals("mudar o nome não troca o nick escolhido", "x", nick.text.toString())
        nick.setText("Ana.Lima"); edit.tap("Salvar")
        assertTrue(edit.isFinishing)
        assertEquals("Ana Lima", profiles.find("ana.lima")!!.name)
        assertTrue(profiles.check(1, "12345"))
    }

    @Test fun googleJoinsTheExistingProfileOnlyAfterThePin() {
        val profiles = Profiles(app)
        val ana = profiles.create("Ana", "12345")
        val login = login()
        login.tap("Outro perfil"); login.tap("+ Novo perfil"); login.tap("Entrar com Google"); login.google("ana@gmail.com")
        picture(login.findViewById(android.R.id.content), "entrada-unir")
        login.tap("Já tenho perfil: unir a esta conta")
        login.all().filterIsInstance<EditText>().first().setText("ana"); login.tap("Entrar")
        login.pin("00000"); until { login.says("PIN INCORRETO") }
        assertNull("sem o PIN certo não une", profiles.find(ana.id)!!.account)
        login.pin("12345"); until { login.isFinishing }
        assertEquals("ana@gmail.com", profiles.all().single().account!!.email)
    }

    @Test fun givingUpOnJoiningLinksNothing() {
        val profiles = Profiles(app)
        profiles.create("Ana", null); profiles.create("Bia", null)
        val login = login()
        login.tap("+ Novo perfil"); login.tap("Entrar com Google"); login.google("x@gmail.com")
        login.tap("Já tenho perfil: unir a esta conta"); login.tap("Voltar"); login.tap("Voltar"); login.tap("Cancelar")
        login.tap("Entrar como Bia"); until { login.isFinishing }
        assertTrue(profiles.all().all { it.account == null })
    }

    private fun token(vararg claims: Pair<String, Any>) = "x." + android.util.Base64.encodeToString(org.json.JSONObject(mapOf(*claims)).toString().toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING) + ".y"

    @Test fun microsoftAnswerIsCheckedBeforeItCounts() {
        Microsoft.client = "cliente-1"
        val t = 1_000_000_000_000
        var sent = ""; var claims = emptyArray<Pair<String, Any>>()
        val web = object : Http {
            override fun send(url: String, bearer: String?, json: String?) = throw java.io.IOException()
            override fun post(url: String, form: String): HttpResult { sent = form; return HttpResult(200, org.json.JSONObject().put("id_token", token(*claims)).toString()) }
        }
        val microsoft = Microsoft(app, web)
        fun go(aud: String = "cliente-1", nonce: String? = null, state: String? = null, at: Long = t + 1000, purpose: Purpose = Purpose.NEW): Microsoft.Result? {
            val page = microsoft.start(purpose, 7, t).data!!
            assertEquals("login.microsoftonline.com", page.host)
            assertEquals("S256", page.getQueryParameter("code_challenge_method"))
            assertEquals(if (purpose == Purpose.RECOVER) "login" else "select_account", page.getQueryParameter("prompt"))
            claims = arrayOf("aud" to aud, "nonce" to (nonce ?: page.getQueryParameter("nonce")!!), "exp" to t / 1000 + 3600, "sub" to "s1", "name" to "Ana Lima", "email" to "ana@outlook.com")
            return microsoft.finish(android.net.Uri.parse("${app.packageName}://entrar?code=abc&state=${state ?: page.getQueryParameter("state")}"), at)
        }
        val good = go(purpose = Purpose.RECOVER)!!
        assertEquals(Account(Provider.OUTLOOK, "s1", "ana@outlook.com", "Ana Lima"), good.account)
        assertEquals(7, good.target)
        assertTrue("code_verifier=" in sent && "secret" !in sent)
        assertNull("de outro aplicativo", go(aud = "outro")!!.account)
        assertNull("de outro pedido", go(nonce = "velho")!!.account)
        assertNull("endereço falso", go(state = "falso"))
        assertNull("demorou demais", go(at = t + 700_000))
        go()
        assertNull("só vale uma vez", microsoft.finish(android.net.Uri.parse("${app.packageName}://entrar?code=abc"), t))
        // nada que não foi pedido abre a tela de entrada
        val back = Robolectric.buildActivity(ReturnActivity::class.java, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("${app.packageName}://entrar?code=x&state=y"))).create().get()
        assertNull(shadowOf(back).nextStartedActivity)
    }

    @Test fun forgottenPinWithAccountKeepsTheData() {
        val profiles = Profiles(app)
        val ana = profiles.create("Ana", "12345", Account(Provider.GOOGLE, "ana@gmail.com", "ana@gmail.com"))
        Prefs(app, ana.id).apply { city = "Curitiba"; quizOffered = true }
        val login = login()
        login.tap("Esqueci o PIN")
        val question = ShadowAlertDialog.getLatestAlertDialog()
        assertTrue("ana@gmail.com" in shadowOf(question).message)
        // cancelar a confirmação não abre nada
        question.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); idle(100)
        assertNull(Session.user)
        login.javaClass.getDeclaredMethod("renew", Profile::class.java).apply { isAccessible = true }.invoke(login, ana)
        login.pin("54321"); login.pin("54321")
        until { login.isFinishing }
        assertTrue(profiles.check(ana.id, "54321"))
        assertEquals("Curitiba", Prefs(app, ana.id).city)
        assertEquals(1, profiles.all().size)
    }

    private fun brain() = Brain(app, Prefs(app), Reminders(app))
    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).run { if (ms > 0) idleFor(Duration.ofMillis(ms)) else idle() }
    private fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
    private fun android.app.Activity.all() = views(findViewById(android.R.id.content))
    private fun android.app.Activity.tap(text: String) = all().filterIsInstance<Button>().first { it.text.toString() == text || it.contentDescription == text }.performClick()
    private fun android.app.Activity.pin(pin: String) = pin.forEach { tap("$it") }
    private fun android.app.Activity.says(text: String) = all().any { it.contentDescription == text || (it as? TextView)?.text?.toString() == text }
    /** O PIN é conferido fora da linha da tela. */
    private fun until(what: () -> Boolean) { repeat(200) { idle(20); if (what()) return; Thread.sleep(20) }; fail("não aconteceu") }

    private fun picture(view: View, name: String) {
        idle(1500)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/telas/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun eachPersonHasTheirOwnData() {
        // dados de antes dos perfis ficam com o primeiro
        Prefs(app).city = "Curitiba"
        Reminders(app).add("Antigo", now.plusYears(1), emptySet())
        val profiles = Profiles(app)
        val ana = profiles.create("Ana", null); val bia = profiles.create("Bia", null)
        Session.enter(app, ana)
        assertEquals("Curitiba", Prefs(app).city)
        assertEquals("Antigo", Reminders(app).all().single().text)
        Session.enter(app, bia)
        assertNull(Prefs(app).city)
        assertTrue(Reminders(app).all().isEmpty() && Habits(app).all().isEmpty() && SavedAnswers(app).all().isEmpty())
        Reminders(app).add("Da Bia", now.plusYears(1), emptySet())
        Prefs(app).style = Style(Tone.CASUAL)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertEquals("mesmo número, alarmes diferentes", 2, alarms.scheduledAlarms.size)
        // reiniciar o celular remarca os de todos
        alarms.scheduledAlarms.toList().forEach { app.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
        RescheduleReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(2, alarms.scheduledAlarms.size)
        // o lembrete de uma avisa com a outra usando
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ReminderReceiver().onReceive(app, Intent().putExtra("id", 1L).putExtra("user", ana.id))
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("Antigo", shown.extras.getString("android.title"))
        assertEquals("Ana", shown.extras.getString("android.subText"))
        // apagar um perfil não mexe no outro
        profiles.delete(ana.id)
        assertEquals(listOf("Bia"), profiles.all().map { it.name })
        assertEquals("Da Bia", Reminders(app).all().single().text)
        assertNull(Prefs(app, ana.id).city)
        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals("o número não é reusado enquanto houver outro perfil", 3, profiles.create("Caio", null).id)
    }

    @Test fun pinIsHiddenAndSlowsDownGuessing() {
        val profiles = Profiles(app)
        val ana = profiles.create("Ana", "12345")
        assertFalse("12345" in app.getSharedPreferences("profiles", 0).all.toString())
        assertNotEquals("o mesmo PIN não gera o mesmo código", ana.hash, profiles.create("Bia", "12345").hash)
        val t = 1_000_000_000_000
        repeat(5) { assertFalse(profiles.check(ana.id, "00000", t)) }
        assertEquals(30, profiles.wait(ana.id, t))
        assertFalse("nem o certo entra durante a espera", profiles.check(ana.id, "12345", t))
        assertFalse(profiles.check(ana.id, "00000", t + 31_000))
        assertEquals("dobra", 60, profiles.wait(ana.id, t + 31_000))
        assertTrue(profiles.check(ana.id, "12345", t + 92_000))
        assertEquals(0, profiles.wait(ana.id, t + 92_000))
        assertTrue("o relógio voltou", profiles.wait(ana.id, 0) <= 3600)
        profiles.setPin(ana.id, null)
        assertFalse(profiles.find(ana.id)!!.hasPin)
    }

    @Test fun createsProfileAnswersQuizAndTalksThatWay() {
        val main = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertEquals(LoginActivity::class.java.name, shadowOf(main).nextStartedActivity.component!!.className)
        assertTrue(main.isFinishing)

        val login = Robolectric.buildActivity(LoginActivity::class.java, Intent(Intent.ACTION_MAIN)).setup().get()
        picture(login.findViewById(android.R.id.content), "entrada-inicio")
        assertFalse("sem cadastro na Microsoft não há botão", login.says("Entrar com Outlook"))
        login.tap("Criar perfil com nick")
        picture(login.findViewById(android.R.id.content), "entrada-nome")
        login.tap("Continuar"); assertTrue(login.says("ESCREVA UM NOME"))
        login.all().filterIsInstance<EditText>().first().setText(" Gabi ")
        login.tap("Continuar")
        login.pin("13"); picture(login.findViewById(android.R.id.content), "entrada-pin-novo"); login.pin("579")
        login.pin("13570"); assertTrue(login.says("OS PINS NÃO SÃO IGUAIS"))
        login.pin("13579"); login.pin("13579")
        until { login.isFinishing }
        assertEquals("Gabi", Profiles(app).all().single().name)
        assertEquals(QuizActivity::class.java.name, shadowOf(login).nextStartedActivity.component!!.className)

        val quiz = Robolectric.buildActivity(QuizActivity::class.java, Intent().putExtra("first", true)).setup()
        picture(quiz.get().findViewById(android.R.id.content), "questionario")
        fun choose(n: Int) = quiz.get().all().filterIsInstance<Button>()[n].performClick()
        choose(0); choose(0); choose(0)
        quiz.recreate()
        assertTrue("não perde as respostas ao girar", quiz.get().says("Pergunta 4 de 8"))
        choose(0); choose(1); choose(0); choose(2); choose(0)
        picture(quiz.get().findViewById(android.R.id.content), "questionario-fim")
        quiz.get().tap("Gostei")
        assertEquals(MainActivity::class.java.name, shadowOf(quiz.get()).nextStartedActivity.component!!.className)
        assertEquals(Style(Tone.CASUAL, Length.SHORT, Depth.SIMPLE, Pace.FAST, emoji = true, humor = false, name = "Gabi"), Prefs(app).style)
        val hello = brain().answer("oi", now).text
        assertTrue(hello, hello.startsWith("E aí, Gabi! ") && hello.endsWith("👋"))
    }

    @Test fun wrongPinStaysOutAndRightPinEnters() {
        val profiles = Profiles(app)
        val ana = profiles.create("Ana", "12345")
        Prefs(app, ana.id).quizOffered = true
        val login = Robolectric.buildActivity(LoginActivity::class.java, Intent(Intent.ACTION_ASSIST)).setup().get()
        login.pin("1234"); login.tap("Apagar número"); login.pin("99")
        until { login.says("PIN INCORRETO") }
        assertNull(Session.user)
        login.pin("123"); picture(login.findViewById(android.R.id.content), "entrada-pin"); login.pin("45")
        until { login.says("ACESSO LIBERADO, Ana") }
        picture(login.findViewById(android.R.id.content), "entrada-liberada")
        until { login.isFinishing }
        assertEquals(ana.id, Session.user)
        val next = shadowOf(login).nextStartedActivity
        assertEquals("o botão lateral continua ouvindo", Intent.ACTION_ASSIST, next.action)
    }

    @Test fun forgottenPinDeletesOnlyThatProfile() {
        val profiles = Profiles(app)
        profiles.create("Ana", "12345"); profiles.create("Bia", null)
        val login = Robolectric.buildActivity(LoginActivity::class.java, Intent(Intent.ACTION_MAIN)).setup().get()
        picture(login.findViewById(android.R.id.content), "entrada-perfis")
        login.tap("Entrar como Ana, com PIN")
        login.tap("Esqueci o PIN")
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); idle()
        assertEquals(listOf("Bia"), profiles.all().map { it.name })
        login.tap("Entrar como Bia")
        assertEquals(2, Session.user)
    }

    @Test fun locksAfterTimeAwayOnlyWithPin() {
        val profiles = Profiles(app)
        val ana = profiles.create("Ana", "12345"); val bia = profiles.create("Bia", null)
        fun away(profile: Profile, time: Long): Boolean {
            Session.reset(null); Session.enter(app, profile); Prefs(app).welcomed = true; Prefs(app).learn = true
            val main = Robolectric.buildActivity(MainActivity::class.java).setup()
            main.pause().stop()
            ShadowSystemClock.advanceBy(Duration.ofMillis(time))
            main.start().resume()
            return main.get().isFinishing
        }
        assertFalse(away(ana, Session.LIMIT / 2))
        assertFalse(away(bia, Session.LIMIT * 2))
        assertTrue(away(ana, Session.LIMIT * 2))
        assertNull(Session.user)
    }

    @Test fun conversationOfAnotherPersonIsNotRestored() {
        val profiles = Profiles(app)
        val ana = profiles.create("Ana", null); val bia = profiles.create("Bia", null)
        Session.enter(app, ana); Prefs(app).learn = true
        val state = android.os.Bundle()
        val main = Robolectric.buildActivity(MainActivity::class.java).setup()
        main.get().all().filterIsInstance<EditText>().first().setText("segredo")
        main.saveInstanceState(state)
        Session.enter(app, bia); Prefs(app).learn = true
        val other = Robolectric.buildActivity(MainActivity::class.java).create(state).start().resume().get()
        assertEquals("", other.all().filterIsInstance<EditText>().first().text.toString())
    }

    @Test fun everyLineWorksInEveryStyle() {
        for (say in Say.entries) for (tone in Tone.entries) for (lang in Lang.entries) for (name in listOf(null, "Bia")) {
            val talker = Talker({ Style(tone, humor = true, name = name) })
            val seen = List(12) { talker.say(say, lang, "UM", "DOIS") }
            assertTrue("$say $tone $lang $seen", seen.none { '{' in it || '~' in it || '|' in it || it.isBlank() || ",," in it })
            // nunca duas iguais seguidas quando há opção
            if (seen.distinct().size > 1) assertTrue(seen.zipWithNext().none { (a, b) -> a == b })
        }
        // o que a pessoa escreveu não é interpretado
        assertEquals("Vou lembrar hoje: {n} {0}", Talker({ null }).say(Say.REMIND, Lang.PT, "hoje", "{n} {0}"))
        assertEquals("Oi, tudo bem?", Talker.spoken("Oi, tudo bem? 👋❤️"))
        val style = Style(Tone.FORMAL, Length.LONG, Depth.TECHNICAL, Pace.CALM, emoji = true, humor = true, name = "Zé \"Z\"")
        assertEquals(style, Style.parse(style.json()))
        assertNull(Style.parse("{}"))
        assertFalse("o nome não vai para a IA", "Zé" in style.instructions)
    }

    @Test fun conversationIsUnderstoodWithoutSearching() {
        Session.reset(1)
        fun say(text: String) = brain().answer(text, now).also { assertNull(text, it.question) }.text
        assertTrue("inteligência artificial" in say("você é humana?"))
        assertTrue(say("me conta uma piada") in Lines.JOKES_PT)
        assertTrue(say("tell me a joke") in Lines.JOKES_EN)
        for (text in listOf("tô cansado", "estou muito triste hoje", "I'm tired", "estou feliz", "beleza", "deixa pra lá", "ok", "quem é você?")) say(text)
        for (text in listOf("quero morrer", "eu não quero mais viver", "tenho pensado em me matar")) for (tone in Tone.entries) {
            Prefs(app).style = Style(tone, humor = true, emoji = true)
            assertEquals(Lines.crisis(Lang.PT), say(text))
        }
        assertEquals(Lines.crisis(Lang.EN), say("I want to die"))
        for (text in listOf("quem é o presidente do Brasil", "o que é cansaço", "por que estou triste depois de dormir", "legal ou ilegal", "beleza americana", "piada em inglês")) assertNotNull(text, brain().answer(text, now).question)
    }

    private fun fits(name: String) {
        Profiles(app).create("Maria Aparecida de Albuquerque", "12345")
        for ((stage, screen) in listOf("pin" to LoginActivity::class.java, "quiz" to QuizActivity::class.java)) {
            if (stage == "quiz") Session.reset(1)
            val root = Robolectric.buildActivity(screen, Intent(Intent.ACTION_MAIN)).setup().get().findViewById<ViewGroup>(android.R.id.content)
            picture(root, "$name-$stage")
            val density = root.resources.displayMetrics.density
            views(root).filterIsInstance<Button>().forEach {
                assertTrue("$name $stage ${it.text} ${it.width}x${it.height}", it.width >= 47 * density && it.height >= 47 * density && it.layout.height <= it.height)
                assertTrue("$name $stage ${it.text} sai da linha", it.right <= (it.parent as View).width)
            }
        }
    }
    @Test @Config(qualifiers = "pt-rBR-w320dp-h534dp-xhdpi") fun fitsSmall() = fits("entrada-pequena")
    @Test @Config(qualifiers = "pt-rBR-w360dp-h740dp-xhdpi", fontScale = 2f) fun fitsLargeFont() = fits("entrada-fonte200")
    @Test @Config(qualifiers = "pt-rBR-w740dp-h360dp-land-xhdpi") fun fitsLandscape() = fits("entrada-deitada")
}
