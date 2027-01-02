# AQUILA para celular

Aplicativo Android nativo (Kotlin) que funciona sozinho, sem PC nem servidor.

**Estado: as 4 etapas estão prontas.**

| Etapa | Conteúdo | Situação |
| --- | --- | --- |
| 1 | voz, abrir aplicativos, música, alarmes, timers e lembretes | pronta |
| 2 | banco local e pesquisa na internet | pronta |
| 3 | modo offline: Wikipédia e modelo pequeno | pronta |
| 4 | aprendizado dos gostos | pronta |

## Compilar e instalar

Com o celular no cabo e a depuração USB ativada, isto testa, compila e instala a edição da loja por cima da anterior:

- **Windows:** dois cliques em `Instalar no celular.cmd`. Para ter o botão na Área de Trabalho, rode uma vez
  `powershell -ExecutionPolicy Bypass -File scripts\criar-atalho.ps1`. Compila com o Android SDK do WSL (Ubuntu).
- **Linux:** `bash scripts/instalar.sh`. Precisa de Java 17 ou mais novo, Android SDK e a chave em `~/.aquila`.

Para a edição pessoal, use `-Pessoal` (Windows) ou `--pessoal` (Linux). Para só instalar o último APK, `-SemCompilar` ou
`--sem-compilar`. Para só compilar no Windows: `.\scripts\compilar.ps1`, com `-Loja` para a edição da loja.

A chave que assina o aplicativo fica em `%USERPROFILE%\.aquila`, fora do projeto, do Git e do OneDrive. **Guarde uma
cópia dessa pasta em lugar seguro**: sem ela, uma versão nova só instala apagando os dados da anterior.

Há duas edições no mesmo código: a **pessoal**, com as chaves da Groq e da Tavily, e a **loja**, para a Play Store, que usa só o
modelo do celular com a Wikipédia e tem denúncia de respostas, política e licenças. O caminho da publicação está em
[loja/PASSO-A-PASSO.md](loja/PASSO-A-PASSO.md).

O código é livre sob a [GPL-3.0](LICENSE), exigida pela `libkiwix`.

## O que dizer

| Português | Inglês |
| --- | --- |
| abre o WhatsApp | open WhatsApp |
| toca Djavan no Spotify, pausa, próxima | play Adele on Spotify, pause, next |
| me acorda às 6 e meia de segunda a sexta | wake me up at 7:30 |
| timer de 10 minutos | set a 10 minute timer |
| me lembra de pagar a conta amanhã às 9 | remind me to call mom at 5 pm |
| quais são meus lembretes | show my reminders |
| adia o remédio 30 minutos, pula a academia dessa vez | skip the gym |
| já paguei a conta, já tomei o remédio | I already paid the bill |
| cancela o lembrete do dentista | delete the reminder to call mom |
| muda o remédio das 8 da noite para as 9 | move the dentist to 10 am |
| como está meu dia?, o que eu tenho amanhã? | how is my day? |
| quem inventou o telefone?, pesquisa de novo | who invented the telephone?, search again |
| vai chover amanhã em Curitiba? | will it rain tomorrow in London? |

O botão **PT/EN** escolhe o idioma da tela, da voz e do microfone. Escrevendo, os dois funcionam sempre.

O botão do microfone vira **Parar** durante uma pesquisa ou uma fala. A conversa continua na tela se o Android
recriar o aplicativo, mas não é guardada depois de fechar.

## Conversa, pesquisa ou ação

Cada frase é classificada no celular, na hora e sem IA. A primeira regra que serve decide:

1. **Continuação** ("outra", "cancela", "muda para às 9", "e no domingo?", "onde ele nasceu?"): completa o pedido com o assunto anterior (`Brain.followUp`, `FollowUp.kt`).
2. **Cumprimento** ("bom dia, tudo bem com você?"): resposta pronta (`Talk.kt`).
3. **Ação** (`Command.kt`) e pedidos ditos de outro jeito (`Rephrase.kt`): "me avisa às 14h da reunião" é feito na hora; "preciso acordar às 6" vira uma oferta, e nada acontece antes do "sim".
4. **Conta** ("quanto é 25 vezes 4"): feita no celular (`Calc.kt`).
5. **Conversa ou pesquisa** (`Sorter.kt`): cada sinal da frase soma pontos para um lado. **Na dúvida a AQUILA pergunta se é para pesquisar.** Começar com "pesquisa" sempre pesquisa.

**Horas:** "alarme às 3" pergunta se é da manhã ou da tarde (de 1 a 4; das 5 às 11, sem mais nada, é de manhã, e a resposta diz qual ficou).
"Às 7 e às 19" cria um lembrete com os dois horários; no alarme, o relógio do celular recebe um por vez, e a AQUILA oferece o seguinte (`WhenParser.kt`).

