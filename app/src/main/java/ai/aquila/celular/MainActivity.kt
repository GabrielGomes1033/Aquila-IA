package ai.aquila.celular

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDateTime
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors

class MainActivity : Activity(), Voice.Events {
    private lateinit var prefs: Prefs
    private lateinit var reminders: Reminders
    private lateinit var brain: Brain
    private lateinit var voice: Voice
    private lateinit var nucleus: NucleusView
    private lateinit var headline: TextView
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var field: EditText
    private lateinit var answers: Answers
    private lateinit var chips: LinearLayout
    private lateinit var chipBar: HorizontalScrollView
    private val habits by lazy { Habits(this) }
    private lateinit var phone: PhoneOffline
    private val worker = Executors.newSingleThreadExecutor()
    /** De quem é a conversa desta tela */
    private var owner: Int? = null
    private var locked = false
    private var request = 0
    private var onScreen = false
    private var listenOnResume = false
    private var listenAfterSpeaking = false
    private var dialog: AlertDialog? = null
    private lateinit var bar: View
    private lateinit var body: LinearLayout
    private lateinit var top: LinearLayout
    private var hasChips = false
    private var roomForChips = true
    private lateinit var micButton: ImageButton
    /** O que está na tela, para mostrar de novo quando o Android recria a tela. */
    private val shown = ArrayDeque<Message>()
    private var asking: Pair<Question, Lang>? = null
    /** Pesquisas até este número foram paradas. */
    @Volatile private var stoppedUpTo = -1
    private var speakingAnswer = false

    /** O botão "Não era isso" da última resposta */
    private var missButton: View? = null

    /** O que a pessoa disse ([phrase]) e a frase dela antes dessa. [noted] depois que ela marcou a resposta. */
    private class Heard(val phrase: String, val before: String?, var noted: Boolean = false)

