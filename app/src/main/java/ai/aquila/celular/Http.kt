package ai.aquila.celular

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpResult(val code: Int, val body: String)

/** Lança [IOException] só quando não há conexão; erro do serviço vem em [HttpResult.code]. */
fun interface Http {
    fun send(url: String, bearer: String?, json: String?): HttpResult

    /** Formulário comum, já codificado por [query]. */
    fun post(url: String, form: String): HttpResult = throw IOException()

    /** Interrompe o pedido em andamento, que termina em [IOException]. */
    fun cancel() = Unit
}

fun query(vararg values: Pair<String, String>) =
    values.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

class WebHttp : Http {
    @Volatile private var current: HttpURLConnection? = null

    override fun cancel() { current?.disconnect() }

    override fun send(url: String, bearer: String?, json: String?) = exchange(url, bearer, "application/json", json)

    override fun post(url: String, form: String) = exchange(url, null, "application/x-www-form-urlencoded", form)

    private fun exchange(url: String, bearer: String?, type: String, content: String?): HttpResult {
        val connection = URL(url).openConnection() as HttpURLConnection
        current = connection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = bearer == null // a chave não segue para outro endereço
            connection.setRequestProperty("User-Agent", AGENT)
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
            if (content != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", type)
                connection.outputStream.use { it.write(content.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code < 400) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { reader ->
                buildString {
                    val buffer = CharArray(8192)
                    while (length < MAX) { val n = reader.read(buffer); if (n < 0) break; append(buffer, 0, n) }
                }
            }.orEmpty()
            return HttpResult(code, body)
        } finally {
            current = null
            connection.disconnect()
        }
    }

    private companion object {
        const val MAX = 2_000_000
        // a Wikipédia pede um contato de quem fez o aplicativo
        val AGENT = "Aquila/${BuildConfig.VERSION_NAME} (${BuildConfig.CONTATO.ifEmpty { "personal Android app" }})"
    }
}
