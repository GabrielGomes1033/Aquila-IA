package ai.aquila.celular

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

enum class Mode { IDLE, LISTENING, BUSY, SPEAKING }

/** O mesmo núcleo do aplicativo do PC, desenhado em uma grade de 320 x 320. */
class NucleusView(context: Context) : View(context) {
    var mode = Mode.IDLE
        set(value) { field = value; invalidate() }

    private val logo = BitmapFactory.decodeResource(resources, R.drawable.logo_branco)
    private val logoBox = RectF(95f, 119f, 225f, 216f)
    private val triangle = Path().apply { moveTo(160f, 48f); lineTo(260f, 220f); lineTo(60f, 220f); close() }
    private val light = context.getColor(R.color.light)
    private val fill = paint(context.getColor(R.color.primary), 0.38f, Paint.Style.FILL)
    private val edge = paint(light, 1f).apply { strokeJoin = Paint.Join.ROUND }
    private val halo = paint(light, 0.45f, width = 2f).apply { pathEffect = DashPathEffect(floatArrayOf(1f, 14f), 0f) }
    private val forward = paint(light, 1f).apply { pathEffect = DashPathEffect(floatArrayOf(70f, 210.6f), 0f) }
    private val backward = paint(light, 0.35f).apply { pathEffect = DashPathEffect(floatArrayOf(30f, 110.4f), 0f) }
    private val gold = paint(context.getColor(R.color.gold), 1f, Paint.Style.FILL)
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun paint(color: Int, alpha: Float, style: Paint.Style = Paint.Style.STROKE, width: Float = 3f) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = (alpha * 255).toInt()
            this.style = style
            strokeWidth = width
            strokeCap = Paint.Cap.ROUND
        }

    override fun onDraw(canvas: Canvas) {
        val moving = ValueAnimator.areAnimatorsEnabled()
        val t = if (moving) SystemClock.uptimeMillis() / 1000.0 else 0.0
        val busy = mode == Mode.BUSY
        fun turn(period: Double) = (t % period / period * 360).toFloat()
        fun breathe(period: Double) = 1f + 0.03f * (1 - sin(t / period * 2 * PI + PI / 2)).toFloat()

        val side = min(width, height)
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(side / 320f, side / 320f)
        scaled(canvas, if (mode == Mode.SPEAKING) breathe(0.9) else 1f) { drawCircle(160f, 160f, 150f, halo) }
        rotated(canvas, turn(if (busy) 3.0 else 24.0)) { drawCircle(160f, 160f, 134f, forward) }
        rotated(canvas, -turn(if (busy) 2.2 else 18.0)) { drawCircle(160f, 160f, 134f, backward) }
        scaled(canvas, if (mode == Mode.LISTENING) breathe(1.2) else 1f) { drawPath(triangle, fill); drawPath(triangle, edge) }
        canvas.drawBitmap(logo, null, logoBox, image)
        rotated(canvas, turn(if (busy) 2.0 else 12.0)) { drawCircle(160f, 10f, 6f, gold) }
        if (moving) postInvalidateOnAnimation()
    }

    private inline fun rotated(canvas: Canvas, degrees: Float, draw: Canvas.() -> Unit) {
        canvas.save(); canvas.rotate(degrees, 160f, 160f); canvas.draw(); canvas.restore()
    }

    private inline fun scaled(canvas: Canvas, scale: Float, draw: Canvas.() -> Unit) {
        canvas.save(); canvas.scale(scale, scale, 160f, 160f); canvas.draw(); canvas.restore()
    }
}
