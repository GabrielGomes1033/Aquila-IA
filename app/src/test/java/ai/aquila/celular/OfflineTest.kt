package ai.aquila.celular

import android.app.Application
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineTest {
    private lateinit var app: Application
    private val now = LocalDateTime.of(2026, 12, 29, 10, 0)
    private var requests = 0
    private val noInternet = Http { _, _, _ -> requests++; throw IOException() }

    private class Fake(override var hasWiki: Boolean = true, override var hasModel: Boolean = true) : Offline {
        override val wikiDate = "2026-05"
        var title = "França"
        var reply: String? = "Paris.\nFONTES: 1"
        val searched = mutableListOf<String>()
        val prompts = mutableListOf<String>()
        override fun search(title: String, words: String): List<Document> {
            searched += title
            return listOf(Document(Source("Wikipédia: França", "https://pt.wikipedia.org/wiki/França"), "A França é um país. A capital é Paris."))
        }
        override fun generate(system: String, user: String, limit: Int): String? {
            prompts += user
            return if (limit < 100) title else reply
        }
    }
    private val phone = Fake()

    @Before fun setUp() { app = RuntimeEnvironment.getApplication(); Session.reset(1) }

    private fun ask(text: String, localOnly: Boolean = false, city: String? = null) =
        Answers(app, { "chave" }, noInternet, phone, { localOnly }).ask(Question(text, city = city), Lang.PT, now)

    @Test fun usesWikiAndModelWithoutInternet() {
        val answer = ask("capital da França")
        assertEquals("Paris.", answer.text)
        assertEquals(1, answer.sources.size)
        assertTrue("internet" in answer.note!! && "05/2026" in answer.note!!)
        assertTrue("não salva resposta offline", SavedAnswers(app).all().isEmpty())
    }

    @Test fun localOnlyNeverTouchesTheNetwork() {
        assertEquals("Paris.", ask("capital da França", localOnly = true).text)
        assertTrue("internet" in ask("vai chover?", localOnly = true, city = "Curitiba").text)
        assertEquals(0, requests)
    }

    @Test fun degradesPieceByPiece() {
        phone.hasModel = false
        assertEquals("A França é um país. A capital é Paris.", ask("capital da França").text)
        phone.hasModel = true; phone.reply = null
        assertEquals(1, ask("capital da França").sources.size)
        phone.hasWiki = false; phone.reply = "Paris."
        assertTrue("sem fonte" in ask("capital da França").note!!)
        phone.hasModel = false
        assertTrue("menu" in ask("capital da França").text)
    }

    @Test fun smallTalkDoesNotSearch() {
        phone.title = "Nada."
        phone.reply = "Bom dia!"
        val answer = ask("bom dia")
        assertEquals("Bom dia!", answer.text)
        assertNull(answer.note)
        assertTrue(phone.searched.isEmpty())
    }

    @Test fun previousQuestionOnlyGoesWithFollowUps() {
        val answers = Answers(app, { "chave" }, noInternet, phone, { true })
        fun last(text: String): String { answers.ask(Question(text), Lang.PT, now); return phone.prompts.last() }
        last("capital da França")
        assertFalse("anterior" in last("quem escreveu Dom Casmurro"))
        assertTrue("Dom Casmurro" in last("quando ele nasceu"))
        assertTrue("anterior" in last("e onde morreu"))
    }

    @Test fun sourcesOnTheSameLineAreHidden() {
        for (end in listOf(" FONTES: 1", "\nFONTES: 1.", " (Fontes: 1)", "\n**FONTES:** 1\n", " Fonte: 1")) {
            phone.reply = "É Paris.$end"
            val answer = ask("capital da França")
            assertEquals(end, "É Paris.", answer.text)
            assertEquals(end, 1, answer.sources.size)
        }
        for (tagged in listOf("<fontes>1</fontes> É Paris.", "É Paris. <fontes>1</fontes>", "<fontes>1</fontes> É Paris.\nFONTES: 1")) {
            phone.reply = tagged
            val answer = ask("capital da França")
            assertEquals(tagged, "É Paris.", answer.text)
            assertEquals(tagged, 1, answer.sources.size)
        }
        phone.reply = "As fontes: são duas nascentes.\nFONTES: nenhuma"
        assertEquals("As fontes: são duas nascentes.", ask("rio").text)
    }

    @Test fun readsArticle() {
        val html = """<html><head><style>x</style></head><body><h1>França</h1><table class="infobox"><tr><th>Capital</th><td>Paris</td></tr><tr><th>Moeda</th><td>Euro<table><tr><td>EUR</td></tr></table></td></tr></table>
            <p><b>França</b>&nbsp;é um país<sup class="reference"><a>[1]</a></sup> da Europa &amp; do mundo.</p><style>.a{}</style><!-- <p>oculto</p> --><table><tr><td>lixo<table><tr><td>mais</td></tr></table></td></tr></table>
            <h2>População</h2><p>${"Texto longo sem relação. ".repeat(50)}</p><p>A população da França passa de 68 milhões de habitantes.</p></body></html>"""
        val article = Article.read(html)
        assertTrue("Capital Paris" in article.facts)
        assertTrue("França é um país da Europa & do mundo." in article.paragraphs)
        assertFalse(article.paragraphs.any { "lixo" in it || "mais" in it || "oculto" in it })
        val text = Article.passages(article, "populacao franca")
        assertTrue("68 milhões" in text)
        assertTrue(text.length < 1900)
    }

    @Test fun packs() {
        val file = File.createTempFile("aquila", ".bin").apply { writeText("abc"); deleteOnExit() }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Packs.sha256(file))
        val packs = Packs(app)
        assertEquals(PackState.None, packs.state(Packs.MODEL))
        assertFalse(PhoneOffline(app).hasModel)
    }
}
