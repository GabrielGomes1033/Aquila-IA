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

    /** Voz do Android escolhida para cada idioma; null é a do sistema. */
    fun voiceName(lang: Lang): String? = store.getString("voice_$lang", null)

    fun setVoiceName(lang: Lang, name: String?) = store.edit().putString("voice_$lang", name).apply()

    /** Falar com a voz da AQUILA, se ela estiver baixada. */
    var ownVoice: Boolean
        get() = store.getBoolean("own_voice", true)
        set(value) = store.edit().putBoolean("own_voice", value).apply()

    /** Multiplica o ritmo da voz. */
    var voiceSpeed: Float
        get() = store.getFloat("voice_speed", 1f)
        set(value) = store.edit().putFloat("voice_speed", value.coerceIn(0.7f, 1.3f)).apply()

    /** Multiplica o tom da voz: menor é mais grave. */
    var voicePitch: Float
        get() = store.getFloat("pitch", 1f)
        set(value) = store.edit().putFloat("pitch", value.coerceIn(0.7f, 1.4f)).apply()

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

    /** Já foi pedida a permissão para o lembrete chegar na hora certa. */
    var onTimeAsked: Boolean
        get() = store.getBoolean("on_time_asked", false)
        set(value) = store.edit().putBoolean("on_time_asked", value).apply()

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