A conversa não é pesquisada nem salva. Quem responde é a Groq ou o modelo do celular; sem nenhum dos dois, `SmallTalk.kt` escolhe
uma resposta pronta pelo assunto. As frases de `app/src/test/resources/frases*.txt` são o teste da classificação: ao achar um erro, acrescente a frase lá.

## Voz da AQUILA

A voz da AQUILA já vem no aplicativo. Ela é feminina, animada, só fala português e é gerada dentro do celular, sem
internet (`OwnVoice.kt`). Em inglês ou se algo falhar, quem fala é a voz do Android. Em **Menu > Voz** se ajustam o ritmo e o tom, e se troca a voz do Android.

- **Música:** enquanto a AQUILA fala, o Android baixa o som dos outros aplicativos e devolve no fim (`Voice.kt`).
- **Modelo:** Canora Portuguese, voz `beatriz` (Apache-2.0), um ajuste do Kokoro-82M. É uma voz sintética, não a de uma pessoa.
- **Arquivo:** 163 MB, grande demais para o Git. O `scripts/compilar.sh` baixa o modelo completo uma vez no computador, prepara com `scripts/voz.py`, confere e põe no aplicativo. O modelo de 16 bits pronto não serve: no celular a voz sai rouca e algumas frases saem mudas. Compilado de outro jeito, o aplicativo usa a voz do Android.
- **Expressão:** `assets/voz.bin` é a `beatriz` com a metade da entonação afastada da média das vozes femininas do Kokoro, e o ritmo padrão é 1,32.
- **Texto:** `Spoken.kt` escreve números, datas, valores e siglas por extenso; `Phonemes.kt` usa o espeak-ng 1.52.0 (GPL-3.0, código em `app/src/main/cpp`) para achar os sons.

## Perfis e jeito de conversar

- Cada pessoa tem um perfil com lembretes, preferências, aprendizado e chaves próprios. Os dados de antes dos perfis ficam com o primeiro criado.
- O PIN de 5 números é opcional. Só um código derivado dele é guardado (PBKDF2). Depois de 5 erros, a espera começa em 30 segundos e dobra.
- Nome, nick, ID e conta Google levam ao mesmo perfil, e nenhum se repete entre duas pessoas do mesmo celular. Não há servidor: o nick só é único no aparelho.
- A conta Google é opcional e só identifica a pessoa. Serve para trocar um PIN esquecido sem perder dados. O Google usa a lista de contas
  do Android. A entrada com Outlook está no código, mas desligada: só aparece com `microsoft.cliente` em `loja.properties`.
- Com PIN, a AQUILA pede para entrar de novo depois de 5 minutos fora da tela. O PIN separa as pessoas dentro do aplicativo; o banco não tem cifra própria além da do Android.
- Os lembretes avisam mesmo quando outra pessoa está usando. Com mais de um perfil, o aviso diz de quem é.
- Um questionário de 8 perguntas define tom, tamanho, explicação, humor, emojis, ritmo da voz e uso do nome. As frases estão em `Style.kt`.
- O estilo muda a forma, nunca os fatos. O nome não é enviado à IA. Quem fala em se machucar recebe sempre a mesma resposta séria, com o CVV (188).

## Perguntas

**Edição da loja:** nenhuma pergunta vai para um serviço de IA, e só as previsões do tempo são salvas. A ordem é:

1. A lista de superlativos, quantidades, datas marcantes e "por quês" comuns, conferidos na Wikipédia (`Known.kt`). Funciona sem internet.
2. A ficha do artigo e o Wikidata, para perguntas de um dado só (`Facts.kt`).
3. A busca na Wikipédia, ou a Wikipédia baixada. Com o modelo do celular, ele lê os trechos e responde. Sem o modelo, o começo do
   artigo só aparece com sinal de que responde à pergunta (`Direct.kt`); senão, a AQUILA diz que não achou uma resposta direta.

**Edição pessoal:** resposta salva que ainda vale, depois a internet, com a Groq. Sem internet, usa a resposta salva e avisa a data;
se não houver, usa a lista e o modo offline.

Para medir as respostas da loja com a Wikipédia real, rode `bash scripts/medir.sh <projeto>` no WSL. As perguntas estão em
`app/src/testLoja/resources/perguntas.txt`.

| Serviço | Para quê | Chave |
| --- | --- | --- |
| Groq (`gpt-oss-20b` planeja, `gpt-oss-120b` responde) | IA, só na edição pessoal | grátis, sem cartão: https://console.groq.com/keys |
| Wikipédia | fatos | não precisa |
| Wikidata | um dado só, quando a ficha do artigo não tem (`Facts.kt`, edição da loja) | não precisa |
| Open-Meteo | tempo, sem IA | não precisa |
| Tavily | notícias, preços, só na edição pessoal | opcional, 1.000 buscas/mês: https://app.tavily.com |

