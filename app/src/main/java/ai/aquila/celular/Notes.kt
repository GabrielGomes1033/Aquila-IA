package ai.aquila.celular

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.time.LocalDateTime

/** Algo que a pessoa pediu para guardar, com as palavras dela: "eu não como carne". */
class Note(val text: String, val at: LocalDateTime, val id: Long = 0)

/** O que a pessoa contou e pediu para lembrar. Fica só neste celular e não vai para nenhum serviço. */
class Notes(private val context: Context) {
    /** Devolve o que foi substituído, como a cidade antiga depois de uma mudança. */
    fun add(text: String, now: LocalDateTime = LocalDateTime.now()): Note? {
        val said = text.replace(Regex("\\s+"), " ").trim().take(200)
        val key = Memory.key(said)
        val old = all().find { fold(it.text) == fold(said) || key != null && Memory.key(it.text) == key }
        write {
            if (old != null) delete("notes", "id = ?", arrayOf(old.id.toString()))
            insertOrThrow("notes", null, ContentValues().apply { put("text", said); put("at", now.toString()) })
            delete("notes", "id NOT IN (SELECT id FROM notes ORDER BY id DESC LIMIT 300)", null)
        }
        return old?.takeIf { fold(it.text) != fold(said) }
    }

    /** Da mais nova para a mais antiga. */
    fun all(): List<Note> = Database(context).use { helper ->
        helper.readableDatabase.query("notes", arrayOf("text", "at", "id"), null, null, null, null, "id DESC").use { c ->
            buildList { while (c.moveToNext()) add(Note(c.getString(0), LocalDateTime.parse(c.getString(1)), c.getLong(2))) }
        }
    }

    fun delete(id: Long) = write { delete("notes", "id = ?", arrayOf(id.toString())); Unit }

    fun clear() = write { delete("notes", null, null); Unit }

    private fun <T> write(block: SQLiteDatabase.() -> T): T = Database(context).use { it.writableDatabase.block() }
}

/** As regras da memória: o que é para guardar, o que responde a uma pergunta e quando uma lembrança ajuda. Só texto, sem banco. */
object Memory {
    private val SAVE = Regex(
        "^(?:(?:entao|ah|e|olha|voce (?:pode|precisa)|pode|quero que voce|preciso que voce) )*(?:(?:se )?lembr[ae]r?(?:-se)?|nao (?:se )?esque[cs][ae]r?|guard[ae]r?|anot[ae]r?|grav[ae]r?|memoriz[ae]r?|decor[ae]r?|registr[ae]r?|" +
            "aprend[ae]r?|saiba|fi(?:ca|que) sabendo|remember|keep in mind|note)(?: (?:ai|isso|bem|disso|sempre|na (?:sua )?memoria|down))*(?:(?:\\s*[:,])?\\s+(?:de )?(?:que|that)\\s+|\\s*[:,]\\s*(?=(?:(?:eu|meus?|minhas?|sou|tenho|gosto|moro|nao|i|my)\\b)))",
    )
    private val FORGET = Regex("^(?:(?:pode|quero que voce|entao|ah) )*(?:esque[cs][ae]r?|apag(?:a|ue|ar)(?: da memoria)?|forget) (?:que|that)\\s+")
    /** "lembra que dia é hoje" é pergunta */
    private val ASKS = Regex("^(?:dia|horas?|mes|ano|tipo|cor|idade|nome|musica|filme)\\b")
    private val TASK = Regex("^(?:eu |a gente |nos )?(?:tenho (?:que|de)|tem que|temos (?:que|de)|preciso|precisamos|devo|vou|vai|vamos|falta|e (?:para|pra)|era (?:para|pra)|" +
        "ten(?:ho|mos) (?:(?:um|uma|o|a) )?(?:consulta|medico|dentista|reuniao|prova|exame|compromisso|entrevista|aula|festa|viagem|voo)|i (?:have to|need to|must|will)|i'll)\\b")
    private val PASSING = Regex("\\b(?:hoje|amanha|ontem|(?:semana|mes|ano) que vem|agora|today|tomorrow|yesterday|next week)\\b")
    /** Datas e horas que são do fato, e não de um aviso. */
    private val DATED = Regex("\\b(?:aniversario|nasci|nasceu|casei|casamos|casamento|birthday|born)\\b")
    private val ROUTINE = Regex("^(?:eu |i )?(?:nao )?(?:trabalho|acordo|durmo|estudo|treino|almoco|janto|folgo|saio|chego|entro|work|wake up|sleep)\\b")
    private val SECRET = Regex("\\b(?:senhas?|cvv|codigo de seguranca|numero do (?:meu )?cartao|password|pin)\\b")

