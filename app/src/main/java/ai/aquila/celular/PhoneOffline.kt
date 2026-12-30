package ai.aquila.celular

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import org.kiwix.libkiwix.JNIKiwix
import org.kiwix.libzim.Archive
import org.kiwix.libzim.Query
import org.kiwix.libzim.Searcher
import org.kiwix.libzim.SuggestionSearcher
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Wikipédia baixada e modelo local. Usar sempre na mesma linha de trabalho. */
class PhoneOffline(context: Context) : Offline {
    private val context = context.applicationContext
    private val packs = Packs(context)
    private val store = context.getSharedPreferences("offline", Context.MODE_PRIVATE)
    private var engine: Engine? = null
    @Volatile private var talk: Conversation? = null
    @Volatile private var stopped = false
    private var archive: Pair<File, Archive>? = null

    private val wikiPack get() = listOf(Packs.WIKI_FULL, Packs.WIKI_MINI).find(packs::isReady)
    override val hasWiki get() = wikiPack != null
    override val hasModel get() = packs.isReady(Packs.MODEL)
    override val wikiDate get() = wikiPack?.let(packs::date).orEmpty()

    override fun search(title: String, words: String): List<Document> {
        val file = wikiPack?.let(packs::file) ?: return emptyList()
        return try {
            val wiki = open(file)
            val paths = LinkedHashSet<String>()
            val exact = title.trim().replace(' ', '_').replaceFirstChar { it.uppercase() }
            if (exact.isNotEmpty() && wiki.hasEntryByPath(exact)) paths += exact
            else suggest(wiki, title)?.let { paths += it }
            paths += fullText(wiki, words)
            paths.take(2).mapNotNull { read(wiki, it, words) }.distinctBy { it.source.url }
        } catch (e: Exception) {
            Log.w(TAG, "Wikipédia offline falhou", e)
            emptyList()
        }
    }

    private fun open(file: File): Archive {
        archive?.let { if (it.first == file) return it.second }
        JNIKiwix(context)
        return Archive(file.path).also { archive = file to it }
    }

    private fun suggest(wiki: Archive, title: String): String? {
        val items = SuggestionSearcher(wiki).suggest(title).getResults(0, 1)
        return if (items.hasNext()) items.next().path else null
    }

    private fun fullText(wiki: Archive, words: String): List<String> {
        if (!wiki.hasFulltextIndex()) return emptyList()
        val searcher = Searcher(wiki)
        // a busca exige todas as palavras: sem resultado, tira a primeira ("quem inventou telefone")
        var terms = words.split(" ").filterNot { it in QUESTION_WORDS }
        while (terms.isNotEmpty()) {
            val found = searcher.search(Query(terms.joinToString(" "))).getResults(0, 2)
            val paths = buildList { while (found.hasNext()) { add(found.path); found.next() } }
            if (paths.isNotEmpty()) return paths
            terms = terms.drop(1)
        }
        return emptyList()
    }

    private fun read(wiki: Archive, path: String, words: String): Document? {
        if (!wiki.hasEntryByPath(path)) return null
        val item = wiki.getEntryByPath(path).getItem(true)
        if (!item.mimetype.startsWith("text/html")) return null
        val text = Article.passages(Article.read(String(item.data.data)), words)
        if (text.isEmpty()) return null
        return Document(Source("Wikipédia: ${item.title}", "https://pt.wikipedia.org/wiki/" + Uri.encode(item.path, "/()_,:")), text)
    }

    override fun generate(system: String, user: String, limit: Int): String? {
        val file = packs.file(Packs.MODEL) ?: return null
        // mais que isto não cabe no modelo, e ele falharia
        val user = user.take(MAX_INPUT)
        val started = System.nanoTime()
        stopped = false
        return try {
            run(file, system, user, limit)
        } catch (e: Exception) {
            // parar no meio não é defeito da placa gráfica
            if (stopped) return null
            Log.w(TAG, "modelo falhou", e)
            release()
            val state = store.getString(GPU, null)
            val fails = store.getInt(FAILS, 0) + 1
            if (state == "no") null
            else try { // se a placa gráfica não serviu, tenta só com o processador
                store.edit().putString(GPU, afterFailure(state, fails)).putInt(FAILS, fails).commit()
                run(file, system, user, limit)
            } catch (e: Exception) {
                if (stopped) return null
                Log.w(TAG, "modelo falhou no processador", e)
                release()
                null
            }
        }.also { Log.i(TAG, "modelo: ${(System.nanoTime() - started) / 1_000_000} ms, gpu=${store.getString(GPU, null)}, saída=${it?.length}") }
    }

    private fun run(file: File, system: String, user: String, limit: Int): String {
        val engine = engine ?: load(file)
        val config = ConversationConfig(
            systemInstruction = Contents.of(system),
            samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.3),
            maxOutputToken = limit,
            thinkingConfig = ThinkingConfig(enableThinking = false, thinkingTokenBudget = 0),
        )
        return engine.createConversation(config).use { talk ->
            val watchdog = timer.schedule({ cancel() }, 90, TimeUnit.SECONDS)
            this.talk = talk
            try { if (stopped) "" else talk.sendMessage(user).toString() } finally { this.talk = null; watchdog.cancel(false) }
        }.also {
            if (store.getString(GPU, null) == "trying") store.edit().putString(GPU, "ok").commit()
            if (store.getInt(FAILS, 0) > 0) store.edit().remove(FAILS).apply()
        }
    }

    private fun load(file: File): Engine {
        // se o aplicativo caiu testando a placa gráfica, não tenta de novo
        if (store.getString(GPU, null) == "trying") store.edit().putString(GPU, "no").commit()
        val gpu = store.getString(GPU, null) != "no"
        if (gpu && store.getString(GPU, null) == null) store.edit().putString(GPU, "trying").commit()
        return Engine(EngineConfig(modelPath = file.path, backend = if (gpu) Backend.GPU() else Backend.CPU(), maxNumTokens = 4096, cacheDir = context.cacheDir.path))
            .also { it.initialize(); engine = it }
    }

    override fun cancel() {
        stopped = true
        try { talk?.cancelProcess() } catch (e: Exception) { Log.w(TAG, "ao parar o modelo", e) }
    }

    /** Devolve a memória do modelo, mais de 1 GB. */
    fun release() {
        try { engine?.close() } catch (e: Exception) { Log.w(TAG, "ao fechar o modelo", e) }
        engine = null
    }

    companion object {
        /** Uma placa gráfica que já funcionou só é deixada de lado depois de três falhas seguidas. */
        fun afterFailure(state: String?, fails: Int) = if (state == "ok" && fails < 3) "ok" else "no"

        private const val TAG = "AquilaOffline"
        private const val GPU = "gpu"
        private const val FAILS = "gpu_fails"
        private const val MAX_INPUT = 8000
        private val QUESTION_WORDS = setOf("quem", "quando", "onde", "como", "quanto", "quantos", "quantas", "porque", "who", "when", "where", "how", "why", "many")
        private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it).apply { isDaemon = true } }
    }
}
