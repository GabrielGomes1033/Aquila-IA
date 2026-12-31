package ai.aquila.celular

/**
 * Superlativos, quantidades e datas marcantes que não mudam ou quase não mudam, e que a busca da Wikipédia não acha ("qual o maior país do mundo?").
 * Cada resposta foi conferida no artigo indicado. Não ponha aqui o que muda: cargos, recordes de esporte, prédios, número de luas.
 * A pergunta inteira precisa combinar: "o maior país do mundo em população" não é "o maior país do mundo". Só em português.
 */
object Known {
    class Fact(pattern: String, val text: String, val article: String) { val regex = Regex("^$LEAD(?:$pattern)$") }

    private const val LEAD = "(?:(?:e|aquila|me (?:diz|diga|fala|fale)|(?:voce |vc )?sabe(?: me dizer)?) )*"
    private const val WHICH = "(?:(?:qual|quais|que)(?: (?:e|sao|foi))? )?(?:o |a |os |as )?"
    private const val WORLD = "(?: (?:do|no) mundo| (?:do|no) planeta(?: terra)?| da terra| que existe| existente)"
    private const val SUN = "(?: do (?:nosso )?sistema solar)"
    private const val BODY = "(?: d[oe] (?:corpo(?: humano)?|ser humano))"
    private const val BR = "(?: (?:do|no) brasil| brasileir[oa])"
    private const val HAS = "(?: (?:tem|ha|existem|sao|possui|possuem|formam|compoem))"
    private const val SIZE = "(?: em (?:area|tamanho|extensao|territorio)(?: territorial)?)?"

    private fun which(pattern: String, text: String, article: String) = Fact(WHICH + pattern, text, article)

    private const val THE_BR = "o brasil"

    /** [event] ("independência do brasil") e [clause], a mesma pergunta com verbo ("o brasil ficou independente"). */
    private fun date(event: String, clause: String, text: String, article: String) = Fact(
        "(?:(?:quando|(?:em |de )?que (?:ano|dia|data)|de quando)(?: (?:foi|foram|e|aconteceu|ocorreu|aconteceram))?|(?:qual (?:e |foi )?)?a data)(?: d?[ao]s?)? (?:$event)|" +
            "(?:quando|(?:em )?que (?:ano|dia|data))(?: foi que| e que)? (?:$clause)", text, article)

