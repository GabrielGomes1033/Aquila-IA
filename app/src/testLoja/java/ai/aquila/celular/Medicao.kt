package ai.aquila.celular

import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Mede as respostas sem o modelo, com a Wikipédia real. Não roda com os outros testes: só quando a variável AQUILA_MEDIR
 * traz uma pasta, onde ficam as páginas já lidas e o resultado.txt. Uso: scripts/medir.sh
 * "tem": o texto traz a resposta esperada. "avisa": diz que não achou. "ERRA": mostra outra coisa como se fosse a resposta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Medicao {
    private fun web(dir: File) = Http { url, _, _ ->
        val file = File(dir, MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) } + ".json")
        var tries = 0
        while (!file.exists() && tries++ < 5) {
            Thread.sleep(2000) // a Wikipédia recusa pedidos muito seguidos
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "offline-assistant-test/1.0")
            if (c.responseCode == 200) {
                val body = c.inputStream.bufferedReader().readText()
                // resposta com erro nunca é guardada
                if (body.startsWith("{\"error\"") || "too-busy" in body) Thread.sleep(15_000) else file.writeText(body)
            } else Thread.sleep((c.getHeaderField("Retry-After")?.toLongOrNull() ?: 20L).coerceIn(5, 90) * 1000)
        }
        if (file.exists()) HttpResult(200, file.readText()) else HttpResult(429, "")
    }

    private val none = object : Offline {
        override val hasWiki = false; override val hasModel = false; override val wikiDate = ""
        override fun search(title: String, words: String) = emptyList<Document>()
        override fun generate(system: String, user: String, limit: Int): String? = null
    }

    @Test fun medir() {
        val path = System.getenv("AQUILA_MEDIR")
        assumeNotNull(path)
        val dir = File(path!!).apply { mkdirs() }
        val answers = Answers(RuntimeEnvironment.getApplication(), { null }, web(dir), none, services = false, keep = { false })
        val report = File(dir, "resultado.txt").printWriter()
        val total = linkedMapOf<String, IntArray>()
        var group = ""
        report.use { out ->
            for (line in javaClass.getResource("/perguntas.txt")!!.readText().lines().filter { it.isNotBlank() }) {
                if (line.startsWith("# ---")) { group = line.removePrefix("# ---").trim(); out.println("== $group") }
                if (line.startsWith("#")) continue
                val (question, wanted) = line.split("|", limit = 2)
                val a = answers.ask(Question(question), Lang.PT)
                val kind = when {
                    "ocupada" in a.text -> 3
                    Regex(wanted, RegexOption.IGNORE_CASE).containsMatchIn(a.text) -> 0
                    a.text.startsWith("Não encontrei") -> 1
                    else -> 2
                }
                total.getOrPut(group) { IntArray(4) }[kind]++
                out.println("${listOf("tem  ", "avisa", "ERRA ", "ocupada")[kind]} $question => [${a.sources.firstOrNull()?.title}] ${a.text.replace("\n", " ").take(200)}")
                out.flush()
            }
            for ((name, n) in total) out.println("TOTAL tem ${n[0]}, avisa ${n[1]}, erra ${n[2]}, sem resposta da Wikipédia ${n[3]} | $name")
        }
    }
}
