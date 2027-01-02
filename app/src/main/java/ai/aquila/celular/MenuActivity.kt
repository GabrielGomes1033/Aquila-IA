package ai.aquila.celular

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.util.Log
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
    private lateinit var missed: LinearLayout
    private lateinit var told: LinearLayout
    private lateinit var city: LinearLayout
    private lateinit var person: LinearLayout
    private lateinit var ownVoice: Switch
    private var locked = false
    private var dialog: AlertDialog? = null

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(base.languageConfiguration())
    }

    private val prefs by lazy { Prefs(this) }
    private val secrets by lazy { Secrets(this) }
    private val habits by lazy { Habits(this) }
    private val notes by lazy { Notes(this) }
    private val misses by lazy { Misses(this) }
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
        val begin = SystemClock.uptimeMillis()
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(roundButton(R.drawable.ic_back, R.string.back, Color.WHITE) { finish() }, LinearLayout.LayoutParams(content.dp(48), content.dp(48)))
        bar.addView(label(getString(R.string.menu), 20f, bold = true).asHeading().apply { setPadding(dp(8), 0, 0, 0) })
        content.addView(bar)

        person = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.section(R.string.profile, person)

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.section(R.string.reminders, list)

        if (!BuildConfig.LOJA) content.section(R.string.ai, keyForm(secrets, Secrets.GROQ, R.string.ai_help, "https://console.groq.com/keys"))
        if (!BuildConfig.LOJA) content.section(R.string.web, keyForm(secrets, Secrets.TAVILY, R.string.web_help, "https://app.tavily.com"))

        val offline = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        offline.addView(label(getString(R.string.offline_help), 15f, getColor(R.color.muted)))
        packRows = Packs.OFFLINE.map { pack -> PackRow(pack).also { offline.addView(it.view) } }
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

        told = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.section(R.string.notes, told)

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

        missed = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.section(R.string.misses, missed)

        val group = RadioGroup(this)
        fun choice(pkg: String?, name: String) {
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
        choice(null, getString(R.string.music_auto))
        // ler os aplicativos instalados demora: a tela abre antes
        Thread {
            val apps = Brain(this, prefs, reminders).musicApps()
            runOnUiThread { if (!isDestroyed) for (app in apps) choice(app.packageName, app.label) }
        }.start()
        content.section(R.string.music, group)

        val speech = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        speech.addView(Switch(this).apply {
            text = getString(R.string.voice_replies)
            textSize = 16f
            minHeight = dp(48)
            isChecked = prefs.voiceReplies
            setOnCheckedChangeListener { _, on -> prefs.voiceReplies = on }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        speech.addView(label(getString(R.string.own_voice_help), 15f, getColor(R.color.muted)))
        ownVoice = Switch(this).apply {
            text = getString(R.string.own_voice_use)
            textSize = 16f
            minHeight = dp(48)
            isChecked = prefs.ownVoice
            setOnCheckedChangeListener { _, on -> prefs.ownVoice = on }
        }
        speech.addView(ownVoice, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        speech.addView(voicePicker())
        content.section(R.string.voice, speech)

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
        Log.i("AquilaMenu", "montado em ${SystemClock.uptimeMillis() - begin} ms")
    }

    override fun onStart() { super.onStart(); locked = Session.start(this) }

    override fun onStop() { Session.stop(); super.onStop() }

    override fun onResume() {
        super.onResume()
        if (locked) { restart(); return }
        reminders.showMissed()
        refresh()
        tick.run()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    /** Escolhe entre as vozes do celular e ajusta o tom, sempre tocando uma amostra. */
    private fun voicePicker(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val status = label(getString(R.string.voice_pick_help), 15f, getColor(R.color.muted)).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        fun sample() = voice().speak(getString(R.string.voice_sample), prefs.lang)
        val buttons = Flow(this)
        buttons.addView(pill(getString(R.string.voice_next)) {
            val all = voice().voices(prefs.lang)
            if (all.isEmpty()) status.text = getString(R.string.voice_loading)
            else {
                val next = (all.indexOf(prefs.voiceName(prefs.lang)) + 1) % all.size
                prefs.setVoiceName(prefs.lang, all[next])
                // para ouvir a voz do Android, a da AQUILA precisa sair
                ownVoice.isChecked = false
                status.text = getString(R.string.voice_chosen, next + 1, all.size)
                sample()
            }
        })
        buttons.addView(pill(getString(R.string.voice_listen)) { sample() })
        buttons.addView(pill(getString(R.string.voice_slower)) { prefs.voiceSpeed -= 0.1f; sample() })
        buttons.addView(pill(getString(R.string.voice_faster)) { prefs.voiceSpeed += 0.1f; sample() })
        buttons.addView(pill(getString(R.string.voice_lower)) { prefs.voicePitch -= 0.1f; sample() })
        buttons.addView(pill(getString(R.string.voice_higher)) { prefs.voicePitch += 0.1f; sample() })
        buttons.addView(pill(getString(R.string.voice_default)) {
            prefs.setVoiceName(prefs.lang, null)
            prefs.voicePitch = 1f
            prefs.voiceSpeed = 1f
            ownVoice.isChecked = true
            status.text = getString(R.string.voice_pick_help)
            sample()
        })
        box.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = box.dp(8) })
        box.addView(buttons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = box.dp(10) })
        // prepara a fala já, para o primeiro toque responder
        voice()
        return box
    }

    private var sampler: Voice? = null

    private fun voice(): Voice = sampler ?: Voice(this, object : Voice.Events {
        override fun onPartial(text: String) = Unit
        override fun onHeard(text: String) = Unit
        override fun onListenEnd(message: String?) = Unit
        override fun onSpeakEnd() = Unit
    }, prefs::style, prefs, prefs::localOnly).also { sampler = it }

    override fun onDestroy() {
        sampler?.close()
        dialog?.dismiss()
        super.onDestroy()
    }

    private fun confirm(message: String, action: () -> Unit) {
        if (dialog?.isShowing == true) return
        dialog = ask(R.string.confirm_title, message, R.string.delete, R.string.keep, onYes = action)
    }

    /** Tudo o que é da pessoa, com o perfil. Os pacotes offline são iguais para todos e ficam. */
    private fun wipe() {
        Profiles(this).delete(Profiles.active(this))
        // recomeça para a conversa também sair da tela e da memória
        restart()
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
                is PackState.Waiting -> getString(when (state.reason) {
                    Hold.WIFI -> R.string.pack_waiting; Hold.HOT -> R.string.pack_hot; Hold.RETRY -> R.string.pack_retry; Hold.QUEUE -> R.string.pack_queue
                })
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

    private fun showPerson() {
        person.removeAllViews()
        val profile = Session.user?.let { Profiles(this).find(it) }
        if (profile != null) {
            person.addView(label(profile.name, 18f, bold = true))
            person.addView(label(getString(R.string.handles, profile.nick, profile.code), 15f, getColor(R.color.muted)).apply { setTextIsSelectable(true) })
        }
        profile?.account?.let { person.addView(label(getString(R.string.account_is, it.provider.label, it.email), 15f, getColor(R.color.muted))) }
        val style = prefs.style
        person.addView(label(if (style == null) getString(R.string.style_none) else getString(
            R.string.style_is, resources.getStringArray(R.array.tones)[style.tone.ordinal], resources.getStringArray(R.array.lengths)[style.length.ordinal],
        ), 15f, getColor(R.color.muted)))
        person.addView(Flow(this).apply {
            addView(pill(getString(if (style == null) R.string.quiz_start else R.string.quiz_redo_menu)) { startActivity(Intent(context, QuizActivity::class.java)) })
            if (profile != null) addView(pill(getString(R.string.rename)) { startActivity(Intent(context, LoginActivity::class.java).setAction(LoginActivity.RENAME)) })
            if (profile != null) addView(pill(getString(if (profile.hasPin) R.string.pin_change else R.string.pin_create)) {
                startActivity(Intent(context, LoginActivity::class.java).setAction(LoginActivity.CHANGE_PIN))
            })
            if (profile != null) addView(pill(getString(if (profile.account == null) R.string.account_link else R.string.account_unlink)) {
                if (profile.account == null) startActivity(Intent(context, LoginActivity::class.java).setAction(LoginActivity.LINK))
                else if (dialog?.isShowing != true) dialog = ask(R.string.account_unlink, getString(R.string.account_unlink_ask), R.string.account_unlink_yes, R.string.keep) {
                    Profiles(this@MenuActivity).link(profile.id, null); refresh()
                }
            })
            addView(pill(getString(R.string.switch_user)) { Session.user = null; restart(LoginActivity::class.java) })
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = person.dp(10) })
    }

    private fun refresh() {
        showPerson()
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
            list.addView(label(getString(R.string.exact_off), 15f, getColor(R.color.gold)))
            list.addView(pill(getString(R.string.exact_open)) {
                startActivity(reminders.onTimeSettings())
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = list.dp(8) })
        }
        val now = LocalDateTime.now()
        for (same in Reminders.together(all)) {
            val item = same[0]
            val moment = Brain.moment(item.at, item.days, prefs.lang, now, same.map { it.at.toLocalTime() })
            list.row(item.text, if (item.missed(now)) getString(R.string.missed, moment) else moment, getString(R.string.reminder_delete_ask, item.text)) { same.forEach { reminders.delete(it.id) } }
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
        showNotes()
        showMisses()
        saved.removeAllViews()
        val answers = memory.all()
        if (answers.isEmpty()) saved.addView(label(getString(R.string.no_saved), 15f, getColor(R.color.muted)))
        for (item in answers.take(20)) saved.row(item.question, Answers.savedOn(item.created, prefs.lang)) { memory.delete(item.id) }
        if (answers.isNotEmpty()) {
            saved.addView(pill(getString(R.string.delete_all, answers.size)) { confirm(getString(R.string.delete_all_ask)) { memory.clear(); refresh() } },
                LinearLayout.LayoutParams(WRAP_CONTENT, saved.dp(48)).apply { topMargin = saved.dp(8) })
        }
    }

    private fun showNotes() {
        told.removeAllViews()
        told.addView(label(getString(R.string.notes_help), 15f, getColor(R.color.muted)))
        val all = notes.all()
        if (all.isEmpty()) { told.addView(label(getString(R.string.no_notes), 15f, getColor(R.color.muted))); return }
        for (item in all) told.row(item.text, getString(R.string.notes_since, item.at.format(DateTimeFormatter.ofPattern(getString(R.string.date_time))))) { notes.delete(item.id) }
        told.addView(pill(getString(R.string.notes_clear)) { confirm(getString(R.string.notes_clear_ask)) { notes.clear(); refresh() } },
            LinearLayout.LayoutParams(WRAP_CONTENT, told.dp(48)).apply { topMargin = told.dp(8) })
    }

    private fun showMisses() {
        missed.removeAllViews()
        missed.addView(label(getString(R.string.misses_help), 15f, getColor(R.color.muted)))
        val all = misses.all()
        if (all.isEmpty()) { missed.addView(label(getString(R.string.no_misses), 15f, getColor(R.color.muted))); return }
        val wants = resources.getStringArray(R.array.miss_wants)
        for (item in all.take(20)) missed.row(item.phrase, "${item.reply.take(80)}\n${wants[item.want.ordinal]}") { misses.delete(item.id) }
        missed.addView(Flow(this).apply {
            addView(pill(getString(R.string.misses_share, all.size)) { shareMisses() })
            addView(pill(getString(R.string.misses_clear)) { confirm(getString(R.string.misses_clear_ask)) { misses.clear(); refresh() } })
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = missed.dp(8) })
    }

    /** Só sai do celular por aqui, para o aplicativo que a pessoa escolher. */
    private fun shareMisses() {
        if (dialog?.isShowing == true) return
        dialog = ask(R.string.misses_share_title, getString(R.string.misses_share_ask), R.string.proceed, R.string.cancel) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Misses.export(misses.all()))
            startActivity(Intent.createChooser(send, null))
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
