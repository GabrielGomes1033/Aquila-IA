package ai.aquila.celular

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** Fatos conferidos (Known), sinal de resposta no trecho (Direct) e erros da Wikipédia. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KnownTest {
    private val now = LocalDateTime.of(2026, 12, 31, 10, 0)
    private class Phone(override val hasWiki: Boolean = false, override val hasModel: Boolean = false, val pages: List<Document> = emptyList()) : Offline {
        override val wikiDate = "2026-05"
        override fun search(title: String, words: String) = pages
        override fun generate(system: String, user: String, limit: Int): String? = if (limit == 40) "Céu" else "Resposta do modelo.\nFONTES: nenhuma"
    }
    private val never = Http { url, _, _ -> fail("saiu do celular: $url"); HttpResult(500, "") }
    private fun answers(http: Http, phone: Offline = Phone(), local: Boolean = false) = Answers(RuntimeEnvironment.getApplication(), { null }, http, phone, { local }, { false }, services = false)
    private fun page(title: String, text: String) = Document(Source("Wikipédia: $title", "https://pt.wikipedia.org/wiki/x"), text)

    @Test fun answersFromTheListWithoutInternet() {
        for ((question, wanted) in listOf(
            "Qual é o maior país do mundo?" to "Rússia", "maior país do mundo em área" to "Rússia", "qual o país mais populoso do mundo" to "Índia", "Qual o maior país do mundo em população?" to "Índia",
            "e o menor país do mundo?" to "Vaticano", "Quantos ossos tem o corpo humano?" to "206", "quantos ossos a gente tem" to "206", "quantos estados tem o Brasil?" to "26",
            "você sabe qual o maior planeta do sistema solar?" to "Júpiter", "qual o planeta mais próximo do Sol?" to "Mercúrio", "qual a distância da Terra até a Lua?" to "384.400", "qual a distância entre a Terra e o Sol" to "150 milhões",
            "qual o rio mais longo do mundo?" to "Nilo", "qual a montanha mais alta do mundo" to "Everest", "qual o maior oceano do mundo?" to "Pacífico", "quantos planetas existem no sistema solar" to "oito",
            "quem foi o primeiro homem a pisar na lua?" to "Armstrong", "em que ano o homem pisou na Lua?" to "1969", "quem foi o primeiro presidente do Brasil?" to "Deodoro", "quantas letras tem o alfabeto?" to "26",
            "quantos jogadores tem um time de futebol?" to "onze", "qual o maior animal terrestre?" to "elefante", "qual o menor estado brasileiro?" to "Sergipe", "quantos países existem no mundo?" to "193",
        )) {
            val a = answers(never, local = true).ask(Question(question), Lang.PT, now)
            assertTrue("$question: ${a.text}", wanted in a.text)
            assertTrue(a.sources.single().url.startsWith("https://pt.wikipedia.org/wiki/"))
        }
    }

    @Test fun listNeedsTheWholeQuestion() {
        for (q in listOf("qual o maior país do mundo em PIB?", "qual o maior país da África?", "qual a maior cidade do mundo?", "quantos ossos tem um cachorro?", "quantos ossos tem a mão?", "quantos estados tem a Índia?",
            "qual o maior animal do Brasil?", "qual o segundo maior país do mundo?", "qual o maior planeta fora do sistema solar?", "quantos dentes tem um tubarão?", "quem foi o primeiro presidente dos Estados Unidos?",
            "qual a distância da Terra a Marte?", "quantos estados tem o Brasil e quais são?", "qual o maior rio do Brasil?", "por que a Rússia é o maior país do mundo?", "quantos planetas têm anéis no sistema solar?", "quantas regiões tem a Itália?"))
            assertNull(q, Known.answer(q))
        assertNull(Known.answer("what is the largest country in the world?"))
    }

    @Test fun knowsLandmarkDates() {
        for ((question, wanted) in listOf(
            "quando foi a independência do Brasil?" to "7 de setembro de 1822", "Em que ano o Brasil ficou independente?" to "1822", "qual a data da independência do Brasil?" to "7 de setembro",
            "em que ano acabou a escravidão?" to "1888", "quando a escravidão foi abolida no Brasil" to "1888", "quando foi a proclamação da República?" to "1889", "que dia o homem pisou na lua?" to "1969",
            "quando foi descoberto o Brasil?" to "1500", "quando o muro de Berlim caiu?" to "1989", "quando foram os ataques de 11 de setembro?" to "2001", "quando foi o ataque às torres gêmeas?" to "2001",
            "quando foi a segunda guerra mundial?" to "1939 a 1945", "quando terminou a ditadura militar no Brasil?" to "1985", "de quando é a constituição brasileira?" to "1988",
        )) {
            // a frase inteira, do jeito que a pessoa diz, precisa chegar aqui como pergunta
            assertEquals(question, Kind.SEARCH, Sorter.kind(question, false))
            val a = answers(never, local = true).ask(Question(question), Lang.PT, now)
            assertTrue("$question: ${a.text}", wanted in a.text)
        }
        for (q in listOf("quando foi a independência de Portugal?", "quando foi a independência?", "quando acabou a escravidão nos Estados Unidos?", "quando acabou a ditadura no Chile?", "quando foi a proclamação da república em Portugal?",
            "quando foi a primeira constituição do Brasil?", "quando foi o golpe militar no Chile?", "quando começa o real madrid?", "por que o Titanic afundou?", "onde o Titanic afundou?", "quem estava na semana de arte moderna?",
            "quando começou a segunda guerra mundial?", "quando foi a bomba de Nagasaki?", "quando é o feriado da independência do Brasil?"))
            assertNull(q, Known.answer(q))
    }

    @Test fun explainsCommonWhys() {
        for ((question, wanted) in listOf(
            "Por que o céu é azul?" to "espalha", "porque o mar é salgado" to "rios", "por que as folhas das árvores são verdes?" to "clorofila", "por que a gente sonha?" to "REM", "por que bocejamos?" to "Ainda não há acordo",
            "como os aviões voam?" to "sustentação", "como se forma o arco-íris?" to "gotas", "o que causa as marés?" to "Lua", "o que causa os terremotos?" to "placas", "por que existem as estações do ano?" to "inclinado",
            "como funciona o micro-ondas?" to "água", "como acontece um eclipse lunar?" to "sombra", "por que Plutão deixou de ser planeta?" to "2006", "como os dinossauros morreram?" to "asteroide", "por que chove?" to "vapor",
            "por que temos soluço?" to "diafragma", "por que anoitece?" to "gira", "como as abelhas fazem mel?" to "néctar", "por que os navios não afundam?" to "empuxo", "como funcionam as vacinas?" to "imunológico",
        )) {
            assertEquals(question, Kind.SEARCH, Sorter.kind(question, false))
            val a = answers(never, local = true).ask(Question(question), Lang.PT, now)
            assertTrue("$question: ${a.text}", wanted in a.text)
        }
        for (q in listOf("por que o céu de Marte é vermelho?", "por que o mar é azul?", "por que o Mar Morto é salgado?", "por que as folhas caem?", "por que o gato mia?", "como fazer um avião de papel?", "por que o avião caiu?", "por que não chove?",
            "por que não chove em Recife?", "como fazer mel?", "por que a vacina dói?", "por que existe?", "por que existe vida na Terra?", "por que eu estou triste?", "como funciona um eclipse?", "por que a cebola faz chorar?", "quando chove?", "por que o Titanic afundou?"))
            assertNull(q, Known.answer(q))
    }

    @Test fun knowsDailyThings() {
        for ((question, wanted) in listOf(
            "Quantas cordas tem um violão?" to "seis", "quantas cordas o violino tem?" to "quatro", "quantas semanas tem um ano?" to "52", "quantos segundos tem em um dia?" to "86.400", "quantas cores tem o arco-íris?" to "sete",
            "quais são as cores do arco-íris?" to "anil", "quantas peças tem um jogo de xadrez?" to "32", "quantas casas tem o tabuleiro de xadrez?" to "64", "quantos jogadores tem um time de vôlei?" to "seis", "quanto tempo dura uma gravidez?" to "nove meses",
            "quanto tempo dura a gestação de um elefante?" to "dois anos", "a que temperatura a água ferve?" to "100", "a água congela a quantos graus?" to "zero", "qual a velocidade do som?" to "343", "quantos municípios tem o Brasil?" to "5.571",
            "quantos municípios tem Minas Gerais?" to "853", "quem foi o pai de Dom Pedro II?" to "Pedro I ", "quem escreveu o hino nacional brasileiro?" to "Duque-Estrada", "quem escreveu a letra do hino nacional?" to "Duque-Estrada", "qual foi a primeira capital do Brasil?" to "Salvador",
            "o que significa a sigla ONU?" to "Nações Unidas", "o que quer dizer SUS?" to "Único", "qual o significado da sigla INSS?" to "Seguro Social", "o que é a sigla CEP?" to "Postal", "o que significa o DNA?" to "desoxirribonucleico",
            "quem ganhou a copa de 1994?" to "o Brasil", "quem ganhou a copa de 94?" to "o Brasil", "quem foi o campeão da copa do mundo de 2022?" to "a Argentina", "que país ganhou a copa de 2014?" to "a Alemanha", "qual seleção venceu a copa do mundo de 1998?" to "a França",
            "quem ganhou a copa de 1942?" to "Não houve", "quantas copas o Brasil ganhou?" to "cinco", "em que anos o Brasil ganhou a copa?" to "1970", "quantas copas do mundo o Brasil tem?" to "cinco", "quantas vezes o Brasil foi campeão do mundo?" to "2002",
        )) {
            assertEquals(question, Kind.SEARCH, Sorter.kind(question, false))
            val a = answers(never, local = true).ask(Question(question), Lang.PT, now)
            assertTrue("$question: ${a.text}", wanted in a.text)
        }
        for (q in listOf("quem ganhou a copa do Brasil de 2002?", "quem ganhou a copa feminina de 2019?", "quem ganhou a copa de 2023?", "quem ganhou a copa?", "quem ganhou a copa América de 2022?", "quem ganhou a copa de 2030?", "quem perdeu a copa de 1950?",
            "quantas copas a Alemanha ganhou?", "quantas copas do Brasil o Flamengo ganhou?", "quando o Brasil ganhou a copa América?", "o que é a ONU?", "o que é DNA?", "o que significa sonhar com cobra?", "o que significa SUS em latim?", "o que significa onda?",
            "quantos jogadores tem o Flamengo?", "quantas cordas tem um navio?", "quantos municípios tem a Bahia?", "quantos dias tem fevereiro?", "quanto tempo dura uma gravidez de cachorro?", "quantos anos tem o Brasil?", "qual a primeira capital de Goiás?",
            "quem foi o pai de Dom Pedro I?", "qual a velocidade do som na água?", "a que temperatura o ferro derrete?", "quais são as cores da bandeira da Itália?", "quanto tempo dura um jogo de basquete?", "como ferver a água?", "quantas horas tem um mês?"))
            assertNull(q, Known.answer(q))
    }

    // um fato não pode esconder outro, e nada vai para a tela sem fonte
    @Test fun everyFactIsShortAndHasASource() {
        for (fact in Known.FACTS) assertTrue(fact.text, fact.text.length in 15..260 && fact.text.endsWith(".") && fact.article.isNotBlank())
    }

    @Test fun onlyShowsWhatLooksLikeAnAnswer() {
        fun shows(q: String, title: String, text: String) = Direct.answers(q, page(title, text), text)
        assertFalse(shows("por que o céu é azul?", "Céu Azul", "Céu Azul é um município brasileiro localizado na região oeste do estado do Paraná."))
        assertTrue(shows("por que o céu é azul?", "Céu", "O céu é azul devido à dispersão da luz."))
        assertFalse(shows("quanto pesa um elefante?", "Elefante", "Elefantes são grandes mamíferos. São reconhecidas três espécies."))
        assertTrue(shows("quanto pesa um elefante?", "Elefante", "Elefantes são grandes mamíferos que pesam até 6 toneladas."))
        assertFalse(shows("quantos municípios tem Minas Gerais?", "Minas Gerais", "Minas Gerais é uma das 27 unidades federativas do Brasil."))
        assertTrue(shows("quantos municípios tem Minas Gerais?", "Minas Gerais", "O estado tem 853 municípios."))
        assertTrue(shows("qual a montanha mais alta do Japão?", "Monte Fuji", "O monte Fuji é um vulcão. É a montanha mais alta do Japão."))
        assertFalse(shows("qual a montanha mais alta do Chile?", "Monte Fuji", "É a montanha mais alta do Japão."))
        assertFalse(shows("qual o maior país do mundo?", "Lista das maiores aeronaves do mundo", "Esta é uma lista das maiores aeronaves do mundo."))
        assertFalse(shows("quem inventou o rádio?", "Rádio", "Rádio é a tecnologia de comunicação por ondas."))
        assertFalse(shows("como fazer bolo?", "Bolo", "Bolo é um alimento à base de massa."))
        assertFalse(shows("quem inventou a lâmpada?", "Aimé Argand", "Físico suíço. Inventou a lâmpada de Argand."))
        assertTrue(shows("como funciona um motor elétrico?", "Motor elétrico", "Um motor elétrico transforma energia elétrica em movimento."))
        assertTrue(shows("o que é DNA?", "Ácido desoxirribonucleico", "Ácido desoxirribonucleico (DNA) é um polímero."))
        assertTrue(shows("quem foi Tiradentes?", "Tiradentes", "Joaquim José da Silva Xavier, conhecido como Tiradentes."))
        assertTrue(shows("onde fica o Taj Mahal?", "Taj Mahal", "O Taj Mahal é um mausoléu situado em Agra, na Índia."))
        assertTrue(shows("quando foi a proclamação da república?", "Proclamação da República do Brasil", "Golpe ocorrido em 15 de novembro de 1889."))
        assertFalse(shows("quando foi a proclamação da república?", "Buzz Aldrin", "Nascido em 20 de janeiro de 1930."))
    }

    @Test fun saysWhenThereIsNoDirectAnswer() {
        val phone = Phone(hasWiki = true, pages = listOf(page("Mar Azul", "Mar Azul é um município do litoral.")))
        val sky = answers(never, phone, local = true).ask(Question("por que o mar é azul?"), Lang.PT, now)
        assertTrue(sky.text, sky.text.startsWith("Não encontrei uma resposta direta") && "município" !in sky.text && "Mar Azul" !in sky.text)
        assertTrue(sky.sources.isEmpty())
        val elephant = answers(never, Phone(hasWiki = true, pages = listOf(page("Elefante", "Elefantes são grandes mamíferos."))), local = true).ask(Question("quanto pesa um elefante?"), Lang.PT, now)
        assertTrue(elephant.text, elephant.text.startsWith("Não encontrei uma resposta direta") && "\"Elefante\"" in elephant.text)
        assertEquals(1, elephant.sources.size)
        // com o modelo, quem julga é ele
        assertEquals("Resposta do modelo.", answers(never, Phone(true, true, phone.pages), local = true).ask(Question("por que o mar é azul?"), Lang.PT, now).text)
    }

    @Test fun refusedIsNotBusy() {
        fun text(result: HttpResult) = answers({ _, _, _ -> result }).ask(Question("o que é inflação?"), Lang.PT, now).text
        for (code in listOf(400, 403, 404)) text(HttpResult(code, "")).let { assertTrue(it, "código $code" in it && "ocupada" !in it && "internet" !in it) }
        assertTrue("badvalue" in text(HttpResult(200, """{"error":{"code":"badvalue"}}""")))
        for (busy in listOf(HttpResult(429, ""), HttpResult(503, ""), HttpResult(200, """{"error":{"code":"ratelimited"}}"""))) assertTrue("ocupada" in text(busy))
    }
}
