package ai.aquila.celular

import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDateTime

/** O que a edição da Play Store promete. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h892dp-420dpi")
class StoreTest {
    private val app = RuntimeEnvironment.getApplication()

    init { Session.reset(1) }
    private val now = LocalDateTime.of(2026, 12, 30, 10, 0)
    private val urls = mutableListOf<String>()
    private var online = true
    private val http = Http { url, bearer, json ->
        urls += url
        assertNull(bearer); assertNull(json)
        if (!online) throw IOException()
        HttpResult(200, JSONObject().put("query", JSONObject().put("pages", JSONArray().put(JSONObject()
            .put("title", "França").put("fullurl", "https://pt.wikipedia.org/wiki/França").put("extract", "A capital é Paris.").put("index", 1)))).toString())
    }

    private class Phone(override val hasModel: Boolean, override val hasWiki: Boolean = false) : Offline {
        val prompts = mutableListOf<String>()
        override val wikiDate = "2026-05"
        override fun search(title: String, words: String) = listOf(Document(Source("Baixada", "https://b.example"), "Texto baixado."))
        override fun generate(system: String, user: String, limit: Int): String { prompts += "$system $user"; return if (limit == 40) "França" else "Paris.\nFONTES: 1" }
    }

    private fun ask(phone: Offline, local: Boolean = false) = Answers(app, { "chave" }, http, phone, { local }).ask(Question("capital da França"), Lang.PT, now)

    @Test fun modelReadsOnlineWikipediaOnly() {
        val phone = Phone(true)
        val answer = ask(phone)
        assertEquals("Paris.", answer.text)
        assertEquals("https://pt.wikipedia.org/wiki/França", answer.sources.single().url)
        assertTrue("IA" in answer.note!!)
        assertEquals("capital da França", answer.about)
        assertTrue("A capital é Paris." in phone.prompts.last() && "Recuse" in phone.prompts.last())
        assertTrue(urls.toString(), urls.all { it.startsWith("https://pt.wikipedia.org/") })
    }

    @Test fun worksWithoutModelAndWithoutInternet() {
        val excerpt = ask(Phone(false))
        assertEquals("A capital é Paris.", excerpt.text)
        assertNull("trecho não é IA", excerpt.about)
        online = false
        assertTrue("menu" in ask(Phone(false)).text)
        assertEquals("Baixada", ask(Phone(true, true)).sources.single().title)
    }

    @Test fun localOnlySendsNothing() {
        ask(Phone(true, true), local = true)
        assertTrue(urls.isEmpty())
    }

    @Test fun reportGoesToTheForm() {
        var sent = ""
        val web = object : Http {
            override fun send(url: String, bearer: String?, json: String?) = throw IOException()
            override fun post(url: String, form: String): HttpResult { sent = "$url?$form"; return HttpResult(200, "") }
        }
        assertTrue(Report(web, "https://f.example", listOf("a", "b", "c")).send("Sexual", "p?", "r&r"))
        assertEquals("https://f.example?a=Sexual&b=p%3F&c=r%26r", sent)
        assertFalse(Report(Http { _, _, _ -> throw IOException() }, "https://f.example", listOf("a", "b", "c")).send("x", "y", "z"))
    }

    @Test fun permissionsAndMenu() {
        val wanted = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!.toSet()
        assertFalse("android.permission.USE_EXACT_ALARM" in wanted)
        assertTrue("android.permission.SCHEDULE_EXACT_ALARM" in wanted)
        val texts = views(Robolectric.buildActivity(MenuActivity::class.java).setup().get().findViewById(android.R.id.content)).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(texts.none { "Groq" in it || "Tavily" in it })
        assertTrue("Política de privacidade" in texts && "Código-fonte" in texts)
    }

    private fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
}
