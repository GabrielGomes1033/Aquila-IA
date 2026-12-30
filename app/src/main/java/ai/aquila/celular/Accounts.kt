package ai.aquila.celular

import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom

enum class Provider(val label: String) { GOOGLE("Google"), OUTLOOK("Outlook") }

/** Conta usada só para saber quem é a pessoa. A AQUILA não vê a senha e não lê e-mails nem arquivos. */
data class Account(val provider: Provider, val id: String, val email: String, val name: String? = null)

/** Para que a conta foi pedida: criar um perfil, trocar um PIN esquecido ou ligar a um perfil que já existe. */
enum class Purpose { NEW, RECOVER, LINK }

/** A lista de contas do próprio Android: sem biblioteca fechada, que não combina com a GPL-3.0, e sem cadastro no Google. */
object Google {
    private const val TYPE = "com.google"

    fun choose(): Intent = AccountManager.newChooseAccountIntent(null, null, arrayOf(TYPE), null, null, null, null)

    fun chosen(data: Intent?): Account? {
        if (data?.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE) != TYPE) return null
        val email = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.takeIf { it.isNotBlank() } ?: return null
        return Account(Provider.GOOGLE, email.lowercase(), email)
    }

    /** O Google pede a senha ou outra prova. Escolher a conta na lista não basta: outra pessoa com o celular também poderia. */
    fun confirm(activity: Activity, email: String, done: (Boolean) -> Unit) {
        try {
            AccountManager.get(activity).confirmCredentials(android.accounts.Account(email, TYPE), null, activity, { future ->
                done(try { future.result.getBoolean(AccountManager.KEY_BOOLEAN_RESULT) } catch (_: Exception) { false })
            }, null)
        } catch (_: SecurityException) {
            done(false)
        }
    }
}

/** Entrada pela página da Microsoft, no navegador, com PKCE: não há senha nem segredo dentro do aplicativo. */
class Microsoft(private val context: Context, private val http: Http = WebHttp()) {
    class Result(val purpose: Purpose, val target: Int, val account: Account?)

    private val store = context.getSharedPreferences("microsoft", Context.MODE_PRIVATE)
    private val back = "${context.packageName}://entrar"

    /** [target] é o perfil, quando já existe. */
    fun start(purpose: Purpose, target: Int, now: Long = System.currentTimeMillis()): Intent {
        val state = random(); val verifier = random(); val nonce = random()
        store.edit().putString("state", state).putString("verifier", verifier).putString("nonce", nonce)
            .putString("purpose", purpose.name).putInt("target", target).putLong("at", now).apply()
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        return Intent(Intent.ACTION_VIEW, Uri.parse("$HOST/authorize?" + query(
            "client_id" to client, "response_type" to "code", "redirect_uri" to back, "response_mode" to "query", "scope" to SCOPE,
            "state" to state, "nonce" to nonce, "code_challenge" to challenge, "code_challenge_method" to "S256",
            // para trocar o PIN, a senha é pedida de novo mesmo que o navegador já esteja conectado
            "prompt" to if (purpose == Purpose.RECOVER) "login" else "select_account",
        )))
    }

    /** O endereço de volta só vale uma vez, em 10 minutos, e para o pedido que saiu daqui. */
    fun expects(uri: Uri, now: Long = System.currentTimeMillis()): Boolean =
        uri.scheme == context.packageName && store.getString("state", null)?.let { it == uri.getQueryParameter("state") } == true &&
            now - store.getLong("at", 0) in 0..600_000

    /** Usa a rede: não chamar na linha da tela. null quando este endereço não era esperado. */
    fun finish(uri: Uri, now: Long = System.currentTimeMillis()): Result? {
        if (!expects(uri, now)) return null
        val verifier = store.getString("verifier", "")!!; val nonce = store.getString("nonce", "")!!
        val purpose = Purpose.valueOf(store.getString("purpose", Purpose.NEW.name)!!); val target = store.getInt("target", 0)
        store.edit().clear().commit()
        val code = uri.getQueryParameter("code") ?: return Result(purpose, target, null)
        val account = try {
            val reply = http.post("$HOST/token", query(
                "client_id" to client, "grant_type" to "authorization_code", "code" to code, "redirect_uri" to back, "code_verifier" to verifier, "scope" to SCOPE,
            ))
            if (reply.code == 200) read(JSONObject(reply.body).getString("id_token"), nonce, now) else null
        } catch (_: IOException) { null } catch (_: JSONException) { null } catch (_: IllegalArgumentException) { null }
        return Result(purpose, target, account)
    }

    /** Veio direto da Microsoft por HTTPS, então basta conferir para quem e para qual pedido foi feito. O resto da resposta é descartado. */
    private fun read(token: String, nonce: String, now: Long): Account? {
        val data = JSONObject(String(Base64.decode(token.split(".").getOrNull(1) ?: return null, Base64.URL_SAFE)))
        if (data.getString("aud") != client || data.optString("nonce") != nonce || data.getLong("exp") * 1000 < now - 300_000) return null
        val email = data.optString("email").ifEmpty { data.optString("preferred_username") }
        return Account(Provider.OUTLOOK, data.getString("sub"), email, data.optString("name").ifBlank { null })
    }

    private fun random() = encode(ByteArray(32).also(SecureRandom()::nextBytes))
    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    companion object {
        /** Número do aplicativo no cadastro da Microsoft. Não é segredo. Vazio esconde o botão. */
        @Volatile var client: String = BuildConfig.MICROSOFT
        private const val HOST = "https://login.microsoftonline.com/common/oauth2/v2.0"
        private const val SCOPE = "openid profile email"
    }
}

/** Recebe a volta do navegador e entrega à tela de entrada. Qualquer aplicativo pode abrir este endereço, então só passa o que era esperado. */
class ReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.data?.takeIf { Microsoft(this).expects(it) }?.let {
            startActivity(Intent(this, LoginActivity::class.java).setData(it).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        finish()
    }
}
