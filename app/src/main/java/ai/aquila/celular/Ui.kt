package ai.aquila.celular

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

fun View.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun View.shape(color: Int, radius: Int, stroke: Int? = null): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    if (stroke != null) setStroke(dp(1), stroke)
}

fun View.ripple(content: Drawable?, radius: Int): Drawable =
    RippleDrawable(ColorStateList.valueOf(0x3375B5FF), content, shape(Color.WHITE, radius))

fun Activity.label(text: CharSequence, size: Float = 16f, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color)
    if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

fun Activity.roundButton(icon: Int, description: Int, tint: Int, background: Int? = null, onClick: () -> Unit) = ImageButton(this).apply {
    setImageResource(icon)
    contentDescription = getString(description)
    imageTintList = ColorStateList.valueOf(tint)
    this.background = ripple(background?.let { shape(it, 24) }, 24)
    setOnClickListener { onClick() }
}

fun Activity.pill(text: String, onClick: () -> Unit) = Button(this).apply {
    this.text = text
    isAllCaps = false
    textSize = 15f
    minHeight = dp(48)
    setTextColor(Color.WHITE)
    setPadding(dp(18), dp(6), dp(18), dp(6))
    background = ripple(shape(getColor(R.color.bubble), 24, getColor(R.color.line)), 24)
    stateListAnimator = null
    setOnClickListener { onClick() }
}

/** Volta ao começo: a tela principal decide se é preciso entrar. */
fun Activity.restart(screen: Class<out Activity> = MainActivity::class.java) {
    startActivity(Intent(this, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    finish()
}

/** O botão Voltar do Android volta um passo dentro da tela enquanto houver [action]; sem ela, sai da tela. */
class BackStep(private val activity: Activity) {
    private val callback: Any? = if (Build.VERSION.SDK_INT >= 33) OnBackInvokedCallback { action?.invoke() } else null
    private var registered = false
    var action: (() -> Unit)? = null
        set(value) {
            field = value
            if (Build.VERSION.SDK_INT < 33 || registered == (value != null)) return
            registered = value != null
            val dispatcher = activity.onBackInvokedDispatcher
            if (registered) dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback as OnBackInvokedCallback)
            else dispatcher.unregisterOnBackInvokedCallback(callback as OnBackInvokedCallback)
        }
}

/** Os textos seguem o idioma escolhido na AQUILA, não o do celular. */
fun Context.languageConfiguration() = Configuration().apply { setLocale(Brain.locale(Prefs(this@languageConfiguration).lang)) }

fun Context.inAppLanguage(): Context = createConfigurationContext(languageConfiguration())

fun Activity.openLink(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
    }
}

/** O leitor de tela pula de título em título. */
fun TextView.asHeading() = apply { if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }

/** Pergunta com duas saídas. Tocar fora ou voltar vale como não, sem chamar [onNo]. */
fun Activity.ask(title: Int, message: String, yes: Int, no: Int, onNo: () -> Unit = {}, onYes: () -> Unit): AlertDialog =
    AlertDialog.Builder(this).setTitle(title).setMessage(message)
        .setPositiveButton(yes) { _, _ -> onYes() }
        .setNegativeButton(no) { _, _ -> onNo() }
        .show()

/** Botões lado a lado, que passam para a linha de baixo quando não cabem. */
class Flow(context: Context) : ViewGroup(context) {
    private val gap = dp(8)

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        setMeasuredDimension(width, place(width) { _, _, _ -> })
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        place(r - l) { child, x, y -> child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight) }
    }

    /** Percorre os botões e devolve a altura total. */
    private fun place(width: Int, each: (View, Int, Int) -> Unit): Int {
        var x = 0; var y = 0; var line = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + child.measuredWidth > width) { x = 0; y += line + gap; line = 0 }
            each(child, x, y)
            x += child.measuredWidth + gap
            line = maxOf(line, child.measuredHeight)
        }
        return y + line
    }
}

/** Afasta o conteúdo das barras do sistema e do teclado. */
fun View.padForSystemBars() {
    setOnApplyWindowInsetsListener { view, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        }
        insets
    }
}
