package ai.aquila.celular

import android.app.AlertDialog
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import java.time.LocalDateTime

/** O que a pessoa pede para lembrar: guardar, responder, usar e esquecer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h892dp-420dpi")
class MemoryTest {
    private val app = RuntimeEnvironment.getApplication()
    private val now = LocalDateTime.of(2027, 1, 2, 10, 0)
    private lateinit var brain: Brain

    @Before fun setUp() { Session.reset(1); brain = Brain(app, Prefs(app), Reminders(app)) }

    private fun say(text: String) = brain.answer(text, now)
    private fun told() = Notes(app).all().map { it.text }
    private fun notes(vararg text: String) = text.mapIndexed { i, t -> Note(t, now, i + 1L) }

    @Test fun keepsOnlyWhatIsAskedFor() {
        val keep = mapOf(
            "lembra que eu não como carne" to "eu não como carne",
            "Aquila, lembra que minha filha se chama Ana" to "minha filha se chama Ana",
            "guarda que eu sou alérgico a camarão" to "eu sou alérgico a camarão",
            "anota aí: sou diabético" to "sou diabético",
            "não esquece que eu moro em Recife" to "eu moro em Recife",
            "lembre-se de que meu time é o Bahia" to "meu time é o Bahia",
            "lembra que o aniversário da minha mãe é dia 10 de maio" to "o aniversário da minha mãe é dia 10 de maio",
            "lembra que eu trabalho às segundas" to "eu trabalho às segundas",
            "guarda isso: meu sapato é 42" to "meu sapato é 42",
            "lembra que o passaporte está na gaveta do quarto" to "o passaporte está na gaveta do quarto",
            "lembra que eu tenho 30 anos" to "eu tenho 30 anos",
            "remember that I don't eat meat" to "I don't eat meat",
        )
        for ((said, text) in keep) assertEquals(said, Command.Remember(text), CommandParser(now).parse(said))
        val other = listOf(
            "lembra que eu tenho dentista amanhã às 9", "me lembra que eu tenho que pagar a conta", "lembra que preciso comprar pão", "lembra que tenho consulta",
            "lembra que dia é hoje?", "você lembra que eu não como carne?", "me lembra de beber água às 15h", "anota aí: comprar leite", "anota para eu comprar ração",
            "não esquece de me lembrar da consulta amanhã às 14h", "eu não como carne", "minha filha se chama Ana", "guarda meu lugar", "lembra que tomo remédio às 8", "lembrete", "lembra que hoje eu não vou",
            "lembra que eu estou com dor no peito", "lembra que eu quero morrer",
        )
        for (said in other) assertFalse(said, CommandParser(now).parse(said) is Command.Remember)
        assertEquals(Command.Greet(Courtesy.URGENT), CommandParser(now).parse("estou com dor no peito"))
        assertEquals(Command.Greet(Courtesy.CRISIS), CommandParser(now).parse("lembra que eu quero morrer"))
    }

    @Test fun newPhrases() {
        val lines = javaClass.getResource("/memoria.txt")!!.readText().lines().filter { '|' in it && !it.startsWith("#") }.map { it.split('|') }
        val wrong = lines.filter { (said, want) -> (CommandParser(now).parse(said) is Command.Remember) != (want == "G") }.map { it[0] }
        assertTrue("${wrong.size} de ${lines.size}: $wrong", wrong.isEmpty())
    }

    @Test fun answersFromMemory() {
        val all = notes("eu não como carne", "minha filha se chama Ana", "o aniversário da minha mãe é dia 10 de maio", "eu moro em Recife", "minha comida favorita é lasanha",
            "o passaporte está na gaveta do quarto", "meu filho se chama Davi", "eu trabalho há 5 anos na padaria", "gosto do Djavan", "meu sapato é 42", "eu acordo às 6")
        val asks = mapOf(
            "qual o nome da minha filha?" to 2, "como se chama minha filha?" to 2, "como chama o meu filho?" to 7, "quando é o aniversário da minha mãe?" to 3, "onde eu moro?" to 4, "o que eu não como?" to 1,
            "qual é a minha comida preferida?" to 5, "onde está o passaporte?" to 6, "onde eu deixei o passaporte" to 6, "quem é a Ana?" to 2, "você lembra que eu não como carne?" to 1,
            "qual é o nome do meu filho" to 7, "qual o número do meu sapato" to 0, "que horas eu acordo?" to 11,
            // continuam sendo pesquisa ou outra coisa
            "quem é Djavan?" to 0, "quando é meu aniversário?" to 0, "como tirar mancha da minha camisa?" to 0, "quantos anos eu tenho?" to 0, "onde fica Recife?" to 0,
            "qual a capital da França?" to 0, "qual o nome da minha mãe?" to 0, "o que eu como quando estou gripado?" to 0, "quem descobriu o Brasil?" to 0, "onde está a Torre Eiffel?" to 0,
            "por que minha filha chora?" to 0, "gosto de música" to 0, "qual a carne mais macia?" to 0, "o que é carne de sol?" to 0,
        )
        val wrong = asks.mapNotNull { (q, id) -> Memory.recall(q, all).map { it.id.toInt() }.let { got -> if (got == listOf(id).filter { it > 0 }) null else "$q: esperava $id, veio $got" } }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        assertTrue(Memory.recall("qual o nome da minha filha?", emptyList()).isEmpty())
    }

    @Test fun answersWithOtherWords() {
        val all = notes("eu torço para o Bahia", "eu trabalho como professor", "eu moro em Recife", "a chave reserva está com a vizinha", "meu carro é um Gol prata", "minha irmã trabalha no banco")
        for ((q, id) in listOf("para que time eu torço?" to 1, "qual é o meu time?" to 1, "com o que eu trabalho?" to 2, "qual é a minha profissão?" to 2, "em que cidade eu moro?" to 3, "onde está a chave reserva?" to 4,
            "qual é o meu carro?" to 5, "onde minha irmã trabalha?" to 6, "qual o melhor time do mundo?" to 0, "qual a melhor cidade para eu visitar?" to 0, "quem é o professor Girafales?" to 0, "qual o salário de um professor?" to 0))
            assertEquals(q, listOf(id).filter { it > 0 }, Memory.recall(q, all).map { it.id.toInt() })
    }

    @Test fun talksAboutWhatItKeeps() {
        for (q in listOf("quando é meu aniversário?", "qual o nome da minha mãe?", "onde eu moro?", "como se chama minha filha?", "qual é a minha cor favorita?")) assertTrue(q, "ainda não me contou" in say(q).text)
        for (q in listOf("quando é o aniversário do Brasil?", "qual o nome da mãe de Jesus?", "como se chama a capital do Peru?", "qual é a cor favorita da rainha?")) assertFalse(q, "ainda não me contou" in say(q).text)
        assertEquals("Guardei: \"eu não como carne\".", say("lembra que eu não como carne").text)
        assertTrue("lembrete" in say("lembra que meu aniversário é 3 de março").text)
        assertEquals("Você me contou: \"eu não como carne\".", say("o que eu não como?").text)
        assertTrue("Atualizei" in say("lembra que meu aniversário é 4 de março").text)
        assertEquals(listOf("meu aniversário é 4 de março", "eu não como carne"), told())
        val list = say("o que você sabe sobre mim?").text
        assertTrue(list, "• eu não como carne" in list && "menu" in list)
        assertTrue("senha não", "prefiro não" in say("lembra que minha senha é 1234").text)
        assertEquals("Esqueci: \"eu não como carne\".", say("esquece que eu não como carne").text)
        assertTrue("Não tenho" in say("esquece que eu gosto de jiló").text)
        say("lembra que eu moro em Olinda")
        assertEquals("Esqueci: \"eu moro em Olinda\".", say("esquece isso").text)
        assertEquals(listOf("meu aniversário é 4 de março"), told())
        assertTrue("não virou lembrete", Reminders(app).all().isEmpty())
        say("me lembra de pagar a conta amanhã às 9")
        assertEquals(1, Reminders(app).all().size)
    }

    @Test fun usesWhatItKeeps() {
        say("lembra que minha filha se chama ana clara"); say("lembra que eu sou alérgico a camarão"); say("lembra que eu não como carne"); say("lembra que eu moro em Recife")
        val first = say("minha filha passou na prova").question!!
        assertTrue(first.ready!!, "filha Ana Clara" in first.ready!! || "filha" !in first.ready!!)
        assertNull(first.aside)
        assertEquals("Cuidado: você me contou que \"eu sou alérgico a camarão\".", say("vou comer camarão hoje").question!!.aside)
        val menu = say("receita de jantar").question!!.aside!!
        assertTrue(menu, "camarão" in menu && "carne" in menu)
        assertNull(say("quem inventou o telefone?").question!!.aside)
        assertEquals("Recife", say("vai chover amanhã?").question!!.city)
        Prefs(app).city = "Recife"
        say("lembra que eu moro em Olinda")
        assertEquals("mudou de cidade", "Olinda", say("vai chover amanhã?").question!!.city)
        assertEquals("Natal", say("vai chover amanhã em Natal?").question!!.city)
        assertEquals("dois nomes: não arrisca", "Que bom para sua filha!", Memory.named("Que bom para sua filha!", "sua filha", notes("minha filha se chama Ana", "minha filha se chama Bia")))
        assertEquals("Que bom para sua filha Ana!", Memory.named("Que bom para sua filha!", "sua filha", notes("o nome da minha filha é Ana")))
    }

    @Test fun menuShowsAndDeletes() {
        Notes(app).add("eu não como carne", now); Notes(app).add("gosto de praia", now)
        val menu = Robolectric.buildActivity(MenuActivity::class.java).setup().get()
        fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
        fun button(text: String) = views(menu.findViewById(android.R.id.content)).first { (it as? TextView)?.text?.toString() == text || it.contentDescription == text }
        button("${app.getString(R.string.delete)}: gosto de praia").performClick()
        assertEquals(listOf("eu não como carne"), told())
        button(app.getString(R.string.notes_clear)).performClick()
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(told().isEmpty())
    }

    @Test fun eachPersonHasTheirOwn() {
        val ana = Profiles(app).create("Ana", null); val bia = Profiles(app).create("Bia", null)
        Session.enter(app, ana); Notes(app).add("sou a Ana", now)
        Session.enter(app, bia); assertTrue(Notes(app).all().isEmpty())
        Session.enter(app, ana); assertEquals(1, Notes(app).all().size)
    }
}