- As chaves são coladas no menu, testadas no próprio serviço e cifradas pelo Android Keystore.
- Validade do que é salvo: tempo 1 hora; notícias e preços 3 horas; o resto 30 dias. "Pesquisa de novo" ignora o que está salvo.
- Só respostas com fonte são salvas. Elas saem sozinhas em até 90 dias (previsões, em 2). O menu apaga ou desliga isso.
- O texto das páginas e da IA nunca executa ações.
- Na edição pessoal, as perguntas e até duas trocas anteriores vão para a Groq; as buscas, para a Wikipédia e, com chave, a Tavily.
- Na edição da loja, só os termos de busca saem, para a Wikipédia e o Wikidata.
- Ordens que a AQUILA ainda não cumpre ("liga para a mãe", "manda mensagem") não viram pergunta e não saem do celular.
  Para pesquisar algo assim, comece com "pesquisa".

## Modo offline

No menu, baixe por Wi-Fi o modelo (Gemma 4 E2B, 2,5 GB) e uma Wikipédia em português: só introduções
(1,6 GB) ou textos completos (6,6 GB). Se as duas estiverem no celular, vale a completa.

- O download continua com o app fechado. Cada arquivo só é usado depois de conferido por SHA-256.
- O modelo sugere o artigo, a AQUILA lê os trechos e o modelo responde. Sem o modelo, ela mostra o começo do artigo, se ele parecer responder.
- Respostas offline não são salvas, porque com internet elas seriam melhores.
- **Usar só o celular** mantém perguntas e voz no aparelho, mesmo com internet. A voz só funciona se o Android
  tiver reconhecimento no aparelho e o idioma baixado; a previsão do tempo para.
- A placa gráfica é tentada primeiro; se falhar, vale o processador.

## O que ela aprende

- Só depois do seu sim, perguntado uma vez.
- Anota aplicativos abertos, músicas, alarmes, timers e previsões do tempo pedidos. Perguntas não são anotadas aqui
  (as respostas ficam em **Respostas salvas**).
- Com dois ou mais usos, vira um botão de sugestão acima do campo de texto. Pesam mais o horário, o tipo de dia e o que é recente.
- "Toca algo que eu gosto" escolhe entre as suas músicas; "o que você sabe sobre mim" mostra o resumo.
- Fica só no celular, por até 180 dias. O menu mostra tudo, apaga um a um ou tudo, e desliga o aprendizado.
- Não é treino de modelo: é uma contagem no banco local.
- "Lembra que eu não como carne" guarda o que você contar, e "o que eu não como?" responde. "Esquece que..." apaga. Só guarda quando você pede.
- "Não era isso", embaixo da última resposta, guarda a frase que ela entendeu mal. A lista fica no menu e só sai do celular
  se você tocar em **Compartilhar**. Serve para treinar as próximas versões.

## Limites

- O relógio do Android só aceita alarmes para as próximas 24 horas, ou repetidos por dia da semana.
- Tocar música é um pedido a outro aplicativo: ele decide o que toca.
- O microfone só funciona com a AQUILA na tela. Não há escuta contínua.
- O reconhecimento de voz é o do Android, que pode enviar o áudio ao Google ou à Samsung. Para usar
  sem internet, baixe o idioma nas configurações de voz do celular.
- Sem notificações, o menu avisa e o lembrete perdido fica na lista até poder ser mostrado.
- **Seus dados**, no fim do menu, diz o que sai do celular e apaga tudo de uma vez.
- O APK é a versão final assinada, para uso próprio.

## Código

Em `app/src/main/java/ai/aquila/celular`: `Command.kt` e `WhenParser.kt` entendem a frase, `Brain.kt` decide a
ação, `Reminders.kt` guarda e dispara os lembretes, `Voice.kt` ouve e fala, `OwnVoice.kt` gera a voz da AQUILA, `Answers.kt` pesquisa e responde,
`Weather.kt` faz a previsão, `SavedAnswers.kt` guarda as respostas, `Secrets.kt` cifra as chaves. `Habits.kt` anota e sugere, `Packs.kt` baixa os pacotes,
`PhoneOffline.kt` usa a Wikipédia e o modelo locais, `Article.kt` tira o texto dos artigos, `Facts.kt` lê a ficha do artigo e o Wikidata,
`Known.kt` guarda os fatos conferidos e `Direct.kt` diz se um trecho parece responder.

Bibliotecas: `libkiwix` (GPL-3.0), `espeak-ng` (GPL-3.0), `onnxruntime-android` (MIT) e `litertlm-android` (Apache-2.0). Para uso próprio não muda nada; para distribuir o
aplicativo, a GPL-3.0 exige oferecer também o código-fonte.
