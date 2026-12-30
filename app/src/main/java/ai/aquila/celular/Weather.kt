package ai.aquila.celular

import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import kotlin.math.roundToInt

/** Previsão do Open-Meteo, montada sem IA. */
class Weather(private val http: Http) {
    /** null quando a cidade não existe. */
    fun report(question: String, city: String, lang: Lang, now: LocalDateTime): String? {
        val place = get("https://geocoding-api.open-meteo.com/v1/search?" + query("name" to city, "count" to "1", "language" to lang.name.lowercase()))
            .optJSONArray("results")?.optJSONObject(0) ?: return null
        val data = get("https://api.open-meteo.com/v1/forecast?" + query(
            "latitude" to place.getDouble("latitude").toString(), "longitude" to place.getDouble("longitude").toString(),
            "timezone" to "auto", "forecast_days" to "8", "current" to "temperature_2m,apparent_temperature,weather_code",
            "daily" to "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max",
        ))
        val pt = lang == Lang.PT
        val name = place.getString("name")
        val date = day(question, now)
        val daily = data.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        val i = (0 until dates.length()).find { dates.getString(it) == date.toString() }
            ?: return if (pt) "Só tenho a previsão dos próximos 7 dias." else "I only have the forecast for the next 7 days."
        fun value(key: String) = daily.getJSONArray(key).optDouble(i).takeIf { !it.isNaN() }?.roundToInt()?.toString() ?: "?"
        val label = when (date) {
            now.toLocalDate() -> if (pt) "Hoje" else "Today"
            now.toLocalDate().plusDays(1) -> if (pt) "Amanhã" else "Tomorrow"
            else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Brain.locale(lang)).replaceFirstChar { it.uppercase() }
        }
        val sky = sky(daily.getJSONArray("weather_code").optInt(i), lang)
        val min = value("temperature_2m_min"); val max = value("temperature_2m_max"); val rain = value("precipitation_probability_max")
        val forecast = if (pt) "$label em $name: $sky, mínima de $min° e máxima de $max°, $rain% de chance de chuva."
        else "$label in $name: $sky, low of $min° and high of $max°, $rain% chance of rain."
        if (date != now.toLocalDate()) return forecast
        val current = data.getJSONObject("current")
        val t = current.getDouble("temperature_2m").roundToInt(); val feels = current.getDouble("apparent_temperature").roundToInt()
        return forecast + if (pt) " Agora faz $t°, com sensação de $feels°." else " It's $t° now and feels like $feels°."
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

        private val ASKS = Regex(
            "previsao do tempo|\\b(?:como|qual)\\b.*\\b(?:tempo|clima)\\b.*|^(?:o )?(?:tempo|clima)(?: (?:hoje|agora|amanha|em|no|na|para)\\b.*)?$|" +
                "\\bvai (?:chover|fazer (?:frio|calor|sol))|\\b(?:esta|ta) (?:chovendo|frio|calor)\\b|\\btemperatura (?:hoje|agora|amanha|em)\\b|" +
                "\\bweather\\b|\\bforecast\\b|\\b(?:will|is) it (?:going to )?(?:rain|snow|be (?:hot|cold))",
        )
        // "como está o tempo", mas não "quanto tempo" nem "como o tempo passa rápido"
        private val NOT = Regex("\\b(?:quanto tempo|how long|organizacional|tempo (?:de|do|da|passa)\\b)")

        fun matches(text: String): Boolean {
            val f = fold(text).trimEnd('?', '.', '!', ' ')
            return "previsao do tempo" in f || ASKS.containsMatchIn(f) && !NOT.containsMatchIn(f)
        }

        fun day(text: String, now: LocalDateTime): LocalDate = WhenParser(text, now).parse().date ?: now.toLocalDate()

        fun cityIn(text: String): String? {
            val rest = WhenParser(text.trimEnd('?', '.', '!', ' '), LocalDateTime.now()).parse().rest
            val m = Regex("\\b(?:em|in|para|for|no|na)\\s+(?=\\S+)").findAll(fold(rest)).lastOrNull()
                ?: Regex("\\bprevisao do tempo d[eo]\\s+").find(fold(rest)) ?: return null
            return cleanCity(rest.substring(m.range.last + 1)).takeIf { it.isNotEmpty() && fold(it) !in setOf("aqui", "here", "casa", "minha cidade") }
        }

        fun cleanCity(text: String): String {
            val trimmed = text.trim(' ', '.', ',', '!', '?')
            return Regex("^(?:em|in|no|na|de|a cidade de)\\s+").find(fold(trimmed))?.let { trimmed.substring(it.range.last + 1) } ?: trimmed
        }
    }
}
