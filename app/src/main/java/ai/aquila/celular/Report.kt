package ai.aquila.celular

import java.io.IOException

/** Denúncia de uma resposta da IA, enviada sem sair do aplicativo e sem nada que identifique a pessoa. */
class Report(
    private val http: Http = WebHttp(),
    private val form: String = BuildConfig.DENUNCIA,
    private val fields: List<String> = BuildConfig.DENUNCIA_CAMPOS.split("|"),
) {
    /** Demora: não chamar na linha da tela. false quando não chegou. */
    fun send(reason: String, question: String, answer: String): Boolean = form.isNotEmpty() && try {
        http.post(form, query(fields[0] to reason, fields[1] to question.take(1000), fields[2] to answer.take(4000))).code == 200
    } catch (_: IOException) {
        false
    }
}
