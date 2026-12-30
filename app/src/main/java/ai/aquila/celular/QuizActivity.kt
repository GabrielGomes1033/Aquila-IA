package ai.aquila.celular

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView

/** A AQUILA pergunta como a pessoa gosta de conversar e mostra o resultado antes de valer. */
class QuizActivity : Activity() {
    private val prefs by lazy { Prefs(this) }
    private val first by lazy { intent.getBooleanExtra(FIRST, false) }
    private val name by lazy { Session.user?.let { Profiles(this).find(it) }?.name }
    private val items by lazy { Quiz.items(name) }
    private val answers = ArrayList<Int>()
    private var locked = false
    private val back = BackStep(this)

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(base.languageConfiguration())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getIntegerArrayList("answers")?.let { answers.addAll(it) }
        show()
    }

    override fun onStart() { super.onStart(); locked = Session.start(this) }
    override fun onStop() { Session.stop(); super.onStop() }
    override fun onResume() { super.onResume(); if (locked) restart() }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putIntegerArrayList("answers", answers)
    }

    // até o Android 15 o Voltar chega por aqui
    @Deprecated("Deprecated in Java")
    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    override fun onBackPressed() { back.action?.invoke() ?: super.onBackPressed() }

    private fun previous() { answers.removeAt(answers.lastIndex); show() }

    private fun show() {
        back.action = if (answers.isEmpty()) null else ::previous
        val pt = prefs.lang == Lang.PT
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(20))
        }
        fun wide(top: Int = 10) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = content.dp(top) }
        content.addView(NucleusView(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            LinearLayout.LayoutParams(MATCH_PARENT, content.dp(minOf(150, (resources.configuration.screenHeightDp * 0.22f).toInt()))))
        val done = answers.size == items.size
        val title = label(if (done) getString(R.string.quiz_done) else items[answers.size].let { if (pt) it.pt else it.en }, 21f, bold = true).asHeading()
        if (!done) content.addView(label(getString(R.string.quiz_step, answers.size + 1, items.size), 14f, getColor(R.color.light)), wide(12))
        content.addView(title, wide(6))
        if (done) {
            val style = Quiz.result(answers, name)
            val talker = Talker({ style })
            val lang = prefs.lang
            val lines = listOf(
                talker.say(Say.HELLO, lang, if (pt) (if (style.tone == Tone.CASUAL) "E aí" else "Olá") else if (style.tone == Tone.CASUAL) "Hey" else "Hello"),
                talker.say(Say.REMIND, lang, if (pt) "amanhã às 09:00" else "tomorrow at 09:00", if (pt) "Pagar a conta" else "Pay the bill"),
                talker.say(Say.THANKS, lang),
            )
            for (line in lines) content.addView(label(line).apply {
                background = shape(getColor(R.color.bubble), 16)
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = content.dp(10) })
            content.addView(label(getString(R.string.quiz_change), 14f, getColor(R.color.muted)), wide(14))
            content.addView(pill(getString(R.string.quiz_accept)) { prefs.style = style; leave() }, wide(14))
            content.addView(pill(getString(R.string.quiz_redo)) { answers.clear(); show() }, wide())
        } else {
            items[answers.size].options.forEachIndexed { i, option ->
                content.addView(pill(if (pt) option.first else option.second) { answers.add(i); show() }, wide(if (i == 0) 16 else 10))
            }
            if (answers.isNotEmpty()) content.addView(pill(getString(R.string.back)) { previous() }, wide(22))
            content.addView(pill(getString(if (first) R.string.quiz_skip else R.string.cancel)) { leave() }, wide(if (answers.isEmpty()) 22 else 10))
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                colors = intArrayOf(getColor(R.color.glow), getColor(R.color.bg))
                gradientRadius = dp(380).toFloat()
                setGradientCenter(0.5f, 0.2f)
            }
            padForSystemBars()
            addView(content)
        })
        // o leitor de tela lê a pergunta nova
        @Suppress("DEPRECATION")
        if (answers.isNotEmpty()) title.post { title.announceForAccessibility(title.text) }
    }

    private fun leave() {
        prefs.quizOffered = true
        if (first) startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object { const val FIRST = "first" }
}