    /** O que guardar, ou null quando não é um pedido de memória: "lembra que tenho dentista amanhã" é lembrete. */
    fun saying(input: String, now: LocalDateTime): String? {
        if ('?' in input) return null
        val text = input.trim().trimEnd('.', '!', ',', ' ')
        val tail = text.substring((SAVE.find(fold(text)) ?: return null).range.last + 1).trim()
        val f = fold(tail)
        if (f.split(' ').size < 2 || ASKS.containsMatchIn(f) || TASK.containsMatchIn(f) || PASSING.containsMatchIn(f)) return null
        val w = WhenParser(tail, now).parse()
        val dated = w.time != null || w.date != null || w.duration != null || w.interval != null || w.days.isNotEmpty() || w.badDate
        return tail.takeIf { !dated || DATED.containsMatchIn(f) || w.date == null && ROUTINE.containsMatchIn(f) }
    }

    fun isSecret(text: String) = SECRET.containsMatchIn(fold(text))

    fun hasDate(text: String) = DATED.containsMatchIn(fold(text))

    /** "esquece que eu não como carne" */
    fun forgetting(input: String): String? {
        val text = input.trim().trimEnd('.', '!', '?', ' ')
        return FORGET.find(fold(text))?.let { text.substring(it.range.last + 1) }
    }

    private val SINGLE = listOf(
        Regex("^(?:eu )?(moro) (?:em|no|na)\\b"), Regex("^(?:eu )?(trabalho) (?:em|no|na|como|com)\\b"), Regex("^(?:eu )?(tenho) \\d+ anos\\b"), Regex("^(?:eu )?(torco) "),
        Regex("^(.*\\b(?:meu|minha) .*?)(?: se)? chama(?:-se)?\\b"), Regex("^(?:o |a )?(.*\\b(?:nome|aniversario|favorit[oa]|preferid[oa])\\b.*?) e\\b"),
    )

    /** Fatos de um valor só: dizer de novo troca o antigo. */
    fun key(text: String): String? { val f = fold(text); return SINGLE.withIndex().firstNotNullOfOrNull { (i, r) -> r.find(f)?.let { "$i|${it.groupValues[1].trim()}" } } }

    private val STOP = ("o a os as um uma uns umas de do da dos das em no na nos nas que e eu me mim meu minha meus minhas voce vc se ser foi era para pra por com ao " +
        "qual quais quem quando onde quanto quanta quantos quantas sabe lembra lembrar ainda mesmo ja te horas hora dia ele ela " +
        "the an is are my i am to of in on at do does did what where when who which you remember know it").split(" ").toSet()
    private val KIN = Regex("\\b${Conversation.KIN}\\b")
    private val SAME = mapOf("chama" to "nome", "chamam" to "nome", "chamo" to "nome", "called" to "name", "preferida" to "favo", "preferido" to "favo",
        // "para que time eu torço?", "em que cidade eu moro?", "qual é a minha profissão?"
        "torco" to "time", "moro" to "cida", "trabalho" to "prof")