    private class Message(val text: String, val mine: Boolean, val answer: Answer?, val heard: Heard? = null)

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(base.languageConfiguration())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // "Forçar parada" cancela os alarmes, e o Android não avisa. Vem antes do PIN porque vale para todos os perfis
        if (savedInstanceState == null) Reminders.rescheduleEveryone(this)
        if (Session.user == null) {
            // um perfil só e sem PIN: não há o que perguntar
            val only = Profiles(this).all().singleOrNull()?.takeIf { !it.hasPin }
            if (only == null) { login(intent.action == Intent.ACTION_ASSIST); return }
            Session.enter(this, only)
        }
        owner = Session.user
        prefs = Prefs(this)
        reminders = Reminders(this)
        brain = Brain(this, prefs, reminders)
        phone = PhoneOffline(this)
        answers = Answers(this, Secrets(this)::get, phone = phone, localOnly = prefs::localOnly, keep = { prefs.saveAnswers && !isDestroyed && owner == Session.user }, style = prefs::style,
            onCity = { prefs.city = it })
        voice = Voice(this, this, prefs::style, prefs, prefs::localOnly)
        setContentView(build())
        if (savedInstanceState == null) listenOnResume = intent.action == Intent.ACTION_ASSIST
        // a conversa guardada pode ser de outra pessoa
        else if (savedInstanceState.getInt("owner", owner!!) == owner) restore(savedInstanceState)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        if (!::voice.isInitialized) return
        owner?.let { out.putInt("owner", it) }
        // o Android limita o tamanho: bastam as últimas mensagens
        out.putParcelableArrayList("messages", ArrayList(shown.takeLast(20).map { m ->
            Bundle().apply {
                putString("text", m.text); putBoolean("mine", m.mine); putString("note", m.answer?.note); putString("about", m.answer?.about)
                m.heard?.let { putString("phrase", it.phrase); putString("before", it.before); putBoolean("noted", it.noted) }
                putStringArray("titles", m.answer?.sources?.map { it.title }?.toTypedArray())
                putStringArray("urls", m.answer?.sources?.map { it.url }?.toTypedArray())
            }
        }))
        out.putString("draft", field.text.toString())
        out.putStringArray("brain", brain.state)
        out.putStringArrayList("recent", answers.recent)
        asking?.let { (question, lang) ->
            out.putStringArray("asking", arrayOf(question.text, question.city, lang.name))
            out.putBoolean("fresh", question.fresh)
            out.putBoolean("chat", question.chat)
            out.putBoolean("newCity", question.newCity)
            out.putString("aside", question.aside)
            out.putString("lead", question.lead)
        }
    }

    @Suppress("DEPRECATION")
    private fun restore(state: Bundle) {
        for (m in state.getParcelableArrayList<Bundle>("messages").orEmpty()) {
            val urls = m.getStringArray("urls")
            val answer = urls?.let { Answer(m.getString("text")!!, m.getStringArray("titles")!!.zip(it, ::Source), m.getString("note"), m.getString("about")) }
            val heard = m.getString("phrase")?.let { Heard(it, m.getString("before"), m.getBoolean("noted")) }
            bubble(m.getString("text")!!, m.getBoolean("mine"), answer, heard)
        }
        field.setText(state.getString("draft"))
        field.setSelection(field.length())
        state.getStringArray("brain")?.let { brain.state = it }
        state.getStringArrayList("recent")?.let { answers.recent = it }
        idle()
        // a pesquisa que estava em andamento recomeça
        state.getStringArray("asking")?.let { (text, city, lang) -> research(Question(text!!, state.getBoolean("fresh"), city, state.getBoolean("chat"), state.getBoolean("newCity"), aside = state.getString("aside"), lead = state.getString("lead")), Lang.valueOf(lang!!), false) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_ASSIST) listenOnResume = true
    }

    /** Só segue depois que a pessoa entrar. [assist] mantém o pedido de ouvir. */
    private fun login(assist: Boolean) {
        startActivity(Intent(this, LoginActivity::class.java).setAction(if (assist) Intent.ACTION_ASSIST else Intent.ACTION_MAIN))
        finish()
    }

    override fun onStart() { super.onStart(); locked = Session.start(this) }

    override fun onStop() { Session.stop(); super.onStop() }

    override fun onResume() {
        super.onResume()
        if (locked) { login(listenOnResume); return }
        onScreen = true
        showSuggestions()
        // um download que terminou com o app fechado começa a ser conferido aqui
        Packs(this).let { packs -> packs.dropOldVoice(); Packs.OFFLINE.forEach(packs::state) }
        reminders.showMissed()
        worker.execute { SavedAnswers(this).prune(System.currentTimeMillis()) }
        if (listenOnResume) { listenOnResume = false; listen() } else welcome()
    }

    override fun onPause() {
        super.onPause()
        onScreen = false
        // fora da tela a AQUILA não escuta
        listenAfterSpeaking = false
        if (voice.listening) { voice.cancelListening(); idle() }
        // "Abrindo o WhatsApp" pode terminar; uma resposta longa, não
        if (speakingAnswer) { voice.stopSpeaking(); idle() }
    }

    private fun welcome() {
        if (prefs.welcomed || prefs.learnAnswered) { askToLearn(); return }
        if (dialog?.isShowing == true) return
        prefs.welcomed = true
        dialog = ask(R.string.welcome_title, getString(R.string.welcome), R.string.welcome_start, R.string.welcome_setup, {
            startActivity(Intent(this, MenuActivity::class.java))
        }) {}.apply { setOnDismissListener { if (onScreen && !isFinishing) messages.post { if (onScreen) askToLearn() } } }
    }

    /** Uma vez só: sem o sim, nada é anotado. */
    private fun askToLearn() {
        if (prefs.learnAnswered || dialog?.isShowing == true) return
        dialog = ask(R.string.learn_title, getString(R.string.learned_help) + getString(R.string.learn_ask), R.string.learn_yes, R.string.learn_no, { prefs.learn = false }) {
            prefs.learn = true
            showSuggestions()
        }
    }

    override fun onDestroy() {
        onScreen = false
        if (!::voice.isInitialized) { worker.shutdown(); super.onDestroy(); return }
        dialog?.dismiss()
        stoppedUpTo = Int.MAX_VALUE
        cancelWork()
        voice.close()
        worker.execute(phone::release)
        worker.shutdown()
        super.onDestroy()
    }

    /** Com a AQUILA fora da tela, o Android pede a memória do modelo de volta. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) OwnVoice.release()
        if (level >= TRIM_MEMORY_BACKGROUND && ::phone.isInitialized && !worker.isShutdown) worker.execute(phone::release)
    }

    private fun cancelWork() = Thread { answers.cancel() }.start()

    /** Para a pesquisa ou a fala. */
    private fun stop() {
        val searching = nucleus.mode == Mode.BUSY
        listenAfterSpeaking = false
        voice.stopSpeaking()
        if (searching) {
            stoppedUpTo = request
            asking = null
            cancelWork()
        }
        idle()
        if (searching) tell(getString(R.string.stopped))
    }

    /** Mensagem da AQUILA que o leitor de tela também lê. */
    private fun tell(text: String) {
        bubble(text, false)
        announce(text)
    }

    @Suppress("DEPRECATION")
    private fun announce(text: String) = messages.announceForAccessibility(text)

    private fun micOrStop() = if (nucleus.mode == Mode.BUSY || nucleus.mode == Mode.SPEAKING) stop() else toggleListening()

    private fun toggleListening() = if (voice.listening) { voice.cancelListening(); idle() } else listen()

    private fun listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (dialog?.isShowing == true) return
            dialog = ask(R.string.mic_title, getString(if (prefs.localOnly) R.string.mic_why_local else R.string.mic_why), R.string.proceed, R.string.not_now) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MICROPHONE)
            }
            return
        }
        listenAfterSpeaking = false
        show(Mode.LISTENING, getString(R.string.listening))
        voice.listen(prefs.lang)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (results.isEmpty()) return
        val granted = results[0] == PackageManager.PERMISSION_GRANTED
        when {
            code == MICROPHONE && granted -> listen()
            code == MICROPHONE -> tell(getString(R.string.mic_denied))
            code == NOTIFICATIONS && !granted -> warnNotifications()
            code == NOTIFICATIONS -> { reminders.showMissed(); askOnTime() }
        }
    }

    /** Uma vez só; depois, o menu continua avisando. */
    private fun askOnTime() {
        if (Build.VERSION.SDK_INT < 31 || prefs.onTimeAsked || reminders.onTime() || dialog?.isShowing == true) return
        prefs.onTimeAsked = true
        dialog = ask(R.string.exact_title, getString(R.string.exact_ask), R.string.exact_open, R.string.not_now) {
            try { startActivity(reminders.onTimeSettings()) } catch (_: ActivityNotFoundException) { tell(getString(R.string.exact_off)) }
        }
    }

    private fun warnNotifications() =
        tell(getString(R.string.notify_denied))

    private fun submit(text: String, spoken: Boolean) {
        voice.stopSpeaking()
        bubble(text, true)
        request++
        val reply = brain.answer(text)
        if (reply.question != null) {
            learn(reply.habit)
            research(reply.question, reply.lang, spoken)
            return
        }
        var said = reply.text
        if (reply.open != null) {
            try {
                startActivity(reply.open)
            } catch (_: ActivityNotFoundException) {
                said = reply.failure
            } catch (_: SecurityException) {
                said = reply.failure
            }
        }
        bubble(said, false, heard = heard())
        if (said == reply.text) learn(reply.habit)
        if (reply.needsNotifications) { if (reminders.canNotify()) askOnTime() else askNotifications() }
        finish(said, reply.lang, spoken, reply.asks)
    }

    private fun learn(habit: Habit?) {
        if (habit != null && prefs.learn) habits.record(habit)
        showSuggestions()
    }

    /** Botões com o que a pessoa costuma pedir neste horário. */
    private fun showSuggestions() {
        chips.removeAllViews()
        val items = if (prefs.learn) habits.suggest(LocalDateTime.now()) else emptyList()
        for (item in items) {
            chips.addView(label(item.label, 15f).apply {
                contentDescription = getString(R.string.suggestion, item.label)
                gravity = Gravity.CENTER
                maxWidth = dp(220)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(16), 0, dp(16), 0)
                background = ripple(shape(getColor(R.color.card), 24, getColor(R.color.line)), 24)
                setOnClickListener {
                    if (voice.listening) voice.cancelListening()
                    submit(item.phrase, false)
                }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, chips.dp(48)).apply { marginEnd = chips.dp(8) })
        }
        hasChips = items.isNotEmpty()
        updateChipBar()
    }

    private fun updateChipBar() { chipBar.visibility = if (hasChips && roomForChips) View.VISIBLE else View.GONE }

    /** Reparte a tela: o campo de texto sempre aparece, e o núcleo cede espaço para a conversa. */
    private fun arrange(width: Int, height: Int) {
        if (height <= 0) return // ainda não apareceu
        val density = resources.displayMetrics.density
        val w = width / density; val h = height / density
        val side = w >= 560 && h < 480
        val showTop = if (side) h >= 260 else h >= 330
        val talking = messages.childCount > 0
        body.orientation = if (side) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        top.visibility = if (showTop) View.VISIBLE else View.GONE
        bar.visibility = if (h >= 260) View.VISIBLE else View.GONE
        roomForChips = h >= 330
        updateChipBar()
        top.layoutParams = if (side) LinearLayout.LayoutParams(0, MATCH_PARENT, 2f) else LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        nucleus.layoutParams = if (side) LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        else LinearLayout.LayoutParams(MATCH_PARENT, nucleus.dp(if (talking) minOf(170, (h * 0.25f).toInt()) else minOf(290, (h * 0.45f).toInt())))
        scroll.layoutParams = if (side) LinearLayout.LayoutParams(0, MATCH_PARENT, 3f) else LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        scrollToEnd()
    }

    /** fullScroll passaria o foco para o último balão, e o que a pessoa digita se perderia. */
    private fun scrollToEnd() = scroll.post { scroll.scrollTo(0, messages.height) }

    private fun arrange(root: View) = arrange(root.width - root.paddingLeft - root.paddingRight, root.height - root.paddingTop - root.paddingBottom)

    private fun finish(said: String, lang: Lang, spoken: Boolean, asks: Boolean = false, long: Boolean = false) {
        if (spoken && prefs.voiceReplies && onScreen) {
            listenAfterSpeaking = asks
            speakingAnswer = long
            show(Mode.SPEAKING, "")
            voice.speak(said, lang)
        } else {
            idle()
            announce(said)
        }
    }

    /** Pesquisa fora da linha da tela. Um pedido novo faz a resposta antiga aparecer sem ser falada. */
    private fun research(question: Question, lang: Lang, spoken: Boolean) {
        val mine = request
        val job = question to lang
        val heard = heard()
        asking = job
        show(Mode.BUSY, getString(if (question.chat) R.string.processing else R.string.searching))
        worker.execute {
            val answer = try { answers.ask(question, lang, stop = { mine <= stoppedUpTo }) } catch (_: CancellationException) { return@execute }
            runOnUiThread {
                if (isDestroyed || mine <= stoppedUpTo) return@runOnUiThread
                if (asking === job) asking = null
                // a lembrança entra só na tela e na fala: não vai para o serviço nem para as respostas salvas
                val full = if (question.aside == null && question.lead == null) answer
                else Answer(listOfNotNull(question.lead, answer.text + question.aside?.let { "\n\n$it" }.orEmpty()).joinToString("\n"), answer.sources, answer.note, answer.about)
                bubble(full.text, false, full, heard)
                if (mine == request && !voice.listening) finish(full.text, lang, spoken, long = true) else announce(full.text)
            }
        }
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATIONS)
        } else {
            warnNotifications()
        }
    }

    override fun onPartial(text: String) { headline.text = text }

    override fun onHeard(text: String) {
        show(Mode.BUSY, getString(R.string.processing))
        submit(text, true)
    }

    override fun onListenEnd(message: String?) {
        idle()
        if (message != null) headline.text = message
    }

    override fun onSpeakEnd() {
        if (voice.listening) return
        idle()
        if (listenAfterSpeaking) listen()
    }

    private fun idle() = show(Mode.IDLE, if (messages.childCount == 0) getString(R.string.headline) else "")

    private fun show(mode: Mode, text: String) {
        nucleus.mode = mode
        headline.text = text
        if (mode != Mode.SPEAKING) speakingAnswer = false
        val stops = mode == Mode.BUSY || mode == Mode.SPEAKING
        micButton.setImageResource(if (stops) R.drawable.ic_stop else R.drawable.ic_mic)
        micButton.contentDescription = getString(if (stops) R.string.stop else R.string.speak)
    }

    /** Balão com o texto, um botão para cada fonte e a observação sobre a validade. */
    private fun bubble(text: String, mine: Boolean, answer: Answer? = null, heard: Heard? = null) {
        // só a última resposta tem o botão, para não encher a conversa
        if (mine || heard != null) { missButton?.let { (it.parent as? LinearLayout)?.removeView(it) }; missButton = null }
        shown.addLast(Message(text, mine, answer, heard))
        val limit = (if (body.width > 0) minOf(body.width, resources.displayMetrics.widthPixels) else resources.displayMetrics.widthPixels) * 85 / 100
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(if (mine) Color.WHITE else getColor(R.color.bubble), 16)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        fun line(text: String, size: Float, color: Int) = label(text, size, color).apply { maxWidth = limit - view.dp(32) }
        view.addView(line(text, 16f, if (mine) getColor(R.color.bg) else Color.WHITE).apply { setTextIsSelectable(true) })
        for (source in answer?.sources.orEmpty()) {
            view.addView(line("↗ ${source.title}", 14f, getColor(R.color.light)).apply {
                contentDescription = getString(R.string.open_source, source.title)
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                minWidth = dp(48)
                background = ripple(null, 8)
                setOnClickListener { openLink(source.url) }
            })
        }
        answer?.note?.let { view.addView(line(it, 13f, getColor(R.color.muted))) }
        if (heard != null && heard.noted) view.addView(line(getString(R.string.miss_noted), 13f, getColor(R.color.muted)))
        else if (heard != null) view.addView(line(getString(R.string.miss), 14f, getColor(R.color.muted)).apply {
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            minWidth = dp(48)
            background = ripple(null, 8)
            setOnClickListener { button ->
                askMiss(heard, text) {
                    val at = view.indexOfChild(button)
                    if (at >= 0) { view.removeViewAt(at); view.addView(line(getString(R.string.miss_noted), 13f, getColor(R.color.muted)), at) }
                    if (missButton === button) missButton = null
                }
            }
            missButton = this
        })
        if (BuildConfig.LOJA && answer?.about != null) {
            view.addView(line(getString(R.string.report), 14f, getColor(R.color.light)).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                minWidth = dp(48)
                background = ripple(null, 8)
                setOnClickListener {
                    report(answer) {
                        // a resposta sai da tela e não volta quando ela é recriada
                        val i = shown.indexOfFirst { it.answer === answer }
                        if (i >= 0) shown[i] = Message(getString(R.string.report_hidden), false, null)
                        view.removeAllViews()
                        view.addView(line(getString(R.string.report_hidden), 16f, getColor(R.color.muted)))
                    }
                }
            })
        }
        messages.addView(view, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            gravity = if (mine) Gravity.END else Gravity.START
            topMargin = view.dp(10)
        })
        if (messages.childCount > 100) { messages.removeViewAt(0); shown.removeFirst() }
        if (messages.childCount == 1) arrange(body.parent as View) else scrollToEnd()
    }

    private fun heard(): Heard? = shown.filter { it.mine }.takeLast(2).let { mine -> mine.lastOrNull()?.let { Heard(it.text, mine.dropLast(1).lastOrNull()?.text) } }

    /** Pergunta o que a pessoa queria e guarda a frase. Nada sai do celular. */
    private fun askMiss(heard: Heard, reply: String, onSaved: () -> Unit) {
        if (dialog?.isShowing == true) return
        dialog = AlertDialog.Builder(this).setTitle(R.string.miss_title)
            .setItems(R.array.miss_wants) { _, i ->
                Misses(this).add(Miss(heard.phrase, heard.before, reply, Want.entries[i], LocalDateTime.now()))
                heard.noted = true
                onSaved()
                announce(getString(R.string.miss_noted))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Denúncia sem sair do aplicativo, como a Play Store pede. */
    private fun report(answer: Answer, onSent: () -> Unit) {
        if (dialog?.isShowing == true) return
        val reasons = resources.getStringArray(R.array.report_reasons)
        var chosen = 0
        // o título comum do Android corta o texto na segunda linha, e este aviso precisa aparecer inteiro
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(4))
            addView(label(getString(R.string.report_title), 20f, bold = true))
            addView(label(getString(R.string.report_help), 15f))
        }
        dialog = AlertDialog.Builder(this).setCustomTitle(head)
            .setSingleChoiceItems(reasons, 0) { _, i -> chosen = i }
            .setPositiveButton(R.string.report_send) { _, _ ->
                Thread {
                    val sent = Report().send(reasons[chosen], answer.about.orEmpty(), answer.text)
                    runOnUiThread {
                        if (isDestroyed) return@runOnUiThread
                        if (sent) { onSent(); announce(getString(R.string.report_hidden)) } else tell(getString(R.string.report_failed))
                    }
                }.start()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun chooseLanguage() {
        if (dialog?.isShowing == true) return
        dialog = AlertDialog.Builder(this).setTitle(R.string.language)
            .setSingleChoiceItems(arrayOf("Português", "English"), prefs.lang.ordinal) { box, i ->
                box.dismiss()
                if (Lang.entries[i] != prefs.lang) { prefs.lang = Lang.entries[i]; recreate() }
            }.show()
    }

    private fun sendTyped() {
        val text = field.text.toString().trim()
        if (text.isEmpty()) return
        if (voice.listening) voice.cancelListening()
        field.text.clear()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        submit(text, false)
    }

    private fun build(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                colors = intArrayOf(getColor(R.color.glow), getColor(R.color.bg))
                gradientRadius = dp(380).toFloat()
                setGradientCenter(0.5f, 0.32f)
            }
            padForSystemBars()
        }

        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(8), dp(8))
        }
        bar.addView(ImageView(this).apply { setImageResource(R.drawable.logo_branco) }, LinearLayout.LayoutParams(root.dp(36), root.dp(28)))
        bar.addView(label(getString(R.string.app_name), 17f, bold = true).apply { setPadding(dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(Button(this).apply {
            text = prefs.lang.name
            contentDescription = "${getString(R.string.language)}: ${getString(R.string.language_name)}"
            setPadding(0, 0, 0, 0)
            setTextColor(Color.WHITE)
            background = ripple(shape(getColor(R.color.card), 24, getColor(R.color.line)), 24)
            stateListAnimator = null
            setOnClickListener {
                chooseLanguage()
            }
        }, LinearLayout.LayoutParams(root.dp(56), root.dp(48)))
        bar.addView(roundButton(R.drawable.ic_menu, R.string.menu, Color.WHITE) {
            startActivity(Intent(this, MenuActivity::class.java))
        }, LinearLayout.LayoutParams(root.dp(48), root.dp(48)))
        root.addView(bar)
        this.bar = bar

        nucleus = NucleusView(this).apply {
            contentDescription = getString(R.string.speak)
            isClickable = true
            isFocusable = true
            setOnClickListener { toggleListening() }
        }
        top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        top.addView(nucleus, LinearLayout.LayoutParams(MATCH_PARENT, root.dp(290)))

        headline = label(getString(R.string.headline), 20f, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(12), dp(24), dp(4))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        top.addView(headline, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(12))
        }
        scroll = ScrollView(this).apply { addView(messages) }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(top, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        body.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        chips = LinearLayout(this).apply { setPadding(dp(16), 0, dp(8), 0) }
        chipBar = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            addView(chips)
        }
        root.addView(chipBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(0, root.dp(4), 0, root.dp(6)) })

        val composer = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = shape(Color.WHITE, 32)
            setPadding(dp(20), dp(6), dp(6), dp(6))
        }
        field = EditText(this).apply {
            hint = getString(R.string.hint)
            setHintTextColor(getColor(R.color.hint))
            setTextColor(getColor(R.color.bg))
            textSize = 16f
            background = null
            maxLines = 1
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, action, _ -> (action == EditorInfo.IME_ACTION_SEND).also { if (it) sendTyped() } }
        }
        composer.addView(field, LinearLayout.LayoutParams(0, root.dp(48), 1f))
        composer.addView(roundButton(R.drawable.ic_mic, R.string.speak, getColor(R.color.primary)) { micOrStop() }.also { micButton = it }, LinearLayout.LayoutParams(root.dp(48), root.dp(48)))
        composer.addView(roundButton(R.drawable.ic_send, R.string.send, Color.WHITE, getColor(R.color.primary)) { sendTyped() }, LinearLayout.LayoutParams(root.dp(48), root.dp(48)))
        root.addView(composer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(root.dp(16), root.dp(4), root.dp(16), root.dp(12))
        })
        // muda ao girar, dividir a tela e abrir o teclado, que entra como margem interna
        var space = 0 to 0
        root.viewTreeObserver.addOnGlobalLayoutListener {
            val now = root.width - root.paddingLeft - root.paddingRight to root.height - root.paddingTop - root.paddingBottom
            if (now != space && now.second > 0) { space = now; arrange(root) }
        }
        return root
    }

    private companion object {
        const val MICROPHONE = 1
        const val NOTIFICATIONS = 2
    }
}
