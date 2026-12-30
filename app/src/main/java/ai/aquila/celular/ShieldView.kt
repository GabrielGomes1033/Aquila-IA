package ai.aquila.celular

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class Guard { READY, CHECKING, GRANTED, DENIED }

/** O escudo da tela de entrada: um triângulo cujo contorno se acende a cada número do PIN. Desenhado em 320 x 320. */
class ShieldView(context: Context) : View(context) {
    var guard = Guard.READY
        set(value) { field = value; since = SystemClock.uptimeMillis(); invalidate() }
    /** Números digitados: cada um acende uma parte igual do contorno. */
    var lit = 0
        set(value) { field = value; invalidate() }

    private var since = 0L
    private val logo = BitmapFactory.decodeResource(resources, R.drawable.logo_branco)
    // o centro do triângulo do logotipo fica no centro do escudo
    private val logoBox = RectF(115f, 115f, 205f, 182f)
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val light = context.getColor(R.color.light)
    private val gold = context.getColor(R.color.gold)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outer = corners(122f)
    private val edge = path(outer)
    private val measure = PathMeasure(edge, true)
    private val done = Path()
    private val inner = path(corners(107f))
    private val ring = RectF(10f, 10f, 310f, 310f)

    private fun corners(radius: Float) = List(3) { i ->
        val a = -PI / 2 + i * 2 * PI / 3
        (160 + radius * cos(a)).toFloat() to (160 + radius * sin(a)).toFloat()
    }

    private fun path(points: List<Pair<Float, Float>>) = Path().apply {
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
        close()
    }

    override fun onDraw(canvas: Canvas) {
        val moving = ValueAnimator.areAnimatorsEnabled()
        val t = if (moving) SystemClock.uptimeMillis() / 1000f else 0f
        val fast = guard == Guard.CHECKING
        val color = when (guard) { Guard.GRANTED -> context.getColor(R.color.ok); Guard.DENIED -> context.getColor(R.color.alert); else -> light }
        val side = min(width, height)
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(side / 320f, side / 320f)
        // senha errada: o escudo treme
        val shake = (SystemClock.uptimeMillis() - since) / 400f
        if (guard == Guard.DENIED && moving && shake < 1) canvas.translate(8 * (1 - shake) * sin(shake * 30), 0f)

        // anel graduado
        for (i in 0 until 60) {
            canvas.save()
            canvas.rotate(i * 6f + t * 4, 160f, 160f)
            line.color = color; line.strokeWidth = 1.5f; line.alpha = if (i % 5 == 0) 200 else 80
            canvas.drawLine(160f, 6f, 160f, if (i % 5 == 0) 17f else 12f, line)
            canvas.restore()
        }
        // arcos que procuram
        line.strokeWidth = 3f; line.alpha = 220
        val turn = t * if (fast) 260 else 36
        ring.set(26f, 26f, 294f, 294f)
        canvas.drawArc(ring, turn, 62f, false, line)
        canvas.drawArc(ring, turn + 180, 62f, false, line)
        line.color = gold; line.alpha = 200
        ring.set(33f, 33f, 287f, 287f)
        canvas.drawArc(ring, -turn * 1.4f, 26f, false, line)

        fill.color = context.getColor(R.color.primary); fill.alpha = 70
        canvas.drawPath(inner, fill)
        line.color = color; line.strokeWidth = 1.5f; line.alpha = 120
        canvas.drawPath(inner, line)
        line.strokeWidth = 3f; line.alpha = if (guard == Guard.DENIED) 255 else 90
        canvas.drawPath(edge, line)
        val share = if (guard == Guard.GRANTED) 1f else lit.toFloat() / Profiles.PIN
        if (share > 0) {
            done.rewind()
            measure.getSegment(0f, measure.length * share, done, true)
            line.color = if (guard == Guard.READY) gold else color
            line.alpha = 255; line.strokeWidth = 6f
            canvas.drawPath(done, line)
        }
        outer.forEachIndexed { i, (x, y) ->
            // o vértice acende quando a linha chega nele
            fill.color = if (guard == Guard.READY && share > 0 && i / 3f <= share) gold else color; fill.alpha = 255
            canvas.drawCircle(x, y, 5f, fill)
        }
        canvas.drawBitmap(logo, null, logoBox, image)
        // linha de leitura
        if (moving && (fast || guard == Guard.READY)) {
            val y = 140 + 62 * sin(t * if (fast) 7f else 1.6f)
            val half = (y - 53) * 0.577f // largura do triângulo de dentro nesta altura
            line.color = color; line.strokeWidth = 1.5f; line.alpha = if (fast) 230 else 90
            canvas.drawLine(160 - half, y, 160 + half, y, line)
        }
        if (moving) postInvalidateOnAnimation()
    }
}

/** Fundo com códigos que mudam. É só enfeite: nada ali é dado de verdade. */
class CipherBackground(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = dp(13).toFloat(); color = context.getColor(R.color.light) }
    private val step = dp(22)
    private var cells = CharArray(0)
    private var shades = IntArray(0)
    private var columns = 0
    private var next = 0L

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        columns = w / step + 1
        val size = columns * (h / step + 2)
        cells = CharArray(size) { HEX.random() }
        shades = IntArray(size) { Random.nextInt(8, 34) }
    }

    override fun onDraw(canvas: Canvas) {
        if (cells.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        val moving = ValueAnimator.areAnimatorsEnabled()
        if (moving && now >= next) {
            next = now + 120
            repeat(cells.size / 30 + 1) { Random.nextInt(cells.size).let { i -> cells[i] = HEX.random(); shades[i] = Random.nextInt(8, 60) } }
        }
        for (i in cells.indices) {
            paint.alpha = shades[i]
            canvas.drawText(cells, i, 1, (i % columns * step).toFloat(), ((i / columns + 1) * step).toFloat(), paint)
        }
        if (moving) postInvalidateDelayed(120)
    }

    private companion object { const val HEX = "0123456789ABCDEF" }
}

/** Mostra o texto como se estivesse sendo decifrado. O leitor de tela recebe só o resultado. */
fun TextView.decipher(result: String) {
    contentDescription = result
    if (!ValueAnimator.areAnimatorsEnabled()) { text = result; return }
    tag = result
    fun frame(done: Int) {
        if (tag != result) return // já há outro texto
        text = result.mapIndexed { i, c -> if (i < done || !c.isLetterOrDigit()) c else "0123456789ABCDEF#%&".random() }.joinToString("")
        if (done < result.length) postDelayed({ frame(done + 1 + result.length / 18) }, 28)
    }
    frame(0)
}
