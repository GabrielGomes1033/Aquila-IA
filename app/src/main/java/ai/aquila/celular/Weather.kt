package ai.aquila.celular

import org.json.JSONObject
import java.io.IOException
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.TextStyle
import kotlin.math.roundToInt

/** Previsão do Open-Meteo, montada sem IA. */
class Weather(private val http: Http) {
    /** null quando a cidade não existe. */
    fun report(question: String, city: String, lang: Lang, now: LocalDateTime): String? {
        val place = place(city, lang) ?: return null
        val data = get("https://api.open-meteo.com/v1/forecast?" + query(
            "latitude" to place.getDouble("latitude").toString(), "longitude" to place.getDouble("longitude").toString(),
            "timezone" to "auto", "forecast_days" to "8", "current" to "temperature_2m,apparent_temperature,weather_code",
            "daily" to "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max",
        ))
        val pt = lang == Lang.PT
        val name = place.getString("name")
        val daily = data.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        // "hoje" é o dia de lá: em Tóquio já pode ser amanhã
        val there = try { LocalDateTime.parse(data.optJSONObject("current")?.optString("time").orEmpty()) } catch (_: DateTimeParseException) { now }
        val today = there.toLocalDate()
        val wanted = days(question, there)
        val known = wanted.mapNotNull { date -> (0 until dates.length()).find { dates.getString(it) == date.toString() }?.let { date to it } }
        if (known.isEmpty()) return if (pt) "Só tenho a previsão dos próximos 7 dias." else "I only have the forecast for the next 7 days."
        val forecast = known.withIndex().joinToString(" ") { (n, item) ->
            val (date, i) = item
            fun value(key: String) = daily.getJSONArray(key).optDouble(i).takeIf { !it.isNaN() }?.roundToInt()?.toString() ?: "?"
            val label = when (date) {
                today -> if (pt) "Hoje" else "Today"
                today.plusDays(1) -> if (pt) "Amanhã" else "Tomorrow"
                else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Brain.locale(lang)).replaceFirstChar { it.uppercase() }
            }
            val sky = sky(daily.getJSONArray("weather_code").optInt(i), lang)
            val min = value("temperature_2m_min"); val max = value("temperature_2m_max"); val rain = value("precipitation_probability_max")
            val where = if (n > 0) "" else if (pt) " em $name" else " in $name"
            when {
                // a semana inteira precisa ser curta para ouvir
                known.size > 2 -> "$label$where: $sky, $min° a $max°.".let { if (pt) it else it.replace("° a ", "° to ") }
                pt -> "$label$where: $sky, mínima de $min° e máxima de $max°, $rain% de chance de chuva."
                else -> "$label$where: $sky, low of $min° and high of $max°, $rain% chance of rain."
            }
        }
        if (wanted != listOf(today)) return forecast
        val current = data.getJSONObject("current")
        val t = current.getDouble("temperature_2m").roundToInt(); val feels = current.getDouble("apparent_temperature").roundToInt()
        return forecast + if (pt) " Agora faz $t°, com sensação de $feels°." else " It's $t° now and feels like $feels°."
    }

    private fun place(city: String, lang: Lang) =
        get("https://geocoding-api.open-meteo.com/v1/search?" + query("name" to (KNOWN_AS[fold(city)] ?: city), "count" to "1", "language" to lang.name.lowercase()))
            .optJSONArray("results")?.optJSONObject(0)

    /** Que horas são lá. null quando o lugar não existe. */
    fun timeIn(city: String, lang: Lang, now: LocalDateTime): String? {
        val pt = lang == Lang.PT
        val wide = if (pt) "Esse país tem mais de um fuso horário. Pergunte por uma cidade." else "That country has more than one time zone. Ask about a city."
        if (fold(city) in WIDE) return wide
        val place = place(city, lang) ?: return null
        val zone = try { ZoneId.of(place.optString("timezone")) } catch (_: DateTimeException) { return wide }
        val there = now.atZone(ZoneId.systemDefault()).withZoneSameInstant(zone)
        val hour = there.format(DateTimeFormatter.ofPattern("HH:mm"))
        val day = when (there.toLocalDate()) {
            now.toLocalDate() -> ""
            now.toLocalDate().plusDays(1) -> if (pt) " de amanhã" else " tomorrow"
            else -> if (pt) " de ontem" else " yesterday"
        }
        val name = place.getString("name")
        return if (pt) "Em $name ${if (there.hour == 1) "é" else "são"} $hour$day." else "It's $hour$day in $name."
    }

    private fun get(url: String): JSONObject {
        val result = http.send(url, null, null)
        if (result.code != 200) throw IOException("HTTP ${result.code}")
        return JSONObject(result.body)
    }

    private fun sky(code: Int, lang: Lang): String {
        val (pt, en) = when (code) {
            0 -> "céu limpo" to "clear sky"
            1, 2 -> "parcialmente nublado" to "partly cloudy"
            3 -> "nublado" to "cloudy"
            45, 48 -> "neblina" to "fog"
            in 51..57 -> "garoa" to "drizzle"
            in 61..67 -> "chuva" to "rain"
            in 71..77, 85, 86 -> "neve" to "snow"
            in 80..82 -> "pancadas de chuva" to "rain showers"
            in 95..99 -> "tempestade" to "thunderstorms"
            else -> "tempo instável" to "unsettled weather"
        }
        return if (lang == Lang.PT) pt else en
    }

    companion object {
        val SOURCE = Source("Open-Meteo", "https://open-meteo.com/")

        /** O serviço de cidades acharia outro lugar com o mesmo nome. */
        private val KNOWN_AS = mapOf("nova york" to "New York", "nova iorque" to "New York", "nova yorque" to "New York", "portugal" to "Lisboa", "inglaterra" to "Londres", "england" to "London")
        private val WIDE = "estados unidos|eua|united states|usa|us|canada|russia|australia|brasil|brazil|mexico|indonesia".split("|").toSet()

        private val TIME_IN = Regex(
            "^(?:aquila[, ]+)?(?:me )?(?:diz |diga |fala |sabe )?(?:que horas? (?:sao|e|eh)|qual (?:e )?(?:a |o )?(?:hora|horario)|(?:a )?hora|what(?:'?s| is) the time|what time is it)" +
                "(?: agora| atual| certa| right now| now)?(?: la)? (?:em|no|na|nos|nas|in) (?!que\\b|(?:minha )?casa\\b|meu\\b|minha\\b|my\\b)",
        )

        /** A cidade de "que horas são em Tóquio", ou null se a pergunta é outra. */
        fun timeCity(text: String): String? {
            val asked = text.trim().trimEnd('?', '.', '!', ' ')
            val m = TIME_IN.find(fold(asked)) ?: return null
            val city = asked.substring(m.range.last + 1)
            return city.substring(0, Regex(" (?:agora|neste momento|nesse momento|hoje|right now|now)$").find(fold(city))?.range?.first ?: city.length).trim().ifEmpty { null }
        }

        private const val DAY = "(?:hoje|amanha|depois de amanha|segunda|terca|quarta|quinta|sexta|sabado|domingo|(?:o )?fi(?:m|nal) de semana|(?:a |esta |essa |proxima )*semana|(?:os )?proximos dias)"
        // "qual a previsão para sábado em Recife", mas não "a previsão do dólar para amanhã"
        private val FORECAST = Regex(
            "\\bprevisao (?:(?:para|pra|de|do|no|na|da|deste|desse|desta|dessa) )?$DAY\\b|\\bprevisao de (?:chuva|sol|frio|calor|temperatura)\\b|" +
                "^(?:(?:qual|me \\w+|e|a) )*previsao (?:em|para|pra) (?!(?:o|a|os|as|\\w+[aei]r)\\b)\\S+(?: \\S+){0,4}$",
        )
        private val OTHER_FORECAST = Regex("\\b(?:dolar|euro|bitcoin|bolsa|acoes|ibovespa|selic|juros|inflacao|pib|jogos?|placar|entrega|encomenda|lancamento|estreia|eleic\\w+|horoscopo|signo|mercado|salario|parto|vendas?)\\b")

        private val ASKS = Regex(
            "previsao do tempo|\\bcomo\\b(?=.*\\b(?:esta|ta|vai|fica|ficara|estara|anda|sera)\\b).*\\b(?:tempo|clima)\\b|" +
                // "qual o clima do deserto" é uma pergunta comum; "qual o clima de Curitiba hoje" não é
                "\\bqual\\s+(?:(?:e|sera|vai ser|esta)\\s+)?(?:o\\s+)?(?:tempo|clima)\\b(?! d[aeo]\\b)|\\bclima d[aeo]\\b.*\\b(?:hoje|agora|amanha)\\b|^(?:o )?(?:tempo|clima)(?: (?:hoje|agora|amanha|em|no|na|para)\\b.*)?$|" +
                "\\bvai (?:chover|fazer (?:frio|calor|sol))|\\b(?:esta|ta) (?:chovendo|frio|calor)\\b|\\btemperatura (?:hoje|agora|amanha|em)\\b|" +
                "\\bsera que (?:vai )?(?:chove|esfria|esquenta|faz (?:sol|frio|calor))\\b|^(?:hoje|amanha) (?:chove|faz (?:sol|frio|calor))\\b|^(?:chove|faz (?:sol|frio|calor)) (?:hoje|amanha)\\b|" +
                "\\bweather\\b|\\bforecast\\b|\\b(?:will|is) it (?:going to )?(?:rain|snow|be (?:hot|cold))",
        )
        // "como está o tempo", mas não "quanto tempo" nem "como o tempo passa rápido"
        private val NOT = Regex("\\b(?:quanto tempo|how long|organizacional|maquina do tempo|tempo (?:de|do|da|passa)\\b)")

        fun matches(text: String): Boolean {
            val f = fold(text).trimEnd('?', '.', '!', ' ')
            return "previsao do tempo" in f || FORECAST.containsMatchIn(f) && !OTHER_FORECAST.containsMatchIn(f) || ASKS.containsMatchIn(f) && !NOT.containsMatchIn(f)
        }

        private val WEEK = Regex("\\b(?:(?:na|no|nos|para a|para os|durante a|esta|essa|nesta|nessa|a)\\s+)?(?:proxima semana|(?<!\\bde )semana(?: que vem| toda| inteira)?|proximos dias|next week|this week|next few days)\\b")
        private val WEEKEND = Regex("\\b(?:fi(?:m|ns) de semana|weekend)\\b")
        private val UNCLEAR = Regex("\\b(?:feriado|feriadao|carnaval|pascoa|no natal|ano novo|reveillon|mes que vem|proximo mes|holiday|christmas|easter|new year'?s?|next month)\\b")
        // "para viajar" não é uma cidade
        private val VERB = Regex("^[a-zç]+[aei]r\\b")

        /** Datas que mudam ou estão longe: melhor perguntar que responder sobre hoje. */
        fun unclearDay(text: String) = UNCLEAR.containsMatchIn(fold(text)) && WhenParser(text, LocalDateTime.now()).parse().date == null

        /** Os dias de que a pergunta fala; um só, quase sempre. */
        fun days(text: String, now: LocalDateTime): List<LocalDate> {
            val today = now.toLocalDate()
            val f = fold(text)
            if (WEEKEND.containsMatchIn(f)) {
                val start = generateSequence(today) { it.plusDays(1) }.first { it.dayOfWeek >= DayOfWeek.SATURDAY }
                return if (start.dayOfWeek == DayOfWeek.SATURDAY) listOf(start, start.plusDays(1)) else listOf(start)
            }
            if (WEEK.containsMatchIn(f)) return (1L..7L).map(today::plusDays)
            return listOf(WhenParser(text, now).parse().date ?: today)
        }

        /** A frase fala de um dia? */
        fun hasDay(text: String, now: LocalDateTime) = fold(text).let { WEEKEND.containsMatchIn(it) || WEEK.containsMatchIn(it) } || WhenParser(text, now).parse().date != null

        /** Para separar o que está salvo de um dia para outro. */
        fun day(text: String, now: LocalDateTime): String = days(text, now).let { if (it.size == 1) "${it[0]}" else "${it.first()}+${it.size}" }

        fun cityIn(text: String): String? {
            var asked = text.trimEnd('?', '.', '!', ' ')
            WEEK.find(fold(asked))?.let { asked = asked.removeRange(it.range).trim() }
            val rest = WhenParser(asked, LocalDateTime.now()).parse().rest
            val m = Regex("\\b(em|in|para|pra|for|no|na)\\s+(?=\\S+)").findAll(fold(rest)).filterNot { it.groupValues[1].startsWith("p") && VERB.containsMatchIn(rest.substring(it.range.last + 1)) }.lastOrNull()
                ?: Regex("\\b(?:previsao do tempo|clima) d[aeo]\\s+").find(fold(rest)) ?: return null
            return cleanCity(rest.substring(m.range.last + 1)).takeIf { it.isNotEmpty() && fold(it) !in setOf("aqui", "here", "casa", "minha cidade") }
        }

        fun cleanCity(text: String): String {
            val trimmed = text.trim(' ', '.', ',', '!', '?')
            return Regex("^(?:em|in|no|na|de|a cidade de)\\s+").find(fold(trimmed))?.let { trimmed.substring(it.range.last + 1) } ?: trimmed
        }
    }
}
