package ai.aquila.celular

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Chaves dos serviços, cifradas com uma chave que não sai do Android Keystore. */
class Secrets(context: Context, user: Int = Profiles.active(context)) {
    private val store = context.getSharedPreferences(Profiles.file("secrets", user), Context.MODE_PRIVATE)

    fun clear() = store.edit().clear().apply()

    fun has(name: String) = store.contains(name)

    fun get(name: String): String? {
        val saved = store.getString(name, null) ?: return null
        return try {
            val (iv, data) = saved.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
            val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
            String(cipher.doFinal(data))
        } catch (_: GeneralSecurityException) {
            put(name, null) // a chave do aparelho mudou: é preciso colar de novo
            null
        } catch (_: RuntimeException) {
            null // o cofre falhou agora, mas pode voltar: não apaga
        }
    }

    /** false quando o cofre do aparelho não conseguiu guardar. */
    fun put(name: String, value: String?): Boolean {
        if (value == null) { store.edit().remove(name).apply(); return true }
        try {
            val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key()) }
            val data = cipher.doFinal(value.toByteArray())
            store.edit().putString(name, listOf(cipher.iv, data).joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }).apply()
            return true
        } catch (_: GeneralSecurityException) {
            return false
        } catch (_: RuntimeException) {
            return false
        }
    }

    private fun key(): SecretKey {
        val keys = KeyStore.getInstance(STORE).apply { load(null) }
        (keys.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    companion object {
        /** Pergunta ao próprio serviço se a chave vale. null quando não deu para saber. */
        fun check(name: String, key: String, http: Http = WebHttp()): Boolean? = try {
            when (http.send(if (name == GROQ) "https://api.groq.com/openai/v1/models" else "https://api.tavily.com/usage", key, null).code) {
                200 -> true
                401 -> false
                else -> null
            }
        } catch (_: IOException) {
            null
        }

        const val GROQ = "groq"
        const val TAVILY = "tavily"
        private const val STORE = "AndroidKeyStore"
        private const val ALIAS = "aquila"
        private const val CIPHER = "AES/GCM/NoPadding"
        fun valid(key: String) = Regex("[A-Za-z0-9_-]{16,200}").matches(key)
    }
}
