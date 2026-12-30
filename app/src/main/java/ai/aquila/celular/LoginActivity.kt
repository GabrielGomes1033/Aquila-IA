package ai.aquila.celular

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView

/** Entrada: escolher ou criar um perfil e digitar o PIN. Tudo acontece dentro do celular. */
class LoginActivity : Activity() {
    private sealed interface Step {
        data object Pick : Step
        class Enter(val profile: Profile) : Step
        /** Google, Outlook ou nenhum dos dois */
        data object Start : Step
        class Name(val account: Account?) : Step
        /** Entrar escrevendo o nome, o nick ou o ID */
        data object Find : Step
        class NewPin(val name: String, val nick: String = "", val account: Account? = null) : Step
        class Repeat(val from: NewPin, val pin: String) : Step
    }

    private val profiles by lazy { Profiles(this) }
    /** Preenchido quando a tela serve só para mudar o PIN de quem já entrou. */
    private val changing by lazy { if (intent.action == CHANGE_PIN) Session.user?.let(profiles::find) else null }
    /** Perfil que ganha um PIN novo depois de confirmar a conta */
    private var recovering: Profile? = null
    /** Mudar o nome e o nick de quem já entrou */
    private val editing by lazy { if (intent.action == RENAME) Session.user?.let(profiles::find) else null }
    /** Conta que será unida ao perfil em que a pessoa entrar */
    private var joining: Account? = null
    private var purpose = Purpose.NEW
    private var step: Step = Step.Pick
    private var typed = ""
    private var busy = false
    private var draft = ""
    private var draftNick = ""
    private var dialog: AlertDialog? = null
    private val back = BackStep(this)
    private lateinit var shield: ShieldView
    private lateinit var status: TextView
    private lateinit var dots: TextView

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(base.languageConfiguration())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action == CHANGE_PIN && changing == null) { finish(); return }
        if (intent.action == RENAME) { if (editing == null) finish() else show(Step.Name(null)); return }
        savedInstanceState?.getString("purpose")?.let { purpose = Purpose.valueOf(it) }
        savedInstanceState?.getInt("recovering")?.let { recovering = profiles.find(it) }
        if (intent.action == LINK) {
            if (Session.user == null) { finish(); return }
            purpose = Purpose.LINK
            show(Step.Start)
            return
        }
        val all = profiles.all()
        show(when {
            changing != null -> changing!!.let { if (it.hasPin) Step.Enter(it) else Step.NewPin(it.name) }
            all.isEmpty() -> Step.Start
            else -> all.singleOrNull()?.takeIf { it.hasPin }?.let(Step::Enter) ?: Step.Pick
        })
        intent.data?.let(::returned)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("purpose", purpose.name)
        recovering?.let { out.putInt("recovering", it.id) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let(::returned)
    }

    private fun google() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Google.choose(), GOOGLE)
        } catch (_: ActivityNotFoundException) {
            say(R.string.login_account_failed)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (code == GOOGLE && result == RESULT_OK) Google.chosen(data)?.let(::identified) ?: say(R.string.login_account_failed)
    }

    private fun outlook(target: Int = Session.user ?: 0) = openLink(Microsoft(this).start(purpose, target).dataString!!)

    /** Volta da página da Microsoft. */
    private fun returned(uri: Uri) {
        if (busy) return
        work(R.string.login_checking, { Microsoft(this).finish(uri) }) { result ->
            busy = false
            shield.guard = Guard.READY
            // o Android pode ter fechado esta tela enquanto o navegador estava aberto
            if (result != null) purpose = result.purpose
            val account = result?.account
            val owner = result?.let { profiles.find(it.target) }
            when {
                account == null -> refuseAccount(R.string.login_account_failed)
                purpose == Purpose.RECOVER -> if (owner?.account?.id == account.id) renew(owner) else refuseAccount(R.string.login_account_other)
                purpose == Purpose.LINK && owner?.id != Session.user -> refuseAccount(R.string.login_account_failed)
                else -> identified(account)
            }
        }
    }

    private fun refuseAccount(message: Int) {
        shield.guard = Guard.DENIED
        say(message)
    }

    private fun identified(account: Account) {
        val owner = profiles.find(account)
        if (purpose == Purpose.LINK) {
            val user = Session.user
            if (owner != null && owner.id != user) { refuseAccount(R.string.login_account_taken); return }
            if (user != null) profiles.link(user, account)
            finish()
            return
        }
        when {
            // quem já tem perfil não cria outro; o PIN continua valendo
            owner == null -> { forget(); show(Step.Name(account)) }
            owner.hasPin -> show(Step.Enter(owner))
            else -> grant(owner)
        }
    }

    private fun forgot(profile: Profile) {
        if (busy || dialog?.isShowing == true) return
        val account = profile.account
        val erase = {
            dialog = ask(R.string.login_forgot, getString(R.string.login_forgot_ask, profile.name), R.string.delete, R.string.keep) {
                profiles.delete(profile.id)
                show(if (profiles.all().isEmpty()) Step.Start else Step.Pick)
            }
        }
        if (account == null) { erase(); return }
        dialog = ask(R.string.login_forgot, getString(R.string.login_forgot_account, account.provider.label, account.email), R.string.login_confirm_account, R.string.login_erase_profile, erase) {
            purpose = Purpose.RECOVER
            if (account.provider == Provider.OUTLOOK) outlook(profile.id)
            else Google.confirm(this, account.email) { good -> if (!isDestroyed) { if (good) renew(profile) else refuseAccount(R.string.login_account_unconfirmed) } }
        }
    }

    /** A conta foi confirmada: o perfil ganha outro PIN e não perde nada. */
    private fun renew(profile: Profile) {
        recovering = profile
        show(Step.NewPin(profile.name))
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        if (!busy) { val kept = typed; show(step); typed = kept; progress() }
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    // até o Android 15 o Voltar chega por aqui
    @Deprecated("Deprecated in Java")
    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    override fun onBackPressed() { back.action?.invoke() ?: super.onBackPressed() }

    /** O passo anterior, ou null quando voltar é sair. */
    private fun before(now: Step): (() -> Unit)? = when (now) {
        Step.Pick -> null
        is Step.Enter -> if (changing == null && profiles.all().size > 1) ({ show(Step.Pick) }) else null
        Step.Start -> if (purpose != Purpose.LINK && profiles.all().isNotEmpty()) ({ show(Step.Pick) }) else null
        is Step.Name -> if (editing == null) ({ forget(); show(Step.Start) }) else null
        Step.Find -> ({ draft = ""; show(joining?.let { Step.Name(it) } ?: Step.Pick) })
        is Step.NewPin -> recovering.let { owner ->
            if (changing != null) null else if (owner != null) ({ recovering = null; purpose = Purpose.NEW; show(Step.Enter(owner)) }) else ({ show(Step.Name(now.account)) })
        }
        is Step.Repeat -> ({ show(now.from) })
    }

    private fun show(next: Step) {
        step = next
        back.action = before(next)?.let { go -> { if (!busy) go() } }
        typed = ""
        busy = false
        val screen = resources.configuration
        val side = screen.screenWidthDp >= 560 && screen.screenHeightDp < 480
        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                colors = intArrayOf(getColor(R.color.glow), getColor(R.color.panel))
                gradientRadius = dp(360).toFloat()
                setGradientCenter(if (side) 0.25f else 0.5f, if (side) 0.5f else 0.28f)
            }
            addView(CipherBackground(context), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        val head = column()
        head.addView(code(getString(R.string.login_banner), 12f, getColor(R.color.light)))
        shield = ShieldView(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val size = if (side) (screen.screenHeightDp * 0.6f).toInt() else minOf(250, (screen.screenHeightDp * 0.31f).toInt())
        head.addView(shield, LinearLayout.LayoutParams(MATCH_PARENT, root.dp(size)).apply { topMargin = root.dp(8) })
        status = code("", 16f, Color.WHITE).asHeading()
        val body = column()
        body.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = root.dp(10); bottomMargin = root.dp(10) })
        when (next) {
            Step.Pick -> pick(body)
            is Step.Enter -> enter(body, next.profile)
            Step.Start -> start(body)
            Step.Find -> search(body)
            is Step.Name -> name(body, next.account)
            is Step.NewPin -> newPin(body, next)
            is Step.Repeat -> { status.decipher(getString(R.string.login_repeat)); keypad(body) }
        }
        val both = LinearLayout(this).apply {
            orientation = if (side) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(12), dp(20), dp(16))
            addView(head, if (side) LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f) else LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(body, if (side) LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f) else LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(both) }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.padForSystemBars()
        setContentView(root)
    }

    private fun pick(body: LinearLayout) {
        joining = null
        status.decipher(getString(R.string.login_who))
        for (profile in profiles.all()) {
            body.addView(pill(if (profile.hasPin) "🔒  ${profile.name}" else profile.name) {
                if (profile.hasPin) show(Step.Enter(profile)) else grant(profile)
            }.apply { contentDescription = getString(if (profile.hasPin) R.string.login_as_pin else R.string.login_as, profile.name) }, wide())
        }
        body.addView(pill(getString(R.string.login_by)) { forget(); show(Step.Find) }, wide(22))
        body.addView(pill(getString(R.string.login_new)) { show(Step.Start) }, wide())
    }

    private fun start(body: LinearLayout) {
        joining = null
        val linking = purpose == Purpose.LINK
        if (!linking) { purpose = Purpose.NEW; recovering = null }
        status.decipher(getString(if (linking) R.string.login_link else R.string.login_start))
        body.addView(note(getString(R.string.login_start_help)))
        body.addView(pill(getString(R.string.login_google)) { if (!busy) google() }, wide())
        if (Microsoft.client.isNotEmpty()) body.addView(pill(getString(R.string.login_outlook)) { if (!busy) outlook() }, wide())
        if (!linking) body.addView(pill(getString(R.string.login_local)) { if (!busy) { forget(); show(Step.Name(null)) } }, wide())
        if (linking || profiles.all().isNotEmpty()) body.addView(pill(getString(R.string.cancel)) { if (linking) finish() else show(Step.Pick) }, wide(22))
    }

    private fun enter(body: LinearLayout, profile: Profile) {
        status.decipher(getString(if (changing != null) R.string.login_current else R.string.login_pin, profile.name))
        keypad(body)
        if (changing != null) return
        body.addView(Flow(this).apply {
            addView(pill(getString(R.string.login_other)) { if (!busy) show(Step.Pick) })
            addView(pill(getString(R.string.login_forgot)) { forgot(profile) })
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = body.dp(12) })
    }

    private fun field(hint: Int, text: String, limit: Int, type: Int, last: Boolean, done: () -> Unit) = EditText(this).apply {
        this.hint = getString(hint)
        setHintTextColor(getColor(R.color.hint))
        setTextColor(getColor(R.color.bg))
        background = shape(Color.WHITE, 24)
        setPadding(dp(20), 0, dp(20), 0)
        textSize = 17f
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or type
        filters = arrayOf(InputFilter.LengthFilter(limit))
        imeOptions = if (last) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
        if (last) setOnEditorActionListener { _, action, _ -> (action == EditorInfo.IME_ACTION_DONE).also { if (it) done() } }
        setText(text)
    }

    private fun hideKeyboard() = getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(shield.windowToken, 0)

    /** Quem já tem perfil entra pelo nome, nick ou ID. O PIN continua valendo. */
    private fun search(body: LinearLayout) {
        val joining = joining
        status.decipher(getString(R.string.login_find))
        body.addView(note(if (joining == null) getString(R.string.login_find_help) else getString(R.string.login_join_help, joining.provider.label, joining.email)))
        lateinit var box: EditText
        fun next() {
            if (busy) return
            draft = box.text.toString()
            val owner = profiles.find(draft)
            if (owner == null) { refuseAccount(R.string.login_find_none); return }
            if (joining != null && owner.account != null) { refuseAccount(R.string.login_join_taken); return }
            hideKeyboard()
            draft = ""
            if (owner.hasPin) show(Step.Enter(owner)) else grant(owner)
        }
        box = field(R.string.login_find_hint, draft, Profiles.MAX_NAME, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, true, ::next)
        box.addTextChangedListener { draft = it }
        body.addView(box, LinearLayout.LayoutParams(MATCH_PARENT, body.dp(52)).apply { topMargin = body.dp(12) })
        body.addView(pill(getString(R.string.login_enter)) { next() }, wide())
        body.addView(pill(getString(R.string.back)) { if (!busy) { draft = ""; show(if (joining == null) Step.Pick else Step.Name(joining)) } }, wide())
    }

    /** Criar um perfil ou, com [editing], mudar o nome e o nick de quem já entrou. */
    private fun name(body: LinearLayout, account: Account?) {
        val editing = editing
        status.decipher(getString(if (editing == null) R.string.login_name else R.string.login_rename))
        body.addView(note(if (editing != null) getString(R.string.login_rename_help) else if (account == null) getString(R.string.login_name_help) else getString(R.string.login_name_account, account.provider.label, account.email)))
        if (draft.isEmpty()) draft = editing?.name ?: account?.name?.substringBefore(' ').orEmpty()
        if (draftNick.isEmpty()) draftNick = editing?.nick ?: if (draft.isEmpty()) "" else profiles.suggest(draft)
        lateinit var name: EditText
        lateinit var nick: EditText
        fun next() {
            draft = name.text.toString().trim()
            if (draft.isEmpty()) { say(R.string.login_name_empty); return }
            if (profiles.taken(draft, editing?.id)) { say(R.string.login_name_taken); return }
            val chosen = Profiles.nick(nick.text.toString())
            if (chosen == null) { say(R.string.login_nick_bad); return }
            if (profiles.taken(chosen, editing?.id)) { say(R.string.login_nick_taken); return }
            hideKeyboard()
            if (editing != null) { profiles.rename(editing.id, draft, chosen); finish() } else show(Step.NewPin(draft, chosen, account))
        }
        name = field(R.string.login_name_hint, draft, Profiles.MAX_NAME, InputType.TYPE_TEXT_FLAG_CAP_WORDS, false, ::next)
        nick = field(R.string.login_nick_hint, draftNick, Profiles.MAX_NICK + 1, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, true, ::next)
        // o nick acompanha o nome até a pessoa escrever o dela
        var suggested = if (editing != null) null else draftNick.takeIf { it.isEmpty() || it == profiles.suggest(draft) }
        name.addTextChangedListener {
            draft = it
            if (suggested != null && nick.text.toString() == suggested) {
                suggested = if (it.isBlank()) "" else profiles.suggest(it)
                nick.setText(suggested)
            }
        }
        nick.addTextChangedListener { draftNick = it }
        body.addView(name, LinearLayout.LayoutParams(MATCH_PARENT, body.dp(52)).apply { topMargin = body.dp(12) })
        body.addView(nick, LinearLayout.LayoutParams(MATCH_PARENT, body.dp(52)).apply { topMargin = body.dp(10) })
        body.addView(pill(getString(if (editing == null) R.string.proceed else R.string.save)) { next() }, wide())
        if (account != null && profiles.all().any { it.account == null }) body.addView(pill(getString(R.string.login_join)) { forget(); joining = account; show(Step.Find) }, wide())
        body.addView(pill(getString(if (editing == null) R.string.back else R.string.cancel)) { if (editing != null) finish() else { forget(); show(Step.Start) } }, wide())
    }

    private fun forget() { draft = ""; draftNick = "" }

    private fun EditText.addTextChangedListener(changed: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable) = changed(s.toString())
    })

    private fun newPin(body: LinearLayout, step: Step.NewPin) {
        status.decipher(getString(R.string.login_new_pin))
        body.addView(note(getString(R.string.login_new_pin_help)))
        keypad(body)
        body.addView(pill(getString(R.string.login_no_pin)) { if (!busy) save(step, null) }, wide())
    }

    /** Teclado próprio: os números grandes não dependem do teclado do celular, que pode guardar o que se digita. */
    private fun keypad(body: LinearLayout) {
        dots = code("", 24f, getColor(R.color.gold))
        body.addView(dots)
        val grid = column().apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
        for (line in listOf("123", "456", "789", " 0<")) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
            for (c in line) {
                val key: View = if (c == ' ') Space(this) else Button(this).apply {
                    text = if (c == '<') "⌫" else "$c"
                    if (c == '<') contentDescription = getString(R.string.login_erase)
                    typeface = Typeface.MONOSPACE
                    textSize = 22f
                    setTextColor(Color.WHITE)
                    setPadding(0, 0, 0, 0)
                    background = ripple(shape(0x990A2547.toInt(), 12, getColor(R.color.line)), 12)
                    stateListAnimator = null
                    setOnClickListener { press(c) }
                }
                row.addView(key, LinearLayout.LayoutParams(body.dp(76), body.dp(52)).apply { setMargins(body.dp(5), body.dp(4), body.dp(5), body.dp(4)) })
            }
            grid.addView(row)
        }
        body.addView(grid)
        progress()
    }

    private fun press(key: Char) {
        if (busy) return
        if (shield.guard != Guard.READY) shield.guard = Guard.READY
        typed = if (key == '<') typed.dropLast(1) else (typed + key).take(Profiles.PIN)
        progress()
        if (typed.length < Profiles.PIN) return
        val pin = typed
        when (val now = step) {
            is Step.Enter -> verify(now.profile, pin)
            is Step.NewPin -> show(Step.Repeat(now, pin))
            is Step.Repeat -> if (pin == now.pin) save(now.from, pin) else {
                show(now.from)
                shield.guard = Guard.DENIED
                say(R.string.login_different)
            }
            else -> Unit
        }
    }

    private fun progress() {
        if (!::dots.isInitialized || step is Step.Pick || step is Step.Name || step is Step.Start || step is Step.Find) return
        dots.text = "◆".repeat(typed.length) + "◇".repeat(Profiles.PIN - typed.length)
        dots.contentDescription = getString(R.string.login_typed, typed.length, Profiles.PIN)
        shield.lit = typed.length
    }

    private fun verify(profile: Profile, pin: String) {
        val wait = profiles.wait(profile.id)
        if (wait > 0) { refuse(getString(R.string.login_wait, wait)); return }
        work(R.string.login_checking, { profiles.check(profile.id, pin) }) { good ->
            when {
                good && changing != null -> show(Step.NewPin(profile.name))
                good -> grant(profile)
                else -> refuse(profiles.wait(profile.id).let { if (it > 0) getString(R.string.login_wait, it) else getString(R.string.login_wrong) })
            }
        }
    }

    private fun refuse(message: String) {
        busy = false
        typed = ""
        progress()
        shield.guard = Guard.DENIED
        tell(message)
    }

    private fun save(from: Step.NewPin, pin: String?) {
        val old = changing ?: recovering
        work(R.string.login_saving, { if (old != null) profiles.setPin(old.id, pin); old ?: profiles.create(from.name, pin, from.account, from.nick) }) { profile ->
            if (changing != null) finish() else grant(profile)
        }
    }

    /** A conta do PIN demora de propósito, então sai da linha da tela. */
    private fun <T> work(message: Int, job: () -> T, done: (T) -> Unit) {
        busy = true
        shield.guard = Guard.CHECKING
        say(message)
        Thread {
            val result = job()
            runOnUiThread { if (!isDestroyed) done(result) }
        }.start()
    }

    private fun grant(profile: Profile) {
        busy = true
        // une só depois do PIN: escolher a conta não basta para ficar com o perfil de outra pessoa
        joining?.let { if (profile.account == null && profiles.find(it) == null) profiles.link(profile.id, it) }
        joining = null
        Session.enter(this, profile)
        shield.guard = Guard.GRANTED
        tell(getString(R.string.login_granted, profile.name))
        shield.postDelayed({
            if (isDestroyed) return@postDelayed
            val prefs = Prefs(this, profile.id)
            val next = if (prefs.style == null && !prefs.quizOffered) Intent(this, QuizActivity::class.java).putExtra(QuizActivity.FIRST, true)
            else Intent(this, MainActivity::class.java).setAction(intent.action)
            startActivity(next)
            finish()
        }, 900)
    }

    private fun say(text: Int) = tell(getString(text))

    @Suppress("DEPRECATION")
    private fun tell(text: String) {
        status.decipher(text)
        status.announceForAccessibility(text)
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun code(text: String, size: Float, color: Int) = label(text, size, color).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); gravity = Gravity.CENTER }

    private fun note(text: String) = label(text, 15f, getColor(R.color.muted)).apply { gravity = Gravity.CENTER }

    private fun wide(top: Int = 10) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = shield.dp(top) }

    companion object {
        const val CHANGE_PIN = "ai.aquila.celular.CHANGE_PIN"
        const val LINK = "ai.aquila.celular.LINK"
        const val RENAME = "ai.aquila.celular.RENAME"
        private const val GOOGLE = 1
    }
}
