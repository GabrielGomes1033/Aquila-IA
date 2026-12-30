package ai.aquila.celular

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Uma pessoa que usa este celular. O PIN nunca é guardado, só o resultado de uma conta que não volta atrás. */
class Profile(val id: Int, val name: String, val salt: String?, val hash: String?, val account: Account? = null) {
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

/** Os perfis deste celular. A conta do Google ou do Outlook, se houver, só identifica: nada é enviado para ela. */
class Profiles(context: Context) {
    private val context = context.applicationContext ?: context
    private val store = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    /** O último que entrou. Antes de existir um perfil, vale o 1, que fica com os dados das versões anteriores. */
    var last: Int
        get() = store.getInt("last", 1)
        set(value) = store.edit().putInt("last", value).apply()

    fun all(): List<Profile> {
        val json = JSONArray(store.getString("list", "[]"))
        return (0 until json.length()).map { json.getJSONObject(it) }.map { p ->
            Profile(p.getInt("id"), p.getString("name"), p.optString("salt").ifEmpty { null }, p.optString("hash").ifEmpty { null },
                p.optString("provider").ifEmpty { null }?.let { Account(Provider.valueOf(it), p.getString("account"), p.optString("email")) })
        }
    }

    fun find(account: Account) = all().find { it.account?.provider == account.provider && it.account.id == account.id }

    /** null desliga a conta. */
    fun link(id: Int, account: Account?) = save(all().map { if (it.id == id) Profile(id, it.name, it.salt, it.hash, account) else it })

    fun find(id: Int) = all().find { it.id == id }

    /** Demora quando há PIN: não chamar na linha da tela. */
    fun create(name: String, pin: String?, account: Account? = null): Profile {
        val list = all()
        val (salt, hash) = seal(pin)
        return Profile((list.maxOfOrNull { it.id } ?: 0) + 1, name.trim().take(MAX_NAME), salt, hash, account).also { save(list + it) }
    }

    /** null tira o PIN. */
    fun setPin(id: Int, pin: String?) {
        val (salt, hash) = seal(pin)
        save(all().map { if (it.id == id) Profile(id, it.name, salt, hash, it.account) else it })
        store.edit().remove("fails$id").remove("until$id").apply()
    }

    /** Segundos de espera depois de errar muito. */
    fun wait(id: Int, now: Long = System.currentTimeMillis()): Int {
        // o limite evita uma espera sem fim se o relógio do celular voltar
        val left = (store.getLong("until$id", 0) - now).coerceAtMost(MAX_WAIT)
        return if (left <= 0) 0 else ((left + 999) / 1000).toInt()
    }

    /** Demora de propósito, para dificultar tentativas em série. */
    fun check(id: Int, pin: String, now: Long = System.currentTimeMillis()): Boolean {
        val profile = find(id) ?: return false
        if (profile.hash == null) return true
        if (wait(id, now) > 0) return false
        val good = MessageDigest.isEqual(derive(pin, decode(profile.salt!!)), decode(profile.hash))
        if (good) store.edit().remove("fails$id").remove("until$id").apply()
        else {
            val fails = store.getInt("fails$id", 0) + 1
            val edit = store.edit().putInt("fails$id", fails)
            // a cada erro depois do quinto, a espera dobra: 30 segundos, 1 minuto, 2...
            if (fails >= FREE_TRIES) edit.putLong("until$id", now + (30_000L shl (fails - FREE_TRIES).coerceAtMost(7)).coerceAtMost(MAX_WAIT))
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
        store.edit().remove("fails$id").remove("until$id").apply()
        if (last == id) last = rest.firstOrNull()?.id ?: 1
        if (Session.user == id) Session.user = null
    }

    private fun save(list: List<Profile>) = store.edit().putString("list", JSONArray(list.map {
        JSONObject().put("id", it.id).put("name", it.name).put("salt", it.salt).put("hash", it.hash)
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
        const val FREE_TRIES = 5
        private const val MAX_WAIT = 60 * 60 * 1000L

        fun active(context: Context): Int = Session.user ?: Profiles(context).last

        /** Nome do arquivo de cada um. O perfil 1 usa o nome antigo e por isso herda os dados de antes. */
        fun file(base: String, id: Int) = if (id == 1) base else "$base-$id"
    }
}
