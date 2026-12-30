package ai.aquila.celular

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ScrollView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime

/** Gera as imagens da ficha da Play Store em build/loja, com as telas de verdade. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "pt-rBR-w360dp-h640dp-xxhdpi")
class StoreImages {
    private val app = RuntimeEnvironment.getApplication()

    init { Session.reset(1) }

    @Test fun screens() {
        Prefs(app).learn = true
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get().findViewById<ViewGroup>(android.R.id.content)
        save(main, "tela-1-inicio")
        for (text in listOf("me lembra de pagar a conta amanhã às 9", "quais são meus lembretes?")) {
            views(main).filterIsInstance<EditText>().first().setText(text)
            views(main).first { it.contentDescription == "Enviar" }.performClick()
        }
        save(main, "tela-2-lembretes")
        listOf(1L, 2L, 3L).forEach { Habits(app).record(Habit(HabitKind.MUSIC, "Samba", "toca samba"), LocalDateTime.now().minusDays(it)) }
        val menu = Robolectric.buildActivity(MenuActivity::class.java).setup().get().findViewById<ViewGroup>(android.R.id.content)
        save(menu, "tela-3-menu")
        val scroll = views(menu).filterIsInstance<ScrollView>().first()
        scroll.scrollTo(0, scroll.getChildAt(0).height)
        save(menu, "tela-4-seus-dados")
    }

    @Test fun art() {
        val logo = app.getDrawable(R.drawable.ic_launcher_foreground)!!
        val icon = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        Canvas(icon).apply {
            drawColor(app.getColor(R.color.icon_bg))
            // o desenho do ícone tem uma margem que o Android corta
            logo.setBounds(-128, -128, 640, 640); logo.draw(this)
        }
        write(icon, "icone-512")
        val banner = Bitmap.createBitmap(1024, 500, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(banner)
        canvas.apply {
            drawPaint(Paint().apply { shader = RadialGradient(270f, 250f, 620f, app.getColor(R.color.glow), app.getColor(R.color.bg), Shader.TileMode.CLAMP) })
            app.getDrawable(R.drawable.logo_branco)!!.apply {
                val w = 300; val h = w * intrinsicHeight / intrinsicWidth
                setBounds(120, 250 - h / 2, 120 + w, 250 + h / 2); draw(canvas)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 92f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
            drawText("AQUILA", 490f, 260f, paint)
            drawText("Assistente no seu celular", 494f, 316f, paint.apply { textSize = 36f; color = app.getColor(R.color.muted); typeface = Typeface.DEFAULT })
        }
        write(banner, "destaque-1024x500")
    }

    private fun save(view: View, name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        write(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }, name)
    }

    private fun write(image: Bitmap, name: String) =
        File("build/loja/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
}