    val FACTS = listOf(
        // o mundo
        which("(?:maior pais|pais (?:mais extenso|maior))$WORLD$SIZE", "O maior país do mundo em área é a Rússia.", "Rússia"),
        which("(?:menor pais|pais menor)$WORLD$SIZE", "O menor país do mundo é o Vaticano.", "Vaticano"),
        which("(?:pais (?:mais populoso|com (?:mais|maior) (?:gente|pessoas|habitantes|populacao))|maior pais$WORLD em (?:populacao|numero de habitantes))$WORLD?", "O país mais populoso do mundo é a Índia.", "Índia"),
        which("(?:maior continente|continente maior)$WORLD?$SIZE", "O maior continente é a Ásia.", "Ásia"),
        which("(?:menor continente|continente menor)$WORLD?$SIZE", "O menor continente é a Oceania.", "Oceania"),
        which("(?:maior|mais profundo) oceano$WORLD?|${WHICH}oceano (?:maior|mais profundo)$WORLD?", "O maior e mais profundo oceano é o Pacífico.", "Oceano Pacífico"),
        which("(?:menor oceano|oceano menor)$WORLD?", "O menor oceano é o Ártico.", "Oceano Ártico"),
        which("(?:lugar|ponto|local) mais (?:profundo|fundo) (?:do (?:oceano|mar|mundo|planeta)|dos (?:oceanos|mares)|da terra)", "O lugar mais profundo dos oceanos é a Fossa das Marianas, no Pacífico.", "Fossa das Marianas"),
        which("(?:montanha|monte|pico|ponto) mais alt[oa]$WORLD|${WHICH}maior montanha$WORLD", "A montanha mais alta do mundo é o Everest, com cerca de 8.849 metros acima do nível do mar.", "Monte Evereste"),
        which("(?:maior rio|rio (?:mais (?:longo|comprido|extenso)|maior))$WORLD(?: em extensao)?", "O Nilo e o Amazonas disputam o título de rio mais longo do mundo: depende de como se mede. Em volume de água, o maior é o Amazonas.", "Rio Amazonas"),
        which("(?:rio (?:mais caudaloso|com (?:mais|maior volume de) agua)|maior rio)$WORLD(?: em (?:volume(?: de agua)?|vazao))", "O maior rio do mundo em volume de água é o Amazonas.", "Rio Amazonas"),
        which("(?:maior deserto|deserto maior)$WORLD", "O maior deserto do mundo é a Antártida, que é um deserto gelado. O maior deserto quente é o Saara.", "Deserto do Saara"),
        which("maior deserto quente$WORLD?", "O maior deserto quente do mundo é o Saara.", "Deserto do Saara"),
        which("(?:maior ilha|ilha maior)$WORLD", "A maior ilha do mundo é a Groenlândia.", "Groenlândia"),
        which("(?:maior lago|lago maior)$WORLD", "O maior lago do mundo é o mar Cáspio, que é salgado, apesar do nome.", "Mar Cáspio"),
        which("lago mais (?:profundo|fundo)$WORLD", "O lago mais profundo do mundo é o Baikal, na Rússia.", "Lago Baikal"),
        which("(?:cachoeira|cascata|queda d.? ?agua|catarata) mais alta$WORLD|${WHICH}maior (?:cachoeira|cascata|queda d.? ?agua)$WORLD", "A queda d'água mais alta do mundo é o Salto Ángel, na Venezuela.", "Salto Ángel"),
        which("maior floresta tropical$WORLD", "A maior floresta tropical do mundo é a Amazônia.", "Floresta Amazônica"),
        // os animais
        which("(?:maior (?:animal|mamifero|baleia|bicho)|(?:animal|bicho) maior|animal mais pesado)$WORLD", "O maior animal do mundo é a baleia-azul.", "Baleia-azul"),
        which("maior (?:animal|mamifero|bicho) terrestre$WORLD?", "O maior animal terrestre é o elefante-africano.", "Elefante-da-savana"),
        which("(?:animal|bicho) mais (?:rapido|veloz)$WORLD", "O animal mais rápido do mundo é o falcão-peregrino, quando mergulha no ar. Em terra, é o guepardo.", "Falcão-peregrino"),
        which("(?:animal|bicho|mamifero) terrestre mais (?:rapido|veloz)$WORLD?|${WHICH}(?:animal|bicho|mamifero) mais (?:rapido|veloz) em terra", "O animal terrestre mais rápido é o guepardo.", "Acinonyx jubatus"),
        which("(?:ave|passaro) mais (?:rapid[oa]|veloz)$WORLD", "A ave mais rápida do mundo é o falcão-peregrino.", "Falcão-peregrino"),
        which("maior (?:ave|passaro)$WORLD", "A maior ave do mundo é o avestruz.", "Avestruz-comum"),
        which("menor (?:ave|passaro)$WORLD", "A menor ave do mundo é o beija-flor-abelha, de Cuba.", "Mellisuga helenae"),
        which("maior peixe$WORLD", "O maior peixe do mundo é o tubarão-baleia.", "Tubarão-baleia"),
        which("maior (?:felino|gato selvagem)$WORLD", "O maior felino do mundo é o tigre.", "Tigre"),
        which("maior reptil$WORLD", "O maior réptil do mundo é o crocodilo-de-água-salgada.", "Crocodilo-de-água-salgada"),
        which("maior roedor$WORLD", "O maior roedor do mundo é a capivara.", "Capivara"),
        which("maior primata$WORLD", "O maior primata do mundo é o gorila.", "Gorila"),
        Fact("quant[ao]s (?:patas|pernas|pes) (?:tem|possui) (?:uma |a )?aranha|quantas (?:patas|pernas) a aranha tem", "A aranha tem oito patas.", "Aranha"),
        Fact("quant[ao]s (?:patas|pernas|pes) (?:tem|possui) (?:um |o )?inseto|quantas (?:patas|pernas) o inseto tem", "Os insetos têm seis patas.", "Insetos"),
        // o espaço
        which("(?:maior planeta|planeta maior)(?:$SUN)?", "O maior planeta do Sistema Solar é Júpiter.", "Júpiter (planeta)"),
        which("(?:menor planeta|planeta menor)(?:$SUN)?", "O menor planeta do Sistema Solar é Mercúrio.", "Mercúrio (planeta)"),
        which("planeta (?:(?:que )?(?:fica |esta |e )?mais (?:perto|proximo) d[oe] sol)(?:$SUN)?", "O planeta mais próximo do Sol é Mercúrio.", "Mercúrio (planeta)"),
        which("planeta (?:(?:que )?(?:fica |esta |e )?mais (?:longe|distante|afastado) d[oe] sol)(?:$SUN)?", "O planeta mais distante do Sol é Netuno.", "Netuno (planeta)"),
        which("planeta mais quente(?:$SUN)?", "O planeta mais quente do Sistema Solar é Vênus.", "Vênus (planeta)"),
        which("estrela mais (?:perto|proxima)(?: da terra| de nos)?", "A estrela mais próxima da Terra é o Sol. Depois dele, é a Proxima Centauri.", "Proxima Centauri"),
        Fact("quantos (?:sao os )?planetas$HAS?(?: (?:o|no|do)(?: nosso)? sistema solar)", "O Sistema Solar tem oito planetas: Mercúrio, Vênus, Terra, Marte, Júpiter, Saturno, Urano e Netuno.", "Sistema Solar"),
        Fact("${WHICH}distancia (?:media )?(?:entre a |d[ae] )?(?:terra (?:ate |para |a |e |)(?:a )?lua|lua (?:ate |para |a |e |)(?:a )?terra)|(?:a )?quant[oa]s?(?: quilometros)?(?: de distancia)? (?:fica|esta) a lua(?: da terra)?", "A Lua fica a cerca de 384.400 quilômetros da Terra, em média.", "Distância lunar"),
        Fact("${WHICH}distancia (?:media )?(?:entre a |entre o |d[aeo] )?(?:terra (?:ate |para |a |ao |e |)(?:o )?sol|sol (?:ate |para |a |e |)(?:a )?terra)", "A Terra fica a cerca de 150 milhões de quilômetros do Sol, em média.", "Sol"),
        Fact("${WHICH}idade d[ao] (?:planeta )?terra|quantos anos tem (?:a|o planeta) terra", "A Terra tem cerca de 4,5 bilhões de anos.", "Terra"),
        Fact("${WHICH}idade do universo|quantos anos tem o universo", "O universo tem cerca de 13,8 bilhões de anos.", "Universo"),
        Fact("${WHICH}velocidade da luz(?: no vacuo)?", "A velocidade da luz no vácuo é de 299.792.458 metros por segundo, quase 300 mil quilômetros por segundo.", "Velocidade da luz"),
        // o corpo
        which("(?:maior|mais (?:longo|comprido)) osso$BODY?|${WHICH}osso (?:maior|mais (?:longo|comprido))$BODY?", "O maior osso do corpo humano é o fêmur, na coxa.", "Fêmur"),
        which("(?:menor osso|osso menor)$BODY?", "O menor osso do corpo humano é o estribo, no ouvido.", "Estribo (osso)"),
        which("(?:maior orgao|orgao maior)$BODY?", "O maior órgão do corpo humano é a pele.", "Pele humana"),
        Fact("quantos ossos$HAS (?:n?o |um )?(?:corpo(?: humano)?|ser humano|adulto|esqueleto(?: humano)?|pessoa)(?: adult[oa])?|quantos ossos (?:nos |a gente |o corpo(?: humano)? |uma pessoa )(?:temos|tem)|quantos ossos temos", "Um adulto tem 206 ossos. O bebê nasce com mais, e alguns se unem com o crescimento.", "Esqueleto humano"),
        Fact("quantos dentes (?:tem|possui) (?:um |uma |o |a )?(?:adulto|pessoa(?: adulta)?|ser humano|boca)|quantos dentes (?:um adulto|uma pessoa|o ser humano) tem|quantos dentes temos", "Um adulto tem 32 dentes, contando os quatro do siso.", "Dente permanente"),
        Fact("quantos cromossomos (?:tem|possui) (?:um |o )?(?:ser humano|humano|corpo humano)|quantos cromossomos (?:o ser humano tem|temos)", "O ser humano tem 46 cromossomos, em 23 pares.", "Cromossomo"),
        // o Brasil
        which("(?:maior estado|estado maior)$BR$SIZE", "O maior estado do Brasil em área é o Amazonas.", "Amazonas"),
        which("(?:menor estado|estado menor)$BR$SIZE", "O menor estado do Brasil em área é Sergipe.", "Sergipe"),
        which("estado (?:mais populoso|com (?:mais|maior) (?:gente|pessoas|habitantes|populacao))$BR", "O estado mais populoso do Brasil é São Paulo.", "São Paulo (estado)"),
        which("(?:maior cidade|cidade (?:maior|mais populosa))$BR(?: em populacao)?", "A maior cidade do Brasil em população é São Paulo.", "São Paulo"),
        which("(?:maior bioma|bioma maior)$BR", "O maior bioma do Brasil é a Amazônia.", "Amazônia"),
        Fact("quantos (?:sao os )?estados$HAS?(?: (?:o|no|do) brasil)|quantos estados o brasil tem", "O Brasil tem 26 estados e o Distrito Federal.", "Unidades federativas do Brasil"),
        Fact("quantas (?:sao as )?regioes$HAS?(?: (?:o|no|do) brasil)|quantas regioes o brasil tem", "O Brasil tem cinco regiões: Norte, Nordeste, Centro-Oeste, Sudeste e Sul.", "Regiões do Brasil"),
        // outras contagens
        Fact("quantos (?:sao os )?estados$HAS?(?: (?:os|nos|dos) (?:estados unidos|eua))", "Os Estados Unidos têm 50 estados.", "Estados Unidos"),
        Fact("quantos (?:sao os )?paises$HAS?(?: o| no| do)?(?: mundo| planeta)?", "A ONU tem 193 países-membros. O total muda conforme quem é reconhecido como país.", "Organização das Nações Unidas"),
        Fact("quantos (?:sao os )?continentes$HAS?(?: (?:o|no|do) (?:mundo|planeta))?", "Depende de como se divide. O modelo mais comum no Brasil tem seis continentes, com a América inteira como um só; outros contam sete.", "Continente"),
        Fact("quantos (?:sao os )?oceanos$HAS?(?: (?:o|no|do) (?:mundo|planeta))?", "São cinco oceanos: Pacífico, Atlântico, Índico, Antártico e Ártico.", "Oceano"),
        Fact("quantos dias (?:tem|ha) (?:um |o |em um |no )?ano bissexto", "Um ano bissexto tem 366 dias.", "Ano bissexto"),
        Fact("quantos jogadores (?:tem|ha|jogam|sao)(?: em| n?o|)?(?: um| cada|) (?:time|equipe)(?: de futebol)", "Um time de futebol joga com onze jogadores, contando o goleiro.", "Futebol"),
        Fact("quantas letras (?:tem|ha n)?(?: )?o (?:nosso )?alfabeto(?: portugues| brasileiro)?", "O alfabeto da língua portuguesa tem 26 letras.", "Alfabeto português"),
        // os primeiros
        Fact("quem foi (?:o |a )?(?:primeir[oa] (?:homem|pessoa|astronauta|ser humano) (?:a )?(?:pisar|pisou|andar|que pisou) na lua)", "O primeiro homem a pisar na Lua foi Neil Armstrong, em julho de 1969.", "Neil Armstrong"),
        Fact("(?:quando|(?:em )?que (?:ano|dia)) (?:foi que )?(?:o homem|o ser humano) (?:pisou|chegou|foi) (?:n?a|pela primeira vez na) lua(?: pela primeira vez)?", "O homem pisou na Lua pela primeira vez em julho de 1969, na missão Apollo 11.", "Apollo 11"),
        Fact("quem foi (?:o |a )?(?:primeir[oa] (?:homem|pessoa|astronauta|ser humano|cosmonauta) (?:a )?(?:ir|viajar|chegar|que foi|no)(?: ao| no| para o| pelo)? ?espaco)", "O primeiro ser humano a viajar ao espaço foi Iuri Gagarin, em 1961.", "Iuri Gagarin"),
        Fact("quem foi (?:a )?primeira mulher (?:a )?(?:ir|viajar|chegar|que foi|no)(?: ao| no| para o| pelo)? ?espaco", "A primeira mulher a viajar ao espaço foi Valentina Tereshkova, em 1963.", "Valentina Tereshkova"),
        Fact("quem foi (?:o )?primeiro presidente (?:do brasil|brasileiro|da republica)", "O primeiro presidente do Brasil foi Deodoro da Fonseca.", "Deodoro da Fonseca"),
        Fact("quem foi (?:a )?primeira (?:presidente|presidenta|mulher presidente) (?:do brasil|brasileira)", "A primeira mulher a presidir o Brasil foi Dilma Rousseff.", "Dilma Rousseff"),
        // datas marcantes do Brasil
        date("descobrimento do brasil|chegada dos portugueses(?: ao brasil)?", "$THE_BR (?:foi )?descoberto|(?:foi )?descoberto o brasil|(?:pedro alvares )?cabral (?:chegou ao|descobriu o) brasil|os portugueses chegaram ao brasil",
            "A chegada de Pedro Álvares Cabral ao Brasil, chamada de descobrimento, foi em 22 de abril de 1500.", "Descoberta do Brasil"),
        date("(?:proclamacao da )?independencia do brasil|grito do ipiranga", "$THE_BR (?:ficou|se tornou|virou) independente|$THE_BR (?:conseguiu|conquistou|proclamou|declarou) a independencia|(?:foi )?proclamada a independencia do brasil",
            "A independência do Brasil foi proclamada em 7 de setembro de 1822.", "Independência do Brasil"),
        date("(?:abolicao|fim) da (?:escravidao|escravatura)(?: no brasil)?|(?:assinatura da )?lei aurea", "(?:a escravidao |a escravatura )?(?:acabou|terminou|foi abolida)(?: a escravidao| a escravatura)?(?: no brasil)?|a escravidao no brasil (?:acabou|terminou|foi abolida)|a lei aurea foi assinada|foi assinada a lei aurea|a princesa isabel assinou a lei aurea",
            "A escravidão foi abolida no Brasil em 13 de maio de 1888, com a Lei Áurea.", "Lei Áurea"),
        date("proclamacao da republica(?: (?:do|no) brasil| brasileira)?", "(?:foi )?proclamada a republica(?: no brasil)?|a republica foi proclamada(?: no brasil)?|$THE_BR (?:virou|se tornou) (?:uma )?republica",
            "A República foi proclamada no Brasil em 15 de novembro de 1889.", "Proclamação da República do Brasil"),
        date("(?:inauguracao|fundacao) (?:da cidade )?de brasilia", "(?:a cidade de )?brasilia foi (?:inaugurada|fundada)|(?:foi )?(?:inaugurada|fundada) (?:a cidade de )?brasilia",
            "Brasília foi inaugurada em 21 de abril de 1960.", "Brasília"),
        date("(?:golpe (?:militar|de estado) (?:no brasil|de 1964|de 64)|golpe militar|golpe de (?:19)?64)", "(?:comecou|iniciou) a ditadura(?: militar)?(?: no brasil| brasileira)?|a ditadura(?: militar)?(?: no brasil| brasileira)? comecou",
            "O golpe militar no Brasil foi em 1964, entre 31 de março e 1º de abril, e deu início à ditadura.", "Golpe de Estado no Brasil em 1964"),
        date("fim da ditadura(?: militar)?(?: no brasil| brasileira)?", "(?:acabou|terminou) a ditadura(?: militar)?(?: no brasil| brasileira)?|a ditadura(?: militar)?(?: no brasil| brasileira)? (?:acabou|terminou)",
            "A ditadura militar no Brasil terminou em 15 de março de 1985.", "Ditadura militar brasileira"),
        date("semana de arte moderna(?: de (?:19)?22)?", "(?:aconteceu|ocorreu) a semana de arte moderna", "A Semana de Arte Moderna foi em fevereiro de 1922, em São Paulo.", "Semana de Arte Moderna"),
        date("(?:promulgacao da )?(?:atual )?constituicao (?:atual |federal )?(?:do brasil|brasileira|de 1988|de 88)(?: atual)?|constituicao federal", "a constituicao(?: federal)?(?: atual)?(?: do brasil| brasileira)? foi (?:promulgada|feita|criada)|foi promulgada a constituicao(?: federal)?(?: do brasil| brasileira)?",
            "A Constituição atual do Brasil foi promulgada em 5 de outubro de 1988.", "Constituição brasileira de 1988"),
        date("(?:chegada|vinda) da (?:familia real|corte)(?: portuguesa)?(?: (?:ao|para o) brasil)?", "a (?:familia real|corte)(?: portuguesa)? (?:chegou ao|veio para o|veio ao) brasil",
            "A família real portuguesa chegou ao Brasil em janeiro de 1808.", "Transferência da corte portuguesa para o Brasil"),
        date("(?:inicio|criacao|lancamento) do (?:plano )?real|plano real", "(?:comecou|surgiu) o (?:plano )?real|o (?:plano )?real (?:comecou|surgiu|foi criado|foi lancado|entrou em circulacao)", "O real começou a circular em 1º de julho de 1994, como parte do Plano Real.", "Plano Real"),
        // datas marcantes do mundo
        date("queda do muro de berlim", "(?:caiu|derrubaram|foi derrubado) o muro de berlim|o muro de berlim (?:caiu|foi derrubado)", "O Muro de Berlim caiu em 9 de novembro de 1989.", "Muro de Berlim"),
        date("(?:queda|tomada) da bastilha", "(?:caiu|tomaram) a bastilha|a bastilha (?:caiu|foi tomada)", "A Bastilha foi tomada em 14 de julho de 1789, no começo da Revolução Francesa.", "Tomada da Bastilha"),
        date("revolucao francesa", "(?:aconteceu|ocorreu) a revolucao francesa", "A Revolução Francesa foi de 1789 a 1799.", "Revolução Francesa"),
        date("(?:descobrimento|descoberta) da america|chegada de (?:cristovao )?colombo(?: a america)", "(?:cristovao )?colombo (?:chegou a|descobriu a) america|a america foi descoberta|foi descoberta a america", "Cristóvão Colombo chegou à América em 12 de outubro de 1492.", "Cristóvão Colombo"),
        date("(?:declaracao de )?independencia (?:dos estados unidos|dos eua|americana)", "os (?:estados unidos|eua) (?:ficaram|se tornaram) independentes|os (?:estados unidos|eua) (?:declararam|conquistaram) a independencia", "Os Estados Unidos declararam a independência em 4 de julho de 1776.", "Declaração da Independência dos Estados Unidos"),
        date("(?:ataques?|atentados?|queda)(?: terroristas?)? (?:(?:a|d)?as torres gemeas|(?:de|do) (?:11|onze) de setembro)", "(?:cairam|atacaram) as torres gemeas|as torres gemeas (?:cairam|foram (?:atacadas|derrubadas))", "Os ataques às Torres Gêmeas foram em 11 de setembro de 2001.", "Ataques de 11 de setembro de 2001"),
        date("naufragio do titanic", "(?:o )?titanic (?:afundou|naufragou)|(?:afundou|naufragou) o titanic", "O Titanic afundou na madrugada de 15 de abril de 1912.", "RMS Titanic"),
        date("(?:acidente|desastre|explosao)(?: nuclear)? (?:de|em) chernobyl", "(?:aconteceu|ocorreu) o (?:acidente|desastre) (?:de|em) chernobyl|chernobyl explodiu|explodiu chernobyl", "O acidente nuclear de Chernobyl foi em 26 de abril de 1986.", "Acidente nuclear de Chernobil"),
        date("(?:fim|queda|dissolucao) da (?:uniao sovietica|urss)", "(?:acabou|terminou) a (?:uniao sovietica|urss)|a (?:uniao sovietica|urss) (?:acabou|terminou|caiu|se dissolveu)", "A União Soviética foi dissolvida em 26 de dezembro de 1991.", "Dissolução da União Soviética"),
        date("revolucao russa", "(?:aconteceu|ocorreu) a revolucao russa", "A Revolução Russa foi em 1917.", "Revolução Russa de 1917"),
        date("(?:lancamento da )?bomba(?: atomica)? (?:de|em) hiroshima|bombardeio de hiroshima", "(?:foi )?(?:lancada|lancaram|jogaram|jogada) a bomba(?: atomica)? (?:de|em) hiroshima|a bomba(?: atomica)? (?:de|em) hiroshima foi (?:lancada|jogada)", "A bomba atômica foi lançada sobre Hiroshima em 6 de agosto de 1945. A de Nagasaki veio três dias depois.", "Bombardeamentos atômicos de Hiroshima e Nagasaki"),
        date("(?:criacao|fundacao) da (?:onu|organizacao das nacoes unidas)", "a onu (?:foi (?:criada|fundada)|surgiu)|(?:foi )?(?:criada|fundada) a onu|surgiu a onu", "A ONU foi criada em 24 de outubro de 1945.", "Organização das Nações Unidas"),
        date("primeira guerra mundial", "(?:aconteceu|ocorreu) a primeira guerra mundial", "A Primeira Guerra Mundial foi de 1914 a 1918.", "Primeira Guerra Mundial"),
        date("segunda guerra mundial", "(?:aconteceu|ocorreu) a segunda guerra mundial", "A Segunda Guerra Mundial foi de 1939 a 1945.", "Segunda Guerra Mundial"),
    )

    fun answer(question: String): Answer? {
        val f = fold(question).replace(Regex("[?!.,;]+"), " ").replace(Regex("\\s+"), " ").trim()
        val fact = FACTS.find { it.regex.matches(f) } ?: return null
        return Answer(fact.text, listOf(Source("Wikipédia: ${fact.article}", "https://pt.wikipedia.org/wiki/" + java.net.URLEncoder.encode(fact.article.replace(' ', '_'), "UTF-8"))), "Fato conferido na Wikipédia em dezembro de 2026.")
    }
}
