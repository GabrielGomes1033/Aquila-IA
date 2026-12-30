package ai.aquila.celular

import org.junit.Assert.*
import org.junit.Test

class SpokenTest {
    private fun says(expected: String, text: String) = assertEquals(expected, Spoken.normalize(text))

    @Test fun numbers() {
        says("vinte e uma mulheres e duzentas pessoas", "21 mulheres e 200 pessoas")
        says("dois milhões de habitantes", "2.000.000 de habitantes")
        says("mil duzentos e trinta e quatro", "1.234")
        says("cem dias", "100 dias")
        says("três vírgula zero cinco", "3,05")
        says("primeiro lugar e segunda vez", "1º lugar e 2ª vez")
        says("dois ponto dez ponto três", "2.10.3")
        // não pode falhar com números enormes
        assertTrue(Spoken.normalize("99999999999999999999999999").startsWith("nove nove"))
    }

    @Test fun datesTimesAndMoney() {
        says("cinco de novembro de dois mil e vinte e seis, às catorze e trinta", "05/11/2026, às 14h30")
        says("primeiro de maio", "01/05")
        says("às oito horas", "às 8h")
        says("às nove e quinze", "às 9:15")
        says("mil duzentos e noventa e nove reais e noventa centavos", "R$ 1.299,90")
        says("um vírgula cinco bilhão de dólares", "US$ 1,5 bilhão")
        says("trinta e um barra trinta e um", "31/31")
    }

    @Test fun romanNumerals() {
        says("Dom Pedro segundo foi imperador no século dezenove.", "Dom Pedro II foi imperador no século XIX.")
        says("Luís catorze e o papa João Paulo segundo", "Luís XIV e o papa João Paulo II")
        says("Elizabeth segunda", "Elizabeth II")
        says("Dom Pedro primeiro", "Dom Pedro I")
        says("entre os séculos quinto e quinze", "entre os séculos V e XV")
        says("a segunda Guerra Mundial e a Primeira", "a II Guerra Mundial e a Primeira")
        says("diabetes tipo dois", "diabetes tipo II")
        // não são números
        says("Malcolm X", "Malcolm X")
        says("o cê dê e a tê vê", "o CD e a TV")
    }

    @Test fun genderAndFractions() {
        says("dois mapas e dois planetas", "2 mapas e 2 planetas")
        says("dois jornalistas e duas revistas", "2 jornalistas e 2 revistas")
        says("duas semanas", "2 semanas")
        says("um doze avos do total", "1/12 do total")
        says("meia xícara", "1/2 xícara")
        says("três quartos", "3/4")
        says("em dois terços dos casos", "em 2/3 dos casos")
        says("nasceu em cinco de março", "nasceu em 5/3")
        says("dia primeiro de dezembro", "dia 1/12")
    }

    @Test fun unitsSymbolsAndNames() {
        says("menos três graus", "-3 °C")
        says("quatro vírgula cinco por cento", "4,5%")
        says("cento e vinte quilômetros por hora", "120 km/h")
        says("Eu sou a Áquila.", "Eu sou a AQUILA.")
        says("O i bê gê éh e a Onú", "O IBGE e a ONU")
        says("doutor João", "Dr. João")
        says("um um, nove oito sete seis cinco, quatro três dois um", "(11) 98765-4321")
        says("link", "https://exemplo.com/a?b=1")
        says("Abrindo o uátizápi", "Abrindo o WhatsApp")
        says("Santos Dumont, o pai da aviação", "**Santos Dumont**, o \"pai da aviação\"")
    }

    @Test fun shortSentencesStayTogetherAndLongOnesAreSplit() {
        assertEquals(listOf("Olá! Eu sou a Áquila. Como posso ajudar?"), Spoken.pieces("Olá! Eu sou a AQUILA. Como posso ajudar?"))
        val long = "A Torre Eiffel, construída em Paris para a exposição universal, foi por quarenta anos a obra mais alta do mundo, e hoje recebe visitantes de todos os países, " +
            "que sobem por escadas ou elevadores até o topo para ver a cidade inteira, de dia ou de noite. Ela é de ferro."
        val pieces = Spoken.pieces(long)
        assertEquals("A Torre Eiffel, construída em Paris para a exposição universal,", pieces.first())
        assertTrue(pieces.all { it.length <= 160 })
        // nada se perde na divisão
        assertEquals(Spoken.normalize(long), pieces.joinToString(" "))
    }

    @Test fun linesAndEmptyText() {
        assertEquals(listOf("Lista. leite. pão."), Spoken.pieces("Lista\n\n• leite\n• pão"))
        assertEquals(emptyList<String>(), Spoken.pieces("  \n... "))
        // sem espaços nem pontuação também precisa terminar
        assertEquals(1000, Spoken.pieces("a".repeat(1000)).sumOf { it.count { c -> c == 'a' } })
    }

    @Test fun symbolsUseOneCharacterForEachPair() {
        assertEquals("vˈiŋʧj i sˈɛʧy", Phonemes.symbols("vˈiŋt^ʃj i sˈɛt^ʃy"))
        assertEquals("ɡrˈWz", Phonemes.symbols("(e^n)gr-ˈa^ʊz(p^t-br)"))
        assertEquals(156L, Phonemes.VOCABULARY['ˈ'])
        assertEquals(17L, Phonemes.VOCABULARY['\u0303'])
    }

    @Test fun brightnessKeepsTheLowSoundsAndRaisesTheHighOnes() {
        fun gain(hertz: Double): Double {
            val sound = FloatArray(24000) { (0.1 * kotlin.math.sin(2 * Math.PI * hertz * it / 24000)).toFloat() }
            OwnVoice.Shelf().apply(sound)
            return 20 * kotlin.math.log10(sound.drop(2000).max() / 0.1)
        }
        assertEquals(0.0, gain(200.0), 0.1)
        assertEquals(2.0, gain(9000.0), 0.15)
    }
}
