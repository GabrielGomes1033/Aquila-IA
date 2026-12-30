package ai.aquila.celular

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Lembretes e preferências. */
class MenuActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var saved: LinearLayout
    private lateinit var learned: LinearLayout
    private lateinit var city: LinearLayout
    private var dialog: AlertDialog? = null

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(base.languageConfiguration())
    }

    private val prefs by lazy { Prefs(this) }
    private val secrets by lazy { Secrets(this) }
    private val habits by lazy { Habits(this) }
    private val packs by lazy { Packs(this) }
    private var packRows = emptyList<PackRow>()
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            packRows.forEach { it.update() }
            handler.postDelayed(this, 1000)
        }
    }
    private val memory by lazy { SavedAnswers(this) }
    private val reminders by lazy { Reminders(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(roundButton(R.drawable.ic_back, R.string.back, Color.WHITE) { finish() }, LinearLayout.LayoutParams(content.dp(48), content.dp(48)))
        bar.addView(label(getString(R.string.menu), 20f, bold = true).asHeading().apply { setPadding(dp(8), 0, 0, 0) })
        content.addView(bar)

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.section(R.string.reminders, list)

        if (!BuildConfig.LOJA) content.section(R.string.ai, keyForm(secrets, Secrets.GROQ, R.string.ai_help, "https://console.groq.com/keys"))
        if (!BuildConfig.LOJA) content.section(R.string.web, keyForm(secrets, Secrets.TAVILY, R.string.web_help, "https://app.tavily.com"))

        val offline = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        offline.addView(label(getString(R.string.offline_help), 15f, getColor(R.color.muted)))
        packRows = Packs.ALL.map { pack -> PackRow(pack).also { offline.addView(it.view) } }
        offline.addView(Switch(this).apply {
            text = getString(R.string.local_only)
            textSize = 16f
            minHeight = dp(48)
            isChecked = prefs.localOnly
            setOnCheckedChangeListener { _, on -> prefs.localOnly = on }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        offline.addView(label(getString(R.string.local_only_help), 14f, getColor(R.color.muted)))
        content.section(R.string.offline, offline)

        city = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.section(R.string.weather, city)

        val answers = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        answers.addView(label(getString(R.string.saved_help), 15f, getColor(R.color.muted)))
        answers.addView(Switch(this).apply {
            text = getString(R.string.save_answers)
            textSize = 16f
            minHeight = dp(48)
            isChecked = prefs.saveAnswers
            setOnCheckedChangeListener { _, on -> prefs.saveAnswers = on }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        saved = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        answers.addView(saved)
        content.section(R.string.saved, answers)

        val learning = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        learning.addView(label(getString(R.string.learned_help), 15f, getColor(R.color.muted)))
        learning.addView(Switch(this).apply {
            text = getString(R.string.learn)
            textSize = 16f
            minHeight = dp(48)
            isChecked = prefs.learn
            setOnCheckedChangeListener { _, on -> prefs.learn = on }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        learned = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        learning.addView(learned)
        content.section(R.string.learned, learning)

        val apps = Brain(this, prefs, reminders).musicApps()
        val group = RadioGroup(this)
        (listOf<Pair<String?, String>>(null to getString(R.string.music_auto)) + apps.map { it.packageName to it.label }).forEach { (pkg, name) ->
            val button = RadioButton(this).apply {
                id = View.generateViewId()
                text = name
                textSize = 16f
                minHeight = dp(48)
                setOnClickListener { prefs.musicApp = pkg }
            }
            group.addView(button, RadioGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            if (pkg == prefs.musicApp) group.check(button.id)
        }
        content.section(R.string.music, group)

        content.section(R.string.voice, Switch(this).apply {
            text = getString(R.string.voice_replies)
            textSize = 16f
            minHeight = dp(48)
            isChecked = prefs.voiceReplies
            setOnCheckedChangeListener { _, on -> prefs.voiceReplies = on }
        })

        val assistant = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        assistant.addView(label(getString(R.string.assistant_help), 15f, getColor(R.color.muted)))
        assistant.addView(pill(getString(R.string.assistant_open)) {
            try {
                startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, content.dp(48)).apply { topMargin = content.dp(10) })
        content.section(R.string.assistant, assistant)

        val privacy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        privacy.addView(label(getString(R.string.privacy_text), 15f, getColor(R.color.muted)))
        privacy.addView(pill(getString(R.string.wipe)) { confirm(getString(R.string.wipe_ask)) { wipe() } },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = content.dp(10) })
        if (BuildConfig.LOJA) privacy.addView(pill(getString(R.string.policy)) { openLink(BuildConfig.POLITICA) },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = content.dp(10) })
        content.section(R.string.privacy, privacy)

        val about = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        about.addView(label(getString(R.string.about_text, BuildConfig.VERSION_NAME), 15f, getColor(R.color.muted)))
        if (BuildConfig.LOJA) {
            about.addView(label(getString(R.string.about_contact, BuildConfig.CONTATO), 15f, getColor(R.color.muted)).apply { setTextIsSelectable(true) })
            about.addView(pill(getString(R.string.source_code)) { openLink(BuildConfig.CODIGO) },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = content.dp(10) })
        }
        content.section(R.string.about, about)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.panel))
            padForSystemBars()
            addView(content)
        })
    }

    override fun onResume() {
        super.onResume()
        reminders.showMissed()
        refresh()
        tick.run()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private fun confirm(message: String, action: () -> Unit) {
        if (dialog?.isShowing == true) return
        dialog = ask(R.string.confirm_title, message, R.string.delete, R.string.keep, onYes = action)
    }

    /** Tudo o que é da pessoa. Os pacotes offline são iguais para todos e ficam. */
    private fun wipe() {
        reminders.clear()
        habits.clear()
        memory.clear()
        for (name in listOf(Secrets.GROQ, Secrets.TAVILY)) secrets.put(name, null)
        prefs.clear()
        // recomeça para a conversa também sair da tela e da memória
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private inner class PackRow(private val pack: Pack) {
        private val status = label("", 14f, getColor(R.color.muted))
        private var busy = false
        private val button = pill("") {
            if (!busy && packs.isReady(pack)) confirm(getString(R.string.pack_delete_ask, getString(pack.title))) { packs.delete(pack); update() }
            else { if (busy) packs.delete(pack) else packs.download(pack); update() }
        }
        val view = LinearLayout(this@MenuActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(getString(pack.title)))
                addView(status)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(button, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)))
        }

        fun update() {
            val state = packs.state(pack)
            busy = state !is PackState.None && state !is PackState.Failed && state !is PackState.Ready
            status.text = when (state) {
                PackState.None -> getString(R.string.pack_none)
                PackState.Starting -> getString(R.string.pack_starting)
                PackState.Waiting -> getString(R.string.pack_waiting)
                is PackState.Downloading -> getString(R.string.pack_downloading, state.percent)
                PackState.Checking -> getString(R.string.pack_checking)
                is PackState.Failed -> getString(R.string.pack_failed, reason(state.reason))
                is PackState.Ready -> if (state.date.isEmpty()) getString(R.string.pack_ready) else getString(R.string.pack_ready_date, state.date)
            }
            button.text = getString(if (busy) R.string.cancel else if (state is PackState.Ready) R.string.delete else R.string.download)
            button.contentDescription = "${button.text}: ${getString(pack.title)}"
        }
    }

    private fun reason(code: String) = when (code) {
        Packs.CANCELLED -> getString(R.string.pack_cancelled)
        Packs.NO_SPACE -> getString(R.string.pack_no_space)
        Packs.NO_SITE -> getString(R.string.pack_no_site)
        Packs.BROKEN -> getString(R.string.pack_broken)
        Packs.UNREADABLE -> getString(R.string.pack_unreadable)
        else -> if (code.toIntOrNull() != null) getString(R.string.pack_error, code) else code
    }

    private fun refresh() {
        list.removeAllViews()
        val all = reminders.all()
        if (all.isEmpty()) list.addView(label(getString(R.string.no_reminders), 15f, getColor(R.color.muted)))
        if (all.isNotEmpty() && !reminders.canNotify()) {
            list.addView(label(getString(R.string.notify_off), 15f, getColor(R.color.gold)))
            list.addView(pill(getString(R.string.notify_open)) {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = list.dp(8) })
        }
        if (all.isNotEmpty() && !reminders.onTime() && Build.VERSION.SDK_INT >= 31) {
            list.addView(label(getString(R.string.exact_off), 15f, getColor(R.color.muted)))
            list.addView(pill(getString(R.string.exact_open)) {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", packageName, null)))
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = list.dp(8) })
        }
        val now = LocalDateTime.now()
        for (item in all) {
            val moment = Brain.moment(item.at, item.days, prefs.lang, now)
            list.row(item.text, if (item.missed(now)) getString(R.string.missed, moment) else moment, getString(R.string.reminder_delete_ask, item.text)) { reminders.delete(item.id) }
        }
        city.removeAllViews()
        val place = prefs.city
        if (place == null) city.addView(label(getString(R.string.no_city), 15f, getColor(R.color.muted)))
        else city.row(place, getString(R.string.city_help)) { prefs.city = null }
        learned.removeAllViews()
        val known = habits.all()
        if (known.isEmpty()) learned.addView(label(getString(R.string.no_learned), 15f, getColor(R.color.muted)))
        for (item in known.take(20)) {
            val last = item.times.first().format(DateTimeFormatter.ofPattern(getString(R.string.date_time)))
            learned.row(item.habit.label, resources.getQuantityString(R.plurals.learned_times, item.times.size, item.times.size, last)) { habits.delete(item.habit) }
        }
        if (known.isNotEmpty()) {
            learned.addView(pill(getString(R.string.forget_all)) { confirm(getString(R.string.forget_all_ask)) { habits.clear(); refresh() } },
                LinearLayout.LayoutParams(WRAP_CONTENT, learned.dp(48)).apply { topMargin = learned.dp(8) })
        }
        saved.removeAllViews()
        val answers = memory.all()
        if (answers.isEmpty()) saved.addView(label(getString(R.string.no_saved), 15f, getColor(R.color.muted)))
        for (item in answers.take(20)) saved.row(item.question, Answers.savedOn(item.created, prefs.lang)) { memory.delete(item.id) }
        if (answers.isNotEmpty()) {
            saved.addView(pill(getString(R.string.delete_all, answers.size)) { confirm(getString(R.string.delete_all_ask)) { memory.clear(); refresh() } },
                LinearLayout.LayoutParams(WRAP_CONTENT, saved.dp(48)).apply { topMargin = saved.dp(8) })
        }
    }

    private fun LinearLayout.row(title: String, detail: String, ask: String? = null, onDelete: () -> Unit) {
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(title))
        texts.addView(label(detail, 14f, getColor(R.color.muted)))
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(pill(getString(R.string.delete)) { if (ask == null) { onDelete(); refresh() } else confirm(ask) { onDelete(); refresh() } }.apply {
            contentDescription = "${getString(R.string.delete)}: $title"
        }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)))
        addView(row)
    }

    /** A chave salva nunca é mostrada de volta, só substituída ou apagada. */
    private fun keyForm(secrets: Secrets, name: String, help: Int, site: String): View {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val status = label("", 15f).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        fun update() { status.text = getString(if (secrets.has(name)) R.string.key_saved else R.string.key_missing) }
        update()
        val field = EditText(this).apply {
            hint = getString(R.string.key_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            textSize = 16f
            minHeight = form.dp(52)
        }
        val buttons = Flow(this)
        val service = if (name == Secrets.GROQ) "Groq" else "Tavily"
        fun button(text: Int, onClick: () -> Unit) = buttons.addView(
            pill(getString(text), onClick).apply { contentDescription = "${getString(text)}: $service" },
        )
        button(R.string.key_save) {
            val key = field.text.toString().trim()
            if (!Secrets.valid(key)) status.text = getString(R.string.key_invalid)
            else if (!secrets.put(name, key)) status.text = getString(R.string.key_not_stored)
            else {
                field.text.clear()
                update()
                if (!prefs.localOnly) {
                    status.text = getString(R.string.key_testing, service)
                    Thread {
                        val good = Secrets.check(name, key)
                        runOnUiThread {
                            // pode ter sido trocada ou apagada enquanto testava
                            if (!isDestroyed && secrets.get(name) == key) {
                                if (good == false) secrets.put(name, null)
                                status.text = getString(when (good) { true -> R.string.key_works; false -> R.string.key_refused; null -> R.string.key_untested }, service)
                            }
                        }
                    }.start()
                }
            }
        }
        button(R.string.key_create) { openLink(site) }
        button(R.string.delete) {
            if (secrets.has(name)) confirm(getString(R.string.key_delete_ask, service)) { secrets.put(name, null); update() }
        }
        form.addView(label(getString(help), 15f, getColor(R.color.muted)))
        form.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = form.dp(8) })
        form.addView(field, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        form.addView(buttons)
        return form
    }

    private fun pill(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 15f
        minHeight = dp(48)
        setTextColor(Color.WHITE)
        setPadding(dp(18), 0, dp(18), 0)
        background = ripple(shape(getColor(R.color.bubble), 24, getColor(R.color.line)), 24)
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    private fun LinearLayout.section(title: Int, body: View) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(getColor(R.color.card), 16)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        card.addView(label(getString(title), 17f, bold = true).asHeading().apply { setPadding(0, 0, 0, dp(8)) })
        card.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
    }
}
