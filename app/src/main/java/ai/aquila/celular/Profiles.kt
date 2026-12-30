package ai.aquila.celular

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Uma pessoa que usa este celular. O PIN nunca é guardado, só o resultado de uma conta que não volta atrás. */
data class Profile(
    val id: Int, val name: String, val salt: String?, val hash: String?, val account: Account? = null,
    /** Escolhido pela pessoa; pode mudar. */
    val nick: String = "",
    /** Sorteado na criação; não muda. */
    val code: String = "",
) {
    val hasPin get() = hash != null
}

/** Quem está usando a AQUILA agora. Vale até trocar de perfil, fechar o aplicativo ou ficar muito tempo fora dele. */
object Session {
    @Volatile var user: Int? = null
    private var visible = 0
    private var leftAt = 0L

    /** Uma tela apareceu. true quando é preciso entrar de novo. */
    fun start(context: Context): Boolean {
        val away = visible == 0 && leftAt != 0L && SystemClock.elapsedRealtime() - leftAt > LIMIT
        visible++
        if (away && user?.let { Profiles(context).find(it) }?.hasPin == true) user = null
        return user == null
    }

    fun stop() {
        visible = (visible - 1).coerceAtLeast(0)
        if (visible == 0) leftAt = SystemClock.elapsedRealtime()
    }

    fun enter(context: Context, profile: Profile) {
        user = profile.id
        leftAt = 0
        Profiles(context).last = profile.id
    }

    fun reset(id: Int?) { user = id; visible = 0; leftAt = 0 }

    const val LIMIT = 5 * 60 * 1000L
}

/**
 * Os perfis deste celular. Nome, nick, ID e conta levam sempre a um perfil só: nenhum deles se repete entre duas pessoas.
 * A conta do Google ou do Outlook, se houver, só identifica: nada é enviado para ela.
 */
class Profiles(context: Context) {
    private val context = context.applicationContext ?: context
    private val store = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    /** O último que entrou. Antes de existir um perfil, vale o 1, que fica com os dados das versões anteriores. */
    var last: Int
        get() = store.getInt("last", 1)
        set(value) = store.edit().putInt("last", value).apply()

    fun all(): List<Profile> = synchronized(LOCK) {
        val list = read()
        if (list.none { it.nick.isEmpty() || it.code.isEmpty() }) return list
        // perfis de antes do nick e do ID ganham os dois uma vez só
        list.indices.fold(list) { now, i ->
            val rest = now.filterIndexed { n, _ -> n != i }
            now.toMutableList().also { it[i] = now[i].copy(nick = now[i].nick.ifEmpty { suggest(now[i].name, rest) }, code = now[i].code.ifEmpty { draw(rest) }) }
        }.also(::save)
    }

    private fun read(): List<Profile> {
        val json = JSONArray(store.getString("list", "[]"))
        return (0 until json.length()).map { json.getJSONObject(it) }.map { p ->
            Profile(p.getInt("id"), p.getString("name"), p.optString("salt").ifEmpty { null }, p.optString("hash").ifEmpty { null },
                p.optString("provider").ifEmpty { null }?.let { Account(Provider.valueOf(it), p.getString("account"), p.optString("email")) },
                p.optString("nick"), p.optString("code"))
        }
    }

    fun find(account: Account) = all().find { it.account?.provider == account.provider && it.account.id == account.id }

    /** null desliga a conta. */
    fun link(id: Int, account: Account?) = save(all().map { if (it.id == id) it.copy(account = account) else it })

    fun rename(id: Int, name: String, nick: String) {
        save(all().map { if (it.id == id) it.copy(name = clean(name), nick = nick) else it })
        // quem não quer ser chamado pelo nome continua sem ele
        val prefs = Prefs(context, id)
        prefs.style?.takeIf { it.name != null }?.let { prefs.style = it.copy(name = clean(name)) }
    }

    fun find(id: Int) = all().find { it.id == id }

    /** Por nome, nick (com ou sem @) ou ID (com ou sem traço), sem ligar para maiúsculas e acentos. */
    fun find(text: String) = find(text, all())

    private fun find(text: String, list: List<Profile>): Profile? {
        val key = key(text)
        return if (key.isEmpty()) null else list.find { key == key(it.name) || key == it.nick || key == key(it.code) || key == key(it.code).replace("-", "") }
    }

    /** Já é o nome, o nick ou o ID de outra pessoa? */
    fun taken(text: String, except: Int?) = find(text, all().filter { it.id != except }) != null

    fun suggest(name: String, except: Int? = null) = suggest(name, all().filter { it.id != except })

    private fun suggest(name: String, others: List<Profile>): String {
        val base = key(name).substringBefore(' ').filter { it in LETTERS }.take(MAX_NICK - 3).let { if (it.length < MIN_NICK) "aquila$it" else it }
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base$it" }.first { find(it, others) == null }
    }

