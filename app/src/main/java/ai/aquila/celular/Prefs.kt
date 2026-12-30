package ai.aquila.celular

import android.content.Context

/** Preferências, separadas por perfil. */
class Prefs(context: Context, user: Int = Profiles.active(context)) {
    private val store = context.getSharedPreferences(Profiles.file("aquila", user), Context.MODE_PRIVATE)

    var lang: Lang
        get() = if (store.getString("lang", "PT") == "EN") Lang.EN else Lang.PT
        set(value) = store.edit().putString("lang", value.name).apply()

    /** Pacote do aplicativo de música; null é automático. */
    var musicApp: String?
        get() = store.getString("music", null)
        set(value) = store.edit().putString("music", value).apply()

    var voiceReplies: Boolean
        get() = store.getBoolean("voice", true)
        set(value) = store.edit().putBoolean("voice", value).apply()

    /** Cidade usada na previsão do tempo quando a pergunta não diz outra. */
    var city: String?
        get() = store.getString("city", null)
        set(value) = store.edit().putString("city", value).apply()

    /** Nem perguntas nem voz saem do celular. */
    var localOnly: Boolean
        get() = store.getBoolean("local", false)
        set(value) = store.edit().putBoolean("local", value).apply()

    /** Guardar as respostas da internet para usar de novo. */
    var saveAnswers: Boolean
        get() = store.getBoolean("answers", true)
        set(value) = store.edit().putBoolean("answers", value).apply()

    /** As boas-vindas já apareceram. */
    var welcomed: Boolean
        get() = store.getBoolean("welcomed", false)
        set(value) = store.edit().putBoolean("welcomed", value).apply()

    /** A pessoa já disse se aceita o aprendizado. */
    val learnAnswered get() = store.contains("learn")

    /** Anotar o uso para fazer sugestões. Só com o sim da pessoa. */
    var learn: Boolean
        get() = store.getBoolean("learn", false)
        set(value) = store.edit().putBoolean("learn", value).apply()

    /** O jeito de conversar; null enquanto a pessoa não responde ao questionário. */
    var style: Style?
        get() = store.getString("style", null)?.let(Style::parse)
        set(value) = store.edit().putString("style", value?.json()).apply()

    /** O questionário já foi oferecido. */
    var quizOffered: Boolean
        get() = store.getBoolean("quiz", false)
        set(value) = store.edit().putBoolean("quiz", value).apply()

    fun clear() = store.edit().clear().apply()
}