    /** As palavras que importam, sem as terminações: "gosto" e "gosta" contam como a mesma. */
    private fun words(text: String): List<String> = fold(text).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it !in STOP }
        .map { SAME[it] ?: if (KIN.matches(it) || it.length < 5) it else it.take(4) }.distinct()

    /** Só quem é da pessoa: em "trabalho como professor", ninguém é. */
    private val MINE = Regex("\\b(?:meu|minha) (${Conversation.KIN})\\b")
    private fun kin(text: String) = MINE.findAll(fold(text)).map { it.groupValues[1] }.toSet()

    private const val ABOUT = "(?:(?:de|do|da|com|em|a|para|pra|por) )?(?:qual|quais|quem|quando|a?onde|quant[oa]s?|como (?:se )?chama|o que|que|what|where|when|who|which|how old)"
    private val PERSONAL = Regex("^(?:(?:e|aquila|voce|vc|me diz|me fala|do you) )*(?:(?:voce |vc )?(?:sabe|se lembra|lembra|remember|know) (?:de )?)?$ABOUT\\b.*\\b(?:eu|me|mim|meus?|minhas?|comigo|[a-z]{2,}(?:ei)|moro|i|my|me)\\b")
    private val CONFIRM = Regex("^(?:(?:e|aquila) )*(?:voce |vc |do you )?(?:se )?(?:lembra|sabe|remember|know) (?:de )?(?:que|that) ")
    private val PLACE = Regex("^(?:(?:e|voce|lembra|sabe) )*a?onde (?:(?:eu )?(?:deixei|guardei|coloquei|botei|pus)|(?:es)?ta|estao)\\b")
    private val PLACED = Regex("\\b(?:deixei|guardei|coloquei|botei|pus|esta|estao|ta|fica|ficam)\\b")

    /** As lembranças que respondem à pergunta. Na dúvida, nenhuma: a pergunta segue o caminho de sempre. */
    fun recall(question: String, notes: List<Note>): List<Note> {
        if (notes.isEmpty()) return emptyList()
        val f = fold(question).replace(Regex("[,.!?]+"), " ").replace(Regex("\\s+"), " ").trim()
        val confirm = CONFIRM.find(f)?.takeIf { '?' in question && !ASKS.containsMatchIn(f.substring(it.range.last + 1)) }
        val place = PLACE.containsMatchIn(f)
        val who = Regex("^(?:(?:e|voce|lembra|sabe) )*quem (?:e|sao) (?:[oa] )?(?!meu|minha)").containsMatchIn(f)
        if (confirm == null && !place && !who && !PERSONAL.containsMatchIn(f)) return emptyList()
        val asked = confirm?.let { f.substring(it.range.last + 1) } ?: if (place) f.replace(PLACED, " ").replace(Regex("\\bonde\\b"), " ") else f
        val wanted = words(asked)
        if (wanted.isEmpty()) return emptyList()
        val kin = kin(asked)
        val scored = notes.mapNotNull { note ->
            val has = words(note.text)
            val hit = wanted.count { it in has }.toDouble() / wanted.size
            when {
                // "meu aniversário" não é o da mãe, e "minha filha" não é o filho
                !who && kin != kin(note.text) && !(kin.isEmpty() && place) -> null
                // "quem é a Ana?" só quando ela é alguém próximo; "quem é Djavan?" continua sendo pesquisa
                who && (hit < 1 || kin(note.text).isEmpty()) -> null
                place && (hit < 1 || has.firstOrNull() !in wanted) -> null
                hit < .6 -> null
                else -> note to hit
            }
        }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second == best }.map { it.first }.take(3)
    }

    private const val OWN = "(?:(?:o|a) )?(?:meu|minha)"
    private val UNTOLD = Regex(
        "^(?:(?:e|aquila|voce|sabe|lembra) )*(?:qual (?:e |era )?(?:o )?nome d(?:o|a|e) (?:meu|minha) ${Conversation.KIN}|como (?:se )?chama $OWN ${Conversation.KIN}|" +
            "quando (?:e|faz|cai) (?:$OWN aniversario|o aniversario d(?:o|a|e) (?:meu|minha) ${Conversation.KIN})|a?onde (?:e que )?eu (?:moro|trabalho)|quantos anos eu tenho|" +
            "(?:em )?que dia (?:eu )?(?:nasci|e $OWN aniversario)|qual (?:e )?$OWN (?:\\w+ )?(?:favorit[oa]|preferid[oa]))$",
    )

    /** Só a pessoa sabe a resposta: procurar na internet não adianta. */
    fun untold(question: String) = UNTOLD.matches(fold(question).replace(Regex("[,.!?]+"), " ").replace(Regex("\\s+"), " ").trim())

    /** A lembrança que "esquece que..." manda apagar. */
    fun match(text: String, notes: List<Note>): Note? {
        val wanted = words(text).toSet()
        return notes.find { wanted.isNotEmpty() && words(it.text).toSet() == wanted } ?: notes.filter { n -> wanted.size >= 2 && kin(n.text) == kin(text) && words(n.text).containsAll(wanted) }.singleOrNull()
    }

    private val DIET = Regex("\\b(?:nao (?:como|bebo|posso (?:comer|beber|tomar)|gosto)|alergi\\w+|intoleran\\w+|vegan\\w*|vegetarian\\w*|celiac\\w*|diabetic\\w*)\\b")
    private val STRICT = Regex("\\b(?:alergi\\w+|intoleran\\w+|celiac\\w*|nao posso)\\b")
    private val EATING = Regex("\\b(?:comer|comendo|comi|como|provar|provei|experimentar|pedir|pedi|cozinhar|preparar|receitas?|almoc\\w+|jant\\w+|lanch\\w*|beber|bebi|tomar)\\b")
    private val MENU = Regex("\\b(?:receitas?|cardapio|(?:o )?que (?:eu )?(?:faco|posso (?:fazer|comer|preparar|cozinhar)|como|vou (?:comer|fazer|cozinhar)|cozinho|peco|preparo)|(?:ideias?|sugest\\w+|dicas?) (?:de|para|pra))\\b.*\\b(?:almoc\\w+|jant\\w+|lanch\\w*|comer|cozinhar|comida|receitas?)\\b|^receitas?\\b|\\breceita d")

    /** Uma frase a mais na resposta quando a pessoa fala de comida: "vou comer camarão" e ela é alérgica. */
    fun aside(text: String, notes: List<Note>): String? {
        val f = fold(text)
        if (!EATING.containsMatchIn(f) && !MENU.containsMatchIn(f)) return null
        val diet = notes.filter { DIET.containsMatchIn(fold(it.text)) && kin(it.text) == kin(text) }
        if (diet.isEmpty()) return null
        val food = words(text.replace(EATING, " ")).toSet()
        val touched = diet.filter { n -> words(fold(n.text).replace(DIET, " ")).any { it in food } }
        if (touched.isNotEmpty() && !DIET.containsMatchIn(f)) return (if (touched.any { STRICT.containsMatchIn(fold(it.text)) }) "Cuidado: você me contou que " else "Lembrei que você me contou: ") + touched.take(2).joinToString(" e ") { "\"${it.text}\"" } + "."
        return if (MENU.containsMatchIn(f)) "Lembrei do que você me contou: " + diet.take(3).joinToString("; ") { "\"${it.text}\"" } + "." else null
    }

    private val NAMED = listOf(
        Regex("\\b(?:meu|minha) (${Conversation.KIN})(?: se)? chama(?:-se)? (.+)$"), Regex("\\bnome d[oa] (?:meu|minha) (${Conversation.KIN}) e (.+)$"),
    )

    /** "sua filha" vira "sua filha Ana", se só uma lembrança diz o nome dela. */
    fun named(reply: String, who: String?, notes: List<Note>): String {
        val kin = fold(who ?: return reply).substringAfter(' ')
        val name = notes.mapNotNull { n -> NAMED.firstNotNullOfOrNull { r -> r.find(fold(n.text))?.takeIf { it.groupValues[1] == kin }?.let { n.text.substring(it.groups[2]!!.range) } } }
            .singleOrNull()?.trim()?.takeIf { it.split(' ').size <= 2 && it.all { c -> c.isLetter() || c == ' ' || c == '-' } } ?: return reply
        val at = Regex("\\b${Regex.escape(who)}(?!\\p{L})", RegexOption.IGNORE_CASE).find(reply) ?: return reply
        return reply.substring(0, at.range.last + 1) + " " + name.split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) } + reply.substring(at.range.last + 1)
    }

    /** A cidade de "moro em Recife", para a previsão do tempo. */
    fun home(notes: List<Note>): String? = notes.firstNotNullOfOrNull { n -> Regex("^(?:eu )?moro em (\\p{L}[\\p{L} '-]{1,40})$").find(fold(n.text))?.let { n.text.substring(it.groups[1]!!.range) } }
}