    private fun draw(others: List<Profile>): String {
        val random = SecureRandom()
        return generateSequence { "AQ-" + String(CharArray(5) { CODE[random.nextInt(CODE.length)] }) }.first { find(it, others) == null }
    }

    /** Demora quando há PIN: não chamar na linha da tela. */
    fun create(name: String, pin: String?, account: Account? = null, nick: String = suggest(name)): Profile {
        val list = all()
        val (salt, hash) = seal(pin)
        return Profile((list.maxOfOrNull { it.id } ?: 0) + 1, clean(name), salt, hash, account, nick, draw(list)).also { save(list + it) }
    }

    /** null tira o PIN. */
    fun setPin(id: Int, pin: String?) {
        val (salt, hash) = seal(pin)
        save(all().map { if (it.id == id) it.copy(salt = salt, hash = hash) else it })
        forgive(id).apply()
    }

    private fun forgive(id: Int) = store.edit().apply { for (key in listOf("fails", "until", "hold", "since", "boot")) remove("$key$id") }

    /** Quantas vezes o celular ligou. */
    private fun boot() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /** Segundos de espera depois de errar muito. [now] é o tempo desde que o celular ligou: mudar a data não encurta a espera. */
    fun wait(id: Int, now: Long = SystemClock.elapsedRealtime()): Int {
        // depois de religar, a espera recomeça
        val since = if (store.getInt("boot$id", 0) == boot()) store.getLong("since$id", 0) else 0
        val left = (store.getLong("hold$id", 0) - (now - since)).coerceAtMost(MAX_WAIT)
        return if (left <= 0) 0 else ((left + 999) / 1000).toInt()
    }

    /** Demora de propósito, para dificultar tentativas em série. */
    fun check(id: Int, pin: String, now: Long = SystemClock.elapsedRealtime()): Boolean {
        val profile = find(id) ?: return false
        if (profile.hash == null) return true
        if (wait(id, now) > 0) return false
        val good = MessageDigest.isEqual(derive(pin, decode(profile.salt!!)), decode(profile.hash))
        if (good) forgive(id).apply()
        else {
            val fails = store.getInt("fails$id", 0) + 1
            val edit = store.edit().putInt("fails$id", fails)
            // a cada erro depois do quinto, a espera dobra: 30 segundos, 1 minuto, 2...
            if (fails >= FREE_TRIES) edit.putLong("hold$id", (30_000L shl (fails - FREE_TRIES).coerceAtMost(7)).coerceAtMost(MAX_WAIT)).putLong("since$id", now).putInt("boot$id", boot())
            edit.commit()
        }
        return good
    }

    /** Apaga o perfil e tudo o que é dele. Os pacotes baixados são de todos e ficam. */
    fun delete(id: Int) {
        Reminders(context, id).clear()
        context.deleteDatabase(Database.file(id))
        Prefs(context, id).clear()
        Secrets(context, id).clear()
        val rest = all().filter { it.id != id }
        save(rest)
        forgive(id).apply()
        if (last == id) last = rest.firstOrNull()?.id ?: 1
        if (Session.user == id) Session.user = null
    }

    private fun save(list: List<Profile>) = store.edit().putString("list", JSONArray(list.map {
        JSONObject().put("id", it.id).put("name", it.name).put("nick", it.nick).put("code", it.code).put("salt", it.salt).put("hash", it.hash)
            .put("provider", it.account?.provider?.name).put("account", it.account?.id).put("email", it.account?.email)
    }).toString()).apply()

    private fun seal(pin: String?): Pair<String?, String?> {
        if (pin == null) return null to null
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        return encode(salt) to encode(derive(pin, salt))
    }

    private fun derive(pin: String, salt: ByteArray) =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)

    companion object {
        const val PIN = 5
        const val MAX_NAME = 30
        const val MIN_NICK = 3
        const val MAX_NICK = 20
        private const val LETTERS = "abcdefghijklmnopqrstuvwxyz0123456789._"
        // sem 0, 1, I, L e O, que se confundem
        private const val CODE = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
        private val LOCK = Any()

        private fun clean(name: String) = name.trim().take(MAX_NAME)
        fun key(text: String) = fold(text.trim().removePrefix("@"))
        /** O nick pronto para guardar, ou null se tiver tamanho ou sinais que não valem. */
        fun nick(text: String) = key(text).takeIf { it.length in MIN_NICK..MAX_NICK && it.all(LETTERS::contains) }
        const val FREE_TRIES = 5
        private const val MAX_WAIT = 60 * 60 * 1000L

        fun active(context: Context): Int = Session.user ?: Profiles(context).last

        /** Nome do arquivo de cada um. O perfil 1 usa o nome antigo e por isso herda os dados de antes. */
        fun file(base: String, id: Int) = if (id == 1) base else "$base-$id"
    }
}
