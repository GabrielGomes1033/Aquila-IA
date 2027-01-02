# HANDOFF: AQUILA para celular

Documento de transferência de contexto para qualquer IA ou pessoa que assuma o projeto. Ele descreve o que foi confirmado, não o que se espera.

**Níveis de confirmação usados em todo o texto**

| Nível | Significado |
| --- | --- |
| VALIDADO | confirmado por execução: teste automatizado, medição ou uso no celular (o texto diz qual) |
| IMPLEMENTADO | existe no código, sem validação completa |
| PARCIAL | implementação incompleta |
| PENDENTE | ainda não existe |
| NÃO VERIFICADO | não foi possível confirmar |

"Auditoria" sem outra data é a de 2026-12-31. "Dono do projeto" é a pessoa que decide e aprova. As duas edições do aplicativo se chamam **loja** e **pessoal** (seção 1).

**Comece por aqui:** seções 3 (estado), 5 (erros que não devem ser repetidos), 8 (regras) e 11 (protocolo).

---

## 01. IDENTIFICAÇÃO DO PROJETO

| Campo | Valor |
| --- | --- |
| Nome | AQUILA (na Play Store: "Aquila Technology: assistente") |
| Resumo | Assistente de voz e texto para Android que funciona sozinha no celular, sem PC nem servidor próprio |
| Categoria | Aplicativo móvel, assistente pessoal |
| Objetivo principal | Executar ações do dia a dia e responder perguntas em português, com o máximo possível dentro do aparelho |
| Problema que resolve | Ter uma assistente que não dependa de computador ligado, conta obrigatória ou servidor, e que mostre de onde vem cada resposta |
| Público-alvo | Falantes de português do Brasil; o inglês é atendido em parte. A declaração sugerida para a loja é 18 anos ou mais |
| Tecnologias | Kotlin, Android Views (sem Compose), SQLite, espeak-ng (C, via NDK), ONNX Runtime, LiteRT-LM, libkiwix |
| Plataforma | Android 8.0 ou mais novo (minSdk 26, targetSdk 36), só arm64-v8a |
| Versão atual | 0.22.0 (versionCode 41), testada e instalada no celular em 2027-01-02; o dono autorizou salvar e enviar |
| Branch atual | `fix/conversa-vs-pesquisa`, igual a `main`. O código da 0.22.0 está na tag `v0.22.0`. A 0.14.6 e a 0.15.0 não têm commit próprio: estão na `v0.15.1` |
| Repositório público | endereço em `loja.properties`, campo `codigo`. A 0.22.0 é o commit "AQUILA 0.22.0", com a mesma árvore de arquivos da tag `v0.22.0` |
| Licença | GPL-3.0, exigida pela `libkiwix` |
| Última auditoria | 2026-12-31 |

**Duas edições no mesmo código (flavors do Gradle)**

| | loja | pessoal |
| --- | --- | --- |
| Identificador | `ai.aquila.assistente` | `ai.aquila.celular` |
| Destino | Play Store | uso próprio |
| Quem responde perguntas | Wikipédia e Wikidata; opcionalmente o modelo de IA baixado no celular | Groq (IA) e Tavily (busca), com chaves da própria pessoa; Wikipédia; modelo do celular |
| Extras | denúncia de respostas, política, licenças | tela para colar chaves |
| Situação | **é a edição em desenvolvimento e em uso** | compila e passa nos testes; sem uso real confirmado com as chaves |

---

## 02. OBJETIVO DO PROJETO

### Visão geral
A pessoa fala ou escreve. A AQUILA decide, com regras e sem IA, se a frase é uma ação, uma conta, uma conversa ou uma pesquisa. Ações acontecem no celular. Pesquisas trazem a resposta com a fonte. A resposta aparece na tela e é falada com uma voz própria, gerada no aparelho.

### Objetivo principal
Ser uma assistente útil e autônoma, em português, respeitando privacidade: o que sai do celular é pouco, conhecido e declarado.

### Objetivos secundários
- Funcionar sem internet, com downloads opcionais.
- Adaptar o jeito de conversar a cada pessoa.
- Ser publicada na Play Store como software livre.
- Conectar-se no futuro ao projeto AQUILA do PC, que é separado (seção 8).

### Funcionalidades esperadas e para que servem

| Funcionalidade | Finalidade |
| --- | --- |
| Abrir apps, controlar música, alarmes, timers | tarefas rápidas por voz |
| Lembretes | avisos com texto, data, repetição e vários horários |
| Perguntas | fato direto com fonte, ou trecho do artigo |
| Previsão e hora em cidades | Open-Meteo, sem IA |
| Contas | resposta exata, sem internet |
| Conversa | respostas humanas, sem virar pesquisa |
| Modo offline | Wikipédia e modelo de IA baixados |
| Perfis | separar os dados de cada pessoa do aparelho |
| Questionário de estilo | tom, tamanho, humor, ritmo da voz |
| Aprendizado de costumes | sugestões por horário, só com consentimento |

### Diferenciais técnicos
- Classificação de frases por regras, testável com uma lista de frases.
- Voz sintética própria rodando no aparelho.
- "Usar só o celular": nem perguntas nem voz saem do aparelho.
- Texto da internet ou da IA **nunca** executa ações.

### Critérios de conclusão
O dono definiu quatro etapas (voz e ações; banco e pesquisa; offline; aprendizado). As quatro foram entregues na 0.4.0. Não há critério formal de conclusão além delas. Critério prático em uso: publicação na Play Store, com os itens de `loja/PASSO-A-PASSO.md` cumpridos. PENDENTE.

---

## 03. ESTADO ATUAL DO PROJETO

### 3.1 Funcionalidades concluídas (VALIDADO)

"Testes" significa testes automatizados que passaram na auditoria. "Celular" significa uso real em um Galaxy S22 Ultra, na versão indicada. Aprovação do dono é o "funcionou" dele, sem roteiro registrado.

| # | Funcionalidade | Validação |
| --- | --- | --- |
| F01 | Abrir aplicativos, música, alarmes, timers | testes; celular, etapa 1 (2026-12-29) |
| F02 | Lembretes com repetição, vários horários e mudança posterior | testes; celular 0.12.2 e 0.13.1. Pontualidade medida na 0.14.3, com a permissão ligada: P08 |
| F03 | "Alarme às 3" pergunta manhã ou tarde | testes; celular 0.13.1, aprovado pelo dono |
| F04 | Classificação em conversa, pesquisa ou ação | testes com frases reais; celular 0.13.0 |
| F05 | Continuação do assunto ("onde ele nasceu?", "cancela") | testes; celular 0.13.0 |
| F06 | Contas no celular | testes; celular 0.12.2 |
| F07 | Previsão do tempo e hora em outras cidades | testes; celular 0.12.2 |
| F08 | Resposta direta com ficha da Wikipédia e Wikidata (loja, português, com internet) | testes; medição real; celular 0.14.0, aprovada pelo dono |
| F09 | Aviso de Wikipédia ocupada, separado de pedido recusado | só testes, com respostas simuladas |
| F10 | Voz própria embutida | celular 0.12.1 (medição de limpeza do som); em uso desde então |
| F11 | Baixar o volume de outros apps durante a fala | testes; celular 0.13.1, aprovado pelo dono |
| F12 | Perfis com nome, nick, ID, PIN opcional e conta Google | testes; celular 0.9.0 e 0.10.0 |
| F13 | Questionário de estilo e falas em três tons | testes; celular 0.9.0 |
| F14 | Aprendizado de costumes, com consentimento | testes; aceito na etapa 4 |
| F15 | Denúncia de resposta por formulário | testes; envio real a partir do celular na 0.7.1 |
| F16 | Menu rápido | celular: 0,12 s na 0.11.2, contra cerca de 1,9 s antes |
| F18 | Lista de superlativos e quantidades, também sem internet (0.14.1) | testes; medição real; celular 0.14.1, aprovada pelo dono |
| F19 | Aviso quando nenhum trecho responde, sem o modelo e em português (0.14.1) | testes; medição real; celular 0.14.1, aprovada pelo dono |
| F20 | Datas marcantes do Brasil e do mundo, também sem internet (0.14.2) | testes; medição real; celular 0.14.2, aprovada pelo dono |
| F21 | 33 explicações de "por que" e "como", também sem internet (0.14.3) | testes; medição real; celular 0.14.3, aprovada pelo dono |
| F22 | Dia a dia, 33 siglas e os campeões das 23 Copas, também sem internet (0.14.5) | testes; medição real; celular 0.14.5, aprovada pelo dono |
| F23 | Conversa que continua: lembra do assunto e da pessoa enquanto o app está aberto (0.14.6) | testes; celular 0.15.1, aprovada pelo dono |
| F24 | Rede neural própria, treinada do zero, que reconhece assunto e tom (0.15.0) | testes, duas provas e celular 0.15.1, aprovada pelo dono |
| F25 | Sabe de quem é a notícia e percebe alívio (0.16.0) | testes; celular 0.16.0, aprovada pelo dono |
| F26 | Botão "Não era isso": a pessoa marca a resposta errada, diz o que queria, e a frase fica no menu (0.17.0) | testes; celular 0.17.0 (2027-01-02); envio aprovado pelo dono |
| F27 | Memória sobre a pessoa: guarda, responde, usa e esquece o que ela pede para lembrar (0.18.0) | testes; celular 0.18.0 (2027-01-02); envio aprovado pelo dono |
| F28 | Resumo do dia: data, datas especiais, lembretes, próximo alarme e tempo (0.19.0) | testes; celular 0.19.0 (2027-01-02); envio aprovado pelo dono |
| F29 | Apagar e mudar lembretes pela conversa, com confirmação para apagar (0.20.0) | testes; celular 0.20.0 (2027-01-02); envio aprovado pelo dono |
| F30 | Botões "Feito" e "Adiar 10 min" no aviso; pular ou mudar só uma vez o que se repete (0.21.0) | testes; celular 0.21.0 (2027-01-02); envio aprovado pelo dono. Correções da 0.21.1: testes; celular 0.21.1 (2027-01-02); envio aprovado pelo dono |
| F31 | "Já fiz" tira ou pula o lembrete; "adia mais 10 minutos" sem perguntar qual (0.22.0) | testes; celular 0.22.0 (2027-01-02); envio aprovado pelo dono |
| F17 | Instalador do Windows em um clique | usado no Windows. A versão Linux só foi testada no WSL |

### 3.2 Funcionalidades em desenvolvimento

| Funcionalidade | Nível | O que falta |
| --- | --- | --- |
| Modo offline (Gemma 4 E2B e Wikipédia do Kiwix) | IMPLEMENTADO | funcionou no celular na etapa 3 (2026-12-30). O app foi reinstalado depois e os downloads se perderam. **NÃO VERIFICADO na 0.14.0** |
| Respostas com o modelo do celular na edição loja | IMPLEMENTADO | nenhuma medição de qualidade registrada nas versões recentes |
| Edição pessoal com Groq e Tavily | IMPLEMENTADO | testes com serviços simulados passam. **Uso com chave real: NÃO VERIFICADO** |
| Entrada com Outlook | PARCIAL | código pronto; falta o cadastro na Microsoft. O botão fica escondido. Adiado pelo dono |
| Interface em inglês | PARCIAL | textos e comandos existem; a voz própria e a resposta direta (F08) são só em português |

### 3.3 Funcionalidades pendentes
- Resposta direta usando a Wikipédia baixada.
- Ligar e mandar mensagem. Hoje são reconhecidos e recusados com explicação. O plano exige confirmação antes de qualquer envio.
- Conexão com o projeto do PC.
- Publicação na Play Store.

### 3.4 Funcionalidades com falhas ou comportamento limitado

| Item | Comportamento | Detalhe |
| --- | --- | --- |
| Perguntas que não são de um dado só, sem o modelo | diz que não achou resposta direta; em poucos casos ainda mostra um trecho incompleto | P05 |
| Conversa sobre assunto que não está nas regras | resposta simples, pela forma da frase ("E como foi?"); ou resposta do assunto errado; de 3 a 5 em cada 10 falas inéditas | limite da rede pequena e das falas escritas |
| Lembretes sem a permissão de alarme exato | podem atrasar | P08 |

### 3.5 Infraestrutura

**Desenvolvimento**
- Windows 11 com WSL (Ubuntu 26.04.1). A compilação acontece no WSL, em `~/aquila-celular`, fora do OneDrive.
- Java 21 instalado (o código usa nível 17), Gradle 9.9.2, Android Gradle Plugin 9.5.2, Kotlin 2.4.21.
- Android SDK em `/opt/android`, plataforma 36, NDK 28.2.13676358.
- Disco C: com 14 GB livres na auditoria. Já chegou a cerca de 4 GB.

**Produção:** não existe. O aplicativo não está na Play Store.

**Servidores:** nenhum. Só a página estática da política, servida pelo GitHub Pages a partir de `docs/`.

**Banco de dados:** SQLite local, um arquivo por perfil, versão 3 do esquema (seção 6).

**Integração contínua:** não existe. Os testes rodam na máquina de desenvolvimento.

**Serviços externos**

| Serviço | Uso | Edição | Chave |
| --- | --- | --- | --- |
| Wikipédia (API) | busca, ficha e trechos | ambas | não |
| Wikidata (API) | dado que falta na ficha | loja | não |
| Open-Meteo | tempo e hora | ambas | não. O plano grátis só aceita uso não comercial |
| Google Forms | denúncias | loja | não |
| Hugging Face, Kiwix | downloads opcionais | ambas | não |
| Groq | IA | pessoal | da própria pessoa |
| Tavily | busca na web | pessoal | da própria pessoa, opcional |
| Reconhecimento de voz do Android | fala para texto | ambas | não |

**Configuração necessária, sem valores**

| Nome | Onde | Para quê |
| --- | --- | --- |
| `AQUILA_CHAVES` | variável de ambiente | pasta com a chave de assinatura |
| `chave.properties` com `arquivo`, `senha`, `nome` | `.aquila`, na pasta do usuário, **fora do repositório** | assinar o app |
| `AQUILA_ADB` | opcional | caminho do adb |
| `ANDROID_HOME` | opcional | SDK |
| `contato`, `politica`, `codigo`, `denuncia.*` | `loja.properties` | dados públicos exigidos na versão final da loja |
| `microsoft.cliente` | `loja.properties`, vazio | liga o botão do Outlook |

### 3.6 Situação dos testes

Executados de novo na auditoria, em `b219cbe`, sem reaproveitar resultados anteriores:

| Edição | Testes | Aprovados | Reprovados | Ignorados |
| --- | --- | --- | --- | --- |
| loja | 137 | 137 | 0 | 0 |
| pessoal | 141 | 141 | 0 | 0 |

- As duas edições compartilham 126 testes. Só da loja: `FactsTest` (4), `StoreTest` (5) e `StoreImages` (2, que geram imagens). Só da pessoal: `AnswersTest` (15).
- **0.22.0 (2027-01-02):** loja 192 testes, 191 aprovados e 1 ignorado; pessoal 182 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas.
- **0.21.1 (2027-01-02):** loja 190 testes, 189 aprovados e 1 ignorado; pessoal 180 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas.
- **0.21.0 (2027-01-02):** loja 188 testes, 187 aprovados e 1 ignorado; pessoal 178 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas.
- **0.20.0 (2027-01-02):** loja 186 testes, 185 aprovados e 1 ignorado; pessoal 176 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas.
- **0.19.0 (2027-01-02):** loja 181 testes, 180 aprovados e 1 ignorado; pessoal 171 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas.
- **0.18.0 (2027-01-02):** loja 177 testes, 176 aprovados e 1 ignorado; pessoal 167 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas.
- **0.17.1 (2027-01-02):** loja 169 testes, 168 aprovados e 1 ignorado; pessoal 159 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas.
- **0.17.0 (2027-01-02):** loja 166 testes, 165 aprovados e 1 ignorado; pessoal 157 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas. Depois disso só o título da janela mudou, e os testes da loja foram repetidos.
- **0.16.0 (2027-01-01):** loja 163 testes, 162 aprovados e 1 ignorado; pessoal 154 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas.
- **0.15.1 (2027-01-01):** loja 162 testes, 161 aprovados e 1 ignorado; pessoal 153 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas deram respostas idênticas. A conversa do celular é repetida 15 vezes, porque as falas são sorteadas.
- **0.15.0 (2027-01-01):** loja 162 testes, 161 aprovados e 1 ignorado; pessoal 153 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas de `medir.sh` deram respostas idênticas às da 0.14.5. Os padrões das conversas são largos: **leia as falas**, o "77 de 77" não mede se soam bem.
- **0.14.6 (2027-01-01):** loja 158 testes, 157 aprovados e 1 ignorado; pessoal 149 aprovados. Lint da loja: 0 erros e 24 avisos. As 266 perguntas de `medir.sh` deram respostas idênticas às da 0.14.5 (medidas antes da troca final de três falas de conversa). Conversa: de 19 para 49 em 49 falas seguidas e de 9 para 50 em 50 frases soltas. Em conversas novas, na primeira vez: 34 de 44, 21 de 33 e, por fim, **26 de 29, o número mais honesto**; depois dos ajustes, todas passam. As conversas e as regras são da mesma autoria, e o teste confere se a fala encaixa num padrão, não se soa natural.
- **0.14.5 (2027-01-01):** loja 150 testes, 149 aprovados e 1 ignorado; pessoal 141 aprovados. Lint da loja: 0 erros e 24 avisos.
- **0.14.4 (2027-01-01):** loja 149 testes, 148 aprovados e 1 ignorado; pessoal 141 aprovados. Lint da loja: 0 erros e 24 avisos.
- **0.14.3 (2026-12-31):** loja 146 testes, 145 aprovados e 1 ignorado; pessoal 141 aprovados. Lint da loja: 0 erros e 24 avisos.
- **0.14.2 (2026-12-31):** loja 144 testes, 143 aprovados e 1 ignorado; pessoal 141 aprovados.
- **0.14.1 (2026-12-31):** loja 143 testes, 142 aprovados e 1 ignorado; pessoal 141 testes, 141 aprovados. A tabela acima é a da auditoria, na 0.14.0. O ignorado é `Medicao`, que só roda por `scripts/medir.sh`. `KnownTest` (5) é só da loja.
- Lint da loja, no pacote 0.14.0: 0 erros e 24 avisos. Dez são `ApplySharedPref`; nenhum impede o build.
- Lint da pessoal na 0.14.0: NÃO VERIFICADO.

**Medição de respostas com a Wikipédia real, sem o modelo de IA (2026-12-31)**

| Conjunto | 0.13.1 | 0.14.0 |
| --- | --- | --- |
| 60 perguntas usadas no projeto da solução | 27 | 46 |
| 40 perguntas escritas antes dos ajustes finais | não medido | 39 |

- A contagem automática da 0.14.0 deu 82 de 100. Três foram somadas à mão, porque a resposta estava certa e o padrão esperado estava errado.
- O 39 é um pouco otimista: dois casos foram corrigidos depois de vistos.
- Três acertos são por sorte, com a resposta num artigo de outro assunto.

**Medição da 0.14.1, automática, com `scripts/medir.sh` (2026-12-31)**

"Engana" é mostrar outra coisa como se fosse a resposta; "avisa" é dizer que não achou.

| Conjunto | 0.14.0: certa / avisa / engana | 0.14.1: certa / avisa / engana |
| --- | --- | --- |
| as 60 | 44 / 1 / 15 | 52 / 5 / 3 |
| as 40 | 38 / 0 / 2 | 36 / 3 / 1 |
| 50 novas, escritas antes do código | 17 / 1 / 32 | 33 / 17 / 0 |
| total de 150 | 99 / 2 / 49 | 121 / 25 / 4 |

- Os quatro que sobram em "engana": Cristo Redentor, Tiradentes e Zumbi trazem resposta boa que o padrão esperado não reconhece; "quando foi a independência do Brasil?" mostra um trecho com 1821 e 1825, sem o 7 de setembro.
- Seis respostas certas da 0.14.0 viraram aviso. Em cinco, o dado estava por acaso num artigo de outro assunto (Mar Morto para "por que o mar é salgado?"). A sexta é "quantos gols fez Pelé?".
- **0.14.2:** as mesmas 150 dão 123 / 24 / 3, e os três que sobram são respostas boas. As 24 perguntas de datas, escritas antes do código pela mesma pessoa que fez a lista, dão 24 / 0 / 0.
- **0.14.3:** as mesmas 150 dão 129 / 18 / 3; as 24 de datas, 24 / 0 / 0. As 30 de "por que" e "como", escritas antes do código, dão 28 / 1 / 1; a contada como "engana" (dia e noite) está certa, o padrão esperado é que era estreito. A lista e as perguntas são da mesma autoria.
- **0.14.4:** as 204 anteriores dão as mesmas respostas da 0.14.3, com as páginas guardadas. As 12 com o nome digitado de outro jeito dão 12 / 0 / 0; foram escritas junto com o código, e dois padrões esperados foram ajustados depois de ver o resultado.
- **0.14.5:** as 150 dão 137 / 10 / 3, e nenhuma das 216 anteriores piorou. As 50 novas, escritas antes do código, dão 50 / 0 / 0; um padrão esperado foi ajustado (a gestação do elefante, que o artigo dá como "cerca de dois anos"). A lista e as perguntas são da mesma autoria.
- As 50 novas da 0.14.1 favorecem a lista: metade é de superlativo ou quantidade, e quem as escreveu também escreveu a lista. Dois ajustes (lâmpada, motor elétrico) foram feitos depois de ver o resultado.

**Tempo de resposta no S22 (2026-12-31, 0.14.3, Wi-Fi bom), do envio à resposta na tela, pelos eventos do Android**

| Tipo de pergunta | Tempo | Medidas |
| --- | --- | --- |
| lista de fatos conferidos | 0,05 s | 1 |
| busca comum | 0,44 e 0,46 s | 2 |
| Wikidata (população, área) | 0,50 e 0,71 s | 2 |
| hora em outra cidade | 0,36 s | 1 |
| ficha da Wikipédia | 1,0 a 2,4 s; metade até 1,6 s | 12 |
| previsão do tempo | 2,26 s | 1 |

- Na ficha, quase toda a espera é a Wikipédia montando o texto (0,8 a 1,6 s, medido com `curl` no celular). Achar o artigo leva 0,2 a 0,3 s. Pedir os dois juntos pouparia só isso. Rede móvel: não medida.

**Sem teste automatizado:** interface em aparelho real, reconhecimento de voz, som da voz própria, modelo de IA, leitura de um arquivo real da Wikipédia offline, downloads reais, confirmação da conta Google.

**Sem teste algum registrado:** celular com pouca memória, celular de outra marca, tablet.

---

## 04. O QUE DEU CERTO NO PROJETO

Não desfaça estas soluções sem um motivo comprovado. Os caminhos curtos são relativos a `app/src/main/java/ai/aquila/celular/`.

### A01. Classificação por regras, com lista de frases
- **Problema:** perguntas viravam conversa e conversas viravam pesquisa.
- **Solução:** cada sinal da frase soma pontos. Na dúvida, a AQUILA pergunta antes de pesquisar.
- **Arquivos:** `Sorter.kt`, `Rephrase.kt`, `FollowUp.kt`, `SmallTalk.kt`, `Talk.kt`, `Brain.kt`; frases em `app/src/test/resources/frases*.txt`.
- **Resultado:** de 61 para 115 acertos nas 115 frases de ajuste. Em 60 frases nunca vistas, 55; quatro erros foram corrigidos depois.
- **Validação:** `SorterTest` e celular.
- **Dependências:** nenhuma. Funciona sem internet e sem IA.
- **Reuso:** ao achar um erro, acrescente a frase à lista e só depois ajuste a regra.

### A02. Resposta direta com ficha e Wikidata
- **Problema:** a edição loja mostrava só o começo do artigo.
- **Solução:** perguntas de um dado só usam a ficha do artigo; se faltar, o Wikidata. O artigo precisa ter o mesmo nome do assunto, ou um redirecionamento com esse nome. Se algo não combina, vale a busca comum.
- **Como acha o artigo (0.14.4):** sugestões da Wikipédia; sem elas, o título exato ("Monte Everest" leva a "Monte Evereste") e depois a busca ("Finlandia"). Só quando não acha de primeira faz os pedidos a mais. "da Franca", "do Canada", "do Ira", "da Georgia" e "do Para" vão direto ao país ou estado (`ACCENTS`); "de Franca" continua sendo a cidade.
- **Cuidado ao medir:** a Wikipédia recusa pedidos seguidos (429, com `Retry-After`). Um roteiro que conta a recusa como "não achou" dá resultado falso.
- **Arquivos:** `Facts.kt`, `Answers.kt`.
- **Resultado:** tabela da seção 3.6.
- **Validação:** `FactsTest`, medição real e celular.
- **Dependências:** formato da ficha na Wikipédia em português e propriedades do Wikidata.

### A10. Fatos conferidos e sinal de resposta (0.14.1)
- **Problema:** a busca acha palavras, não sentido: "maior país do mundo" trazia aeronaves (P05).
- **Solução:** `Known.kt` tem uma lista curta de fatos que quase não mudam; a pergunta inteira precisa combinar. `Direct.kt` só deixa o trecho aparecer se ele traz o assunto certo e o tipo de dado pedido (número com a coisa contada, data, causa, o mesmo superlativo). Senão, a AQUILA diz que não achou.
- **Resultado:** tabela da seção 3.6. **Validação:** `KnownTest` e medição real; aprovada no celular pelo dono.
- **Cuidados:** cada fato foi procurado no artigo citado em 2026-12-31. Girafa e polvo ficaram de fora, porque o artigo não confirmava. Não inclua o que muda (cargos, recordes, prédios). O país mais populoso, a maior cidade e o total de membros da ONU são os que mais podem mudar: confira de tempos em tempos.
- **Datas (0.14.2):** 25 datas marcantes entraram na mesma lista, conferidas do mesmo jeito. "Independência", sozinha, não combina: falta dizer de que país.
- **Por quês (0.14.3):** 33 explicações curtas, escritas a partir do texto dos artigos, na mesma lista. Onde a ciência não tem acordo (bocejo), a resposta diz isso. "Por que a cebola faz chorar?" ficou de fora: nenhum artigo encontrado confirmava. Evite temas de saúde que peçam conselho.
- **Dia a dia (0.14.5):** 47 respostas (cordas, medidas, esportes, água, Brasil), 33 siglas e um fato por Copa, conferidos no texto dos artigos em janeiro de 2027. "O que significa SUS?" usa a lista; "o que é o SUS?" continua na Wikipédia. **Mudam com o tempo:** o campeão e os títulos do Brasil a cada Copa masculina (a próxima é em 2030) e o número de municípios. O polvo ficou de fora de novo: o artigo não fala dos corações.
- **Limites:** só em português. Com o modelo baixado, quem julga o trecho é ele.

### A19. "Já paguei a conta" e "adia mais 10 minutos" (0.22.0)
- **Como:** `Finished.kt` lê a frase no passado (`read`), acha o lembrete (`find`) e decide qual das vezes de hoje foi feita (`turn`). O verbo precisa ser o do lembrete ("já comprei o remédio" não é "Tomar remédio"); lembrete sem verbo ("Dentista") exige "já". Pergunta ("já paguei?") e "ainda não" não contam.
- **De uma vez só:** pede confirmação e sai da lista. **Que se repete:** no máximo a vez de hoje é pulada, sem confirmação, e a resposta diz qual e quando é a próxima.
- **Cuidado com remédio:** se um aviso de hoje já tocou, o próximo só é pulado quando faltam até 2 horas e ele está mais perto. Às 8h05 ou às 14h30, com avisos às 8h e às 20h, "já tomei" mantém o das 20h. Pular por engano é pior que avisar à toa. Não mude isso sem pensar nesse caso.
- **"Adia mais 10 minutos", sem nome:** vale o lembrete de que se falava, o que tocou há menos de 1 hora ou o adiado que toca em até 1 hora. Se não houver, ela pergunta qual. Depois de falar de alarme ou timer, a frase continua sendo do relógio.
- **Frases:** em 44 novas, escritas antes de testar, acertou 41; as três ("acabei de pagar…", "aquela conta") foram corrigidas.
- **No celular (0.22.0):** tirar com confirmação, manter o das 20h, pular o de hoje, adiar um aviso real de 12:30 para 12:40, 12:50 e 12:55 e dar como feito funcionaram, digitando; os alarmes do Android mudaram junto e o aviso saiu da tela. **Voz: NÃO VERIFICADO.**
- **A melhorar:** "já paguei a conta?" vai para a Wikipédia, que não tem como saber. O certo é responder no celular, sem enviar a frase.

### A18. Botões no aviso e "só desta vez" (0.21.0)
- **Botões:** `Reminders.notify` põe "Feito" e "Adiar 10 min". O toque chega ao `ReminderReceiver` com o texto e o perfil, porque o lembrete de uma vez só já saiu do banco. "Feito" só fecha o aviso. Funcionam sem abrir o app e sem PIN.
- **Só uma vez:** o banco guarda apenas a **próxima** vez (`at`) do que se repete. Pular é avançar `at` (`Reminders.skip`); adiar é pular e criar um aviso único. Por isso só dá para mexer na próxima, e ela diz isso quando pedem outra. O banco não mudou.
- **O que vale uma vez:** "adia", outro dia ("para amanhã"), "só hoje", "dessa vez", "pula". "Muda para as 9", sozinho, continua mudando todas.
- **Até 1 hora depois de tocar,** "adia 10 minutos" é sobre o aviso que acabou de aparecer, e o próximo não muda.
- **"Domingo às 10":** com outro dia, a hora de 5 a 11 é de manhã. Sem outro dia, vale a mais perto da antiga (A17).
- **Frases:** em 14 novas, escritas antes de testar, acertou 12; as outras duas foram corrigidas.
- **No celular (0.21.0):** dois lembretes tocaram até 0,5 s depois da hora, com os botões. "Adiar 10 min", tocado às 11:11:39, avisou às 11:21:39. "Feito" fechou o aviso e manteve o do dia seguinte. Adiar, mudar só hoje e pular amanhã funcionaram pela conversa. **Com a tela bloqueada e por voz: NÃO VERIFICADO** (houve tentativas na 0.21.0 e na 0.21.1, mas o celular estava em uso e era desbloqueado antes do toque).
- **Corrigido na 0.21.1:** depois de "muda a vitamina só hoje para as 22h", "hoje pula a vitamina" perguntava qual apagar; agora tira o aviso único e mantém o de todo dia. Aberto, o aviso mostrava o texto duas vezes; agora, até 30 letras ele fica no título, e acima disso o título é "Lembrete" e o corpo mostra tudo.
- **Resolvido na 0.22.0:** com um aviso adiado esperando, "adia o remédio mais 10 minutos" perguntava qual dos dois.

### A17. Apagar e mudar lembretes pela conversa (0.20.0)
- **Como:** `Edits.kt` lê o pedido (`read`) e acha o lembrete (`find`), sem IA. `Brain` pergunta e mexe no banco. A pergunta aberta fica em `EditWait`, guardada no `state` quando o Android recria a tela.
- **Apagar sempre pede confirmação.** Exceção: quando ela mostra a lista e a pessoa escolhe um, a escolha já é a confirmação. "Não", "cancela" ou outro assunto deixam tudo como estava.
- **Mudar acontece na hora,** e a resposta mostra o horário novo e o antigo. O que se repete continua se repetindo (A18).
- **Sem a palavra "lembrete"** ("cancela o dentista"), só vale se houver um lembrete com essas palavras. Se não houver, a frase segue o caminho de sempre.
- **"Para as 9", sem dizer se é manhã ou noite:** vale o mais perto do horário antigo. Antes, um lembrete das 15h ia para as 21h.
- **Frases de teste:** `lembretes.txt`. Em dois lotes escritos antes de testar, ela acertou 17 de 27 e, depois dos ajustes, 28 de 28 no lote seguinte (o esperado de uma delas estava errado e foi corrigido). Hoje acerta todas, mas elas já serviram para os ajustes.
- **No celular (0.20.0):** apagar com "sim" e com "não", escolher entre dois, mudar, adiar, recusar o adiamento do que se repete e apagar todos funcionaram, digitando. Em cada passo, os alarmes do Android mudaram junto (`dumpsys alarm`). A pergunta aberta continuou ao sair e voltar ao app. **Voz: NÃO VERIFICADO.**

### A16. Resumo do dia (0.19.0)
- **Como:** `Day.kt` reconhece o pedido (`asked`) e monta o texto (`tell`), sem IA. "Como está meu dia?" vale para hoje, amanhã e dias da semana; "e amanhã?" continua.
- **De onde vem:** lembretes, próximo alarme do celular e aniversários contados à memória. A previsão usa a cidade guardada ou a de "moro em...", e entra no fim. O texto pronto vai em `Question.lead`, que **não sai do celular**.
- **Sem a previsão:** com "Usar só o celular" ou depois de 7 dias, o resumo vem sem ela. Sem internet, o resumo aparece com o aviso do erro. Sem cidade, ele ensina a dizer qual é.
- **Limites:** não lê a agenda do Google nem a do celular, e só conhece o **próximo** alarme, porque o Android não mostra os outros.
- **No celular (0.19.0):** sem cidade, com cidade, data especial, lembrete, próximo alarme, previsão, "e amanhã?", agenda de segunda e "bom dia, como está meu dia?" funcionaram, digitando e sem acentos. O texto continua inteiro ao sair e voltar ao app. **Sem internet e por voz: NÃO VERIFICADO no celular.** "Cancela o lembrete de…", que só listava, foi resolvido na 0.20.0 (A17).

### A15. Memória sobre a pessoa (0.18.0)
- **Como:** `Notes.kt`. `Notes` é o banco; `Memory` são as regras, sem IA. "Lembra que eu não como carne" guarda a frase com as palavras da pessoa. **Nada é guardado sem o pedido.** Até 300.
- **Lembrete ou memória:** com data, hora, "amanhã" ou compromisso ("tenho dentista", "preciso"), continua sendo lembrete. Exceções: aniversário e nascimento, e rotina ("acordo às 6").
- **Responder:** `recall` compara as palavras da pergunta com as lembranças. Parente diferente não vale ("meu aniversário" não é o da mãe). Na dúvida, não responde, e a pergunta segue para a pesquisa.
- **Usar:** o nome do parente na conversa, um aviso sobre comida (`Question.aside`) e a cidade da previsão. O `aside` entra só na tela e na fala: **não vai para nenhum serviço**.
- **Trocar e esquecer:** fato de um valor só (cidade, nome, aniversário) substitui o antigo. "Esquece que..." ou "esquece isso" apaga. O menu mostra tudo.
- **Senhas são recusadas**, porque o banco não tem cifra própria.
- **Medição:** 24 de 25 pedidos inéditos certos antes do ajuste (`memoria.txt`), escritos por quem programou.
- **No celular:** guardar, responder, trocar, esquecer, recusar senha, nome do parente, aviso de comida, cidade da previsão e menu funcionaram, sem acentos e digitando. **Voz: NÃO VERIFICADO.** Dali saiu `untold`: pergunta que só a pessoa sabe responder, sem nada guardado, não vai para a Wikipédia. Numa segunda rodada, 2 de 5 perguntas novas falharam ("para que time eu torço?", "com o que eu trabalho?"); corrigidas em `SAME` e `kin`, e repetidas no celular.
- **Limite:** compara palavras, não o sentido. "Adoro lasanha" não responde "qual minha comida favorita?", e "não como carne" não avisa sobre churrasco.

### A14. Botão "Não era isso" (0.17.0)
- **Por quê:** a rede só melhora com frases reais (A13). A ideia de guardar o uso e a nota da pessoa veio do OpenJarvis (Apache 2.0); **nenhum código dele foi copiado**.
- **Como:** só a última resposta da AQUILA tem o botão. Ele pergunta o que a pessoa queria (`Want`: CHAT, QUESTION, ACTION, REPLY) e `Misses` guarda a frase, a anterior, a resposta e a hora, até 300. Sem o toque, nada é guardado.
- **Como sai do celular:** só por "Compartilhar", no menu, depois de um aviso sobre dados pessoais. Cada linha é `queria|antes|frase|resposta`.
- **No celular:** marcar, cancelar, ver, apagar e abrir o compartilhamento funcionaram, e a marca continua depois de girar a tela e de reabrir o app; **nada foi enviado**. O título longo aparecia cortado e foi encurtado: título de janela do Android só mostra duas linhas. O da denúncia tinha o mesmo problema; na 0.17.1 virou título curto mais explicação (`report_help`), conferido em imagem com letra grande e deitado. No celular não dá para ver sem o modelo de IA baixado.
- **Ainda não faz:** não muda a resposta na hora nem treina no celular. As frases entram no treino à mão, e **não podem ir ao repositório público sem autorização do dono**.

### A13. De quem é a notícia, e alívio (0.16.0)
- **Como:** `Conversation.owner` decide por regra de gramática se a frase fala de quem conversa (ME), de alguém próximo (NEAR) ou de mais ninguém (OTHER). Foi regra, e não rede, porque "minha filha está" e "eu estou" se distinguem pela estrutura. Para NEAR valem as falas de `NEARBY`, com {w} ("sua filha") e {e} ("ela"); `Thread.near` mantém isso nas frases seguintes. `RELIEF` reconhece "nem reclamou", "ainda bem", "por sorte".
- **Exceções de propósito:** chefe e trabalho, amigo que vai embora, amor e família em geral são tratados como de quem fala.
- **Notas:** `de-quem.txt`, escrita antes do código: 34 de 34. Conversas inéditas lidas por quem programou: 15 em 20 no sexto grupo e 14 em 20 no sétimo, antes dos ajustes.
- **Rede:** passou a cinco votando (2 milhões de números, 1,9 MB, treino de cerca de 40 s). `prova-final.txt`: 52 de 65 assuntos e 46 de 65 tons, igual à 0.15.1: **mais frases do mesmo autor não melhoram mais essa nota**.
- **No celular (0.16.0):** das 45 do primeiro teste, cerca de 41 encaixaram; das 20 que erravam na 0.15.1, cerca de 18; de **20 novas, cerca de 10**. Na 0.15.1 foram 9: **não houve ganho claro em frases novas**, e as notas de 15 e 14 medidas no computador eram otimistas.
- **Erros vistos ali:** saudade prende o assunto ("hoje não quero fazer nada" recebe "uma ligação aproxima"); "ele acorda cinco da manhã para treinar" é tratado como de quem fala; "pediu demissão" recebe "ele gosta do que faz?"; falas sérias e incomuns ("o dono pediu o imóvel de volta") recebem resposta vaga.
- **Conclusão:** corrigir frase por frase, com exemplos do mesmo autor, chegou ao limite. O próximo ganho depende de frases reais de outras pessoas.
- **Trava de tom:** uma palavra como "aniversário" furava a trava ("meu marido esqueceu nosso aniversário"); agora `HURT` vale antes dela, e o caso está em `neverCelebratesBadNews`.

### A12. Rede neural própria (0.15.0)
- **Por quê:** no celular, a 0.14.6 ficava presa no assunto anterior ("meu chefe não paga hora extra" recebia "me peça um lembrete"). Cerca de metade de 46 falas não encaixava. O dono não quer modelo pronto: quer um próprio.
- **O que é:** três redes pequenas que votam juntas, com 1,2 milhão de números e 1,1 MB em `assets/mente.bin`. Leem a frase e dizem um de 26 assuntos (um deles é "pesquisa") e o tom: bom, ruim ou neutro. **Não escrevem texto:** as falas são as de `Area`, em `Mind.kt`. Sem internet, sem guardar nada.
- **Treino:** `python treino/treinar.py`, só com numpy, cerca de 30 s. Começa em números aleatórios e aprende com `treino/frases.txt` e `treino/palavras.txt`, escritos para o projeto. O treino grava também `mente-confere.txt`; `MindTest` garante que o celular lê igual.
- **Notas:** `prova.txt`, escrita antes do treino: 110 de 125 assuntos e 106 tons na primeira vez. Depois ela guiou ajustes, e os 123 e 123 de hoje não valem como nota. `prova-final.txt`, nunca usada para ajustar: **52 de 65 assuntos e 45 de 65 tons**; com certeza de 0,6 ou mais, 43 de 45. Todas são da mesma autoria das frases de treino.
- **Conversas inéditas, lidas uma a uma na primeira vez:** 12 boas em 19; depois das três redes, 14 em 20. É um juízo de quem programou.
- **No celular (2027-01-01, 0.15.0):** das 45 falas repetidas do teste da 0.14.6, cerca de 40 encaixaram (antes, cerca de metade); de 20 inéditas, 12. Lidas por quem programou.
- **Erros vistos ali, corrigidos na 0.15.1:** "o vizinho novo é muito educado" e "quero conhecer o mar" viraram pesquisa; "ninguém se machucou, graças a Deus" recebeu a resposta de assunto polêmico; "ele treina todo dia", "a loja disse que troca" e "já sei o que vou vestir" receberam falas de outro contexto.
- **0.15.1:** a leitura achou "meu joelho voltou a doer" recebendo "que notícia boa"; agora a rede não comemora dor, doença ou perda (`HURT`). De outras 20 falas inéditas, 13 boas na primeira leitura: os erros apontados saíram, mas o acerto em frases novas quase não mudou. Ajustar caso a caso rende pouco; o caminho é mais frase real no treino.
- **No celular (0.15.1):** das 45 falas do primeiro teste, cerca de 42 encaixaram; das 20 que erravam na 0.15.0, cerca de 17; de **20 novas, só cerca de 9**. Erros comuns: trata a fala sobre outra pessoa como se fosse do dono ("minha filha está com medo da prova"), não percebe alívio ("meu chefe nem reclamou", "ainda bem que não caiu em ninguém") e comemora festa alheia como se fosse dele.
- **Resto do app na 0.15.1, no celular:** pesquisa, conta, previsão, hora, sigla, Copas, emergência e CVV no meio da conversa, lembrete (22:59:01 para 22:59), timer, abrir aplicativo e giro da tela sem perder o assunto: certos, sem travamentos. "foi por causa de dinheiro" logo depois de uma pesquisa vira pesquisa, porque a pesquisa encerra a conversa.
- **Cuidados:** o assunto atual pesa 5 vezes na leitura quando a frase se liga à anterior; pena só com certeza de 0,75 e alegria, de 0,85. Crise e emergência são tratadas antes, por regras, e a rede não mexe nisso.
- **Para melhorar:** o que mais falta são frases reais do dono. Escreva receitas parecidas em `frases.txt`, sem dados pessoais, treine e leia as conversas.

### A11. Conversa que continua (0.14.6)
- **Como:** `Conversation.kt` guarda na memória o assunto (`Theme`), a pessoa ("sua mãe") e o passo; cada assunto tem uma sequência de falas. Sem assunto conhecido, responde pela forma da frase (`SHAPES`). `SmallTalk` ganhou cerca de 75 situações. Nada vai para o banco.
- **Cuidado de tom:** as falas de forma servem também para notícia ruim; `neverCelebratesBadNews` impede "parabéns" nesses casos. Crise, emergência, pesquisa, timer e conta continuam valendo no meio de uma conversa (`conversationNeverHidesWhatMatters`).
- **Ao mudar:** leia as conversas impressas pelo `ConversationTest`. Padrão aprovado não garante fala boa: três falas tortas só apareceram na leitura.

### A03. Voz própria no aparelho
- **Problema:** a voz do Android não tinha identidade, e as primeiras vozes foram reprovadas como robóticas.
- **Solução:** modelo Canora Portuguese (ajuste do Kokoro-82M), voz "beatriz" com expressão reforçada, ritmo 1,32. Pesos em 16 bits e **contas em 32 bits**.
- **Arquivos:** `OwnVoice.kt`, `Spoken.kt`, `Phonemes.kt`, `scripts/voz.py`, `app/src/main/cpp`, `app/src/main/assets/voz.bin`.
- **Validação:** medida e ouvida no celular. Cerca de 0,75 s de cálculo por segundo de fala.
- **Dependências:** o arquivo de 163 MB, preparado por `scripts/compilar.sh`. Sem ele, o app usa a voz do Android.

### A04. Compilar fora do OneDrive
- **Solução:** `scripts/compilar.sh` copia o código para o WSL e devolve só o pacote pronto.
- **Validação:** usado em todas as versões recentes.

### A05. Duas edições por flavor
- **Problema:** serviços de IA de terceiros e a permissão `USE_EXACT_ALARM` não convinham à loja.
- **Solução:** flavors `loja` e `pessoal`, com `BuildConfig.LOJA`. A versão final da loja se recusa a compilar se faltar dado em `loja.properties`.
- **Arquivos:** `app/build.gradle.kts`, `app/src/loja/`.
- **Validação:** `StoreTest`, que confere permissões e destinos de rede.

### A06. Perfis só no aparelho
- **Solução:** um banco e um conjunto de preferências por perfil. Do PIN só se guarda o resultado de PBKDF2, e a espera dobra depois de 5 erros. A conta Google só identifica, usando a lista de contas do Android, sem biblioteca fechada.
- **Arquivos:** `Profiles.kt`, `Accounts.kt`, `LoginActivity.kt`.
- **Validação:** `ProfileTest` (21 testes) e celular.

### A07. Nada acontece sem certeza
- **Solução:** pedidos incertos viram uma oferta, e só o "sim" executa. `Brain.offer` guarda o que foi oferecido.
- **Validação:** `SorterTest`, `PhoneTestFixesTest`.

### A08. Downloads verificados
- **Solução:** `DownloadManager`, só por Wi-Fi, com SHA-256 conferido antes do uso e o motivo real da espera na tela.
- **Arquivos:** `Packs.kt`.
- **Validação:** celular, 0.11.x.

### A09. Cópia pública sem histórico
- **Problema:** o histórico do Git principal contém dados pessoais.
- **Solução:** pasta irmã `AQUILA-publico`, com histórico próprio e autor "AQUILA". A árvore de arquivos é comparada antes de cada envio.
- **Validação:** árvores iguais em 0.14.0; busca por dados pessoais sem resultado.

---

## 05. O QUE DEU ERRADO NO PROJETO

O histórico resolvido também está aqui, para que as tentativas ruins não se repitam. Quando não houve tentativa fracassada registrada, a ficha não inventa uma. Os números P18 a P21 não são usados.

### Problemas abertos ou parciais

#### P05. Trecho que não responde à pergunta: MÉDIO, PARCIAL (0.14.1)
- **Sintomas:** "por que o céu é azul?" traz a cidade de Céu Azul; "maior país do mundo" traz uma lista de aeronaves.
- **Causa:** a busca acha palavras, não sentido. Sem o modelo de IA, ninguém confere se o trecho responde.
- **Arquivos:** `Answers.kt` (`local`, `about`).
- **Tentativa que falhou:** escolher automaticamente a frase "mais parecida" do artigo. Ela **erra com confiança** (deu um inventor errado para o telefone). Não use.
- **Tentativa parcial:** o filtro `about` barra artigos sem relação de palavras, mas não os de mesmo nome.
- **Solução (0.14.1):** A10. "Por que o céu é azul?" agora recebe o aviso, sem a cidade.
- **O que falta:** sem o modelo, "por que" e "como" fora da lista da 0.14.3 quase sempre viram aviso.
- **Risco de regressão:** apertar demais o filtro esconde trechos bons.

#### P08. Lembrete atrasado: ALTO, RESOLVIDO com a permissão ligada; sem ela, ainda pode atrasar
- **Sintomas:** um lembrete de 2 minutos atrasou 90 segundos.
- **Causa:** sem a permissão de alarme exato, o Android usa uma janela de até 1 hora. A edição loja não usa `USE_EXACT_ALARM`, que a loja reserva a relógios e calendários.
- **Solução:** pedir `SCHEDULE_EXACT_ALARM` no primeiro lembrete (0.12.2).
- **Arquivos:** `Reminders.kt`, `MainActivity.kt`, `app/src/loja/AndroidManifest.xml`.
- **Medição (2026-12-31, 0.14.3, S22, permissão ligada):** três lembretes, de 4, 7 e 11 minutos, com a tela apagada e o repouso profundo forçado por comando (`dumpsys deviceidle`, bateria simulada). Dispararam de 0,03 a 0,04 s depois da hora marcada, pelo registro do sistema.
- **Relato do dono (2026-12-31, 0.14.3):** depois do pedido de testar com o celular reiniciado, dois lembretes chegaram na hora e com som. Sem medição pelo registro do sistema.
- **Relato do dono (2027-01-01):** o lembrete de um dia para o outro também tocou na hora. N01 encerrado.
- **Não medido:** a mesma prova com a permissão desligada.

#### P22. Erros 4xx apareciam como "ocupada": BAIXO, RESOLVIDO (0.14.1)
- **Causa:** no modo estrito, `Answers.wikipedia` trata qualquer código diferente de 200 como `BusyException`.
- **Impacto:** se a Wikipédia bloquear ou mudar a API, a mensagem engana.
- **Origem:** achado por leitura do código na auditoria. Não foi visto em uso.
- **Solução:** `RefusedException` em `Answers.kt`: só 429, 5xx e erros de excesso são "ocupada"; o resto diz que a Wikipédia não aceitou o pedido, com o código. Teste em `KnownTest`.

#### P23. Imagens da loja desatualizadas: MÉDIO, ABERTO
- **Sintomas:** `loja/imagens/tela-4-seus-dados.png` mostra "AQUILA 0.10.0" e licenças sem Wikidata, espeak-ng e ONNX Runtime.
- **Causa:** as imagens não foram refeitas depois da 0.10.0.
- **Solução indicada:** `StoreImages` gera as telas em `build/loja`; confira e copie.

#### P24. Documentos com diferenças do código: BAIXO, PARCIAL
- RESOLVIDO na 0.14.1: o `README.md` separa as duas edições, e `scripts/copia-publica.ps1` atualiza a cópia pública que já existe. O script foi testado só em clones descartáveis.
- `AQUILA-celular.apk`, na raiz e fora do Git, é de 2026-12-30 às 08:25. **Não é a 0.14.0.** Compile antes de usar a edição pessoal.

### Problemas resolvidos

#### P25. Lembretes perdidos depois de "Forçar parada", no Android 8 a 14: MÉDIO, RESOLVIDO (0.17.1)
- **O que é:** o Android cancela os alarmes de um aplicativo parado à força. Até o Android 14, nada avisa o app ao reabrir, e os lembretes só voltavam ao reiniciar o celular ou atualizar.
- **Solução:** `MainActivity.onCreate` chama `Reminders.rescheduleEveryone`, antes do PIN e para todos os perfis.
- **Correção de um engano:** a 0.17.0 registrou isto como falha geral, só pela leitura do código. Medido no celular do dono (Android 16), **a 0.17.0 já recuperava o lembrete**: desde o Android 15 o sistema entrega `BOOT_COMPLETED` quando o app sai da parada forçada.
- **Validação:** testes automatizados, que simulam o cancelamento. **Em um celular com Android 14 ou anterior: NÃO VERIFICADO.**
- **Nos testes no celular:** `am force-stop` desmarca os lembretes do dono até o app ser reaberto. Reabra sempre.

#### P01. Voz rouca e frases mudas: ALTO, RESOLVIDO (0.12.1)
- **Sintomas:** voz rouca só no celular; uma frase em seis saía muda.
- **Causa:** o modelo ONNX de 16 bits pronto faz as contas em 16 bits no processador ARM. No PC o defeito não aparece.
- **O que não funcionou:** avaliar a voz só no PC.
- **Solução:** `scripts/voz.py`, com contas em 32 bits.
- **Risco:** trocar o modelo ou o ONNX Runtime sem **medir no celular**.

#### P02. Vozes robóticas: MÉDIO, RESOLVIDO (0.11.0)
- **Tentativas reprovadas:** Kokoro em 8 bits, e misturas da voz `pf_dora` com vozes de outros idiomas.
- **Por que falharam:** a versão de 8 bits perde qualidade, e a fonte de fonemas não seguia o mapeamento do modelo. É a causa provável.
- **Também não funcionou:** mexer na curva de tom do modelo, sem efeito; misturar vozes para animar, que deixou o som mais grave e plano.
- **Solução:** Canora "beatriz" com expressão reforçada.

#### P03. Conversa confundida com pesquisa: ALTO, RESOLVIDO (0.13.0)
- **Causa:** faltava uma classificação própria; o que não era comando virava pesquisa.
- **Solução:** A01. **Risco:** novas regras em `Command.kt` ou `Sorter.kt`; rode `SorterTest`.

#### P04. Wikipédia ocupada parecia "não encontrei": MÉDIO, RESOLVIDO (0.14.0)
- **Causa:** o código 429 virava lista vazia. A busca ocupada também chega com **código 200 e um erro no JSON** (`cirrussearch-too-busy-error`).
- **Solução:** `BusyException`. A edição pessoal ainda trata esses casos como lista vazia, de propósito, para tentar outra fonte.

#### P06. Ficha ignorada na primeira versão do `Facts.kt`: MÉDIO, RESOLVIDO (0.14.0)
- **Causa:** a palavra "infobox" aparece num bloco de estilo antes da tabela. Os testes simulados não tinham esse bloco e passaram.
- **Solução:** procurar a etiqueta `<table ... infobox>`. O teste agora inclui o estilo.
- **Lição:** meça com páginas reais.

#### P07. WSL travado: ALTO, CONTORNADO
- **Sintomas:** o WSL parou de responder por minutos.
- **Causa:** memória esgotada com dois Gradle ao mesmo tempo, ou com os testes das duas edições na mesma execução.
- **Solução:** uma execução por vez, uma edição por vez.
- **Risco:** permanente nesta máquina.

#### P09. Download parado com Wi-Fi bom: MÉDIO, RESOLVIDO (0.11.2)
- **Causa:** o Android segura downloads com o celular quente. A tela dizia "esperando o Wi-Fi".
- **Solução:** `Packs.hold` mostra o motivo.

#### P10. Menu lento: MÉDIO, RESOLVIDO (0.11.2)
- **Causa:** a lista de aplicativos de música era lida antes de abrir a tela. **Solução:** ler depois.

#### P11. Campo de texto perdia o foco: ALTO, RESOLVIDO (0.6.0)
- **Causa:** defeito introduzido na 0.5.0, ao abrir o teclado.

#### P12. Horas ambíguas e vários horários: MÉDIO, RESOLVIDO (0.13.1)
- **Solução:** pergunta manhã ou tarde de 1 a 4; `RemindAt` guarda vários horários. O relógio do Android só recebe um alarme por vez.

#### P13. Oito defeitos do teste no celular: MÉDIO, RESOLVIDO (0.12.2)
- Contas viravam artigo; previsão sem "do tempo" não era entendida; "sim" virava pesquisa; mensagem errada em "só o celular"; Voltar fechava o cadastro; "a cada 8 horas" criava três lembretes soltos; hora de outra cidade; alarme exato (P08).
- **Validação:** `PhoneTestFixesTest` e repetição no celular.

#### P14. Dezesseis defeitos da auditoria de código: MÉDIO, RESOLVIDO (0.11.1)
- Datas, repetições, cidades, perfis e memória. A lista item a item não está no repositório. Testes em `CorrectionsTest`.

#### P15. Falha de segurança em biblioteca: ALTO, RESOLVIDO (0.6.1)
- **Causa:** a Guava trazida pelo LiteRT-LM tinha a falha GHSA-xxph-c9ww-hj94.
- **Solução:** versão 33.7.2 fixada em `app/build.gradle.kts`. **Não remova a restrição** sem conferir.

#### P16. espeak-ng não abria no Git do Windows: BAIXO, RESOLVIDO (0.12.2)
- **Causa:** `espeak/speak_lib.h` era um link simbólico. **Solução:** virou arquivo comum.

#### P17. Medições inválidas por limite da Wikipédia: BAIXO, CONTORNADO
- **Causa:** cerca de 10 pedidos rápidos já geram 429, e respostas "ocupada" entraram no cache.
- **Solução:** espaçar pedidos, respeitar `Retry-After` e nunca guardar respostas com erro.

---

## 06. ARQUITETURA TÉCNICA

Não há backend. O "frontend" são telas Android; a lógica, o banco e os modelos ficam no mesmo aplicativo.

```mermaid
flowchart TD
    U[Pessoa] -->|fala| V[Voice: reconhecimento do Android]
    U -->|escreve| M[MainActivity]
    V --> M
    M --> B[Brain: decide]
    B --> C[CommandParser, WhenParser, Rephrase]
    B --> K[Calc]
    B --> S[Sorter, Talk, FollowUp]
    C -->|ação| X[Android: apps, música, relógio]
    C -->|lembrete| R[Reminders e SQLite]
    S -->|conversa| T[SmallTalk ou IA]
    S -->|pesquisa| A[Answers]
    A --> F[Facts: ficha e Wikidata]
    A --> W[Weather: Open-Meteo]
    A --> P[PhoneOffline: modelo e Wikipédia baixada]
    A -->|só edição pessoal| G[Groq e Tavily]
    B --> M
    A --> M
    M --> O[OwnVoice ou voz do Android]
```

### Telas
Activities com Views criadas em código, sem Compose, sem fragments e sem XML de layout: `LoginActivity`, `MainActivity`, `MenuActivity`, `QuizActivity`. `ReturnActivity` recebe a volta do Outlook. Componentes comuns em `Ui.kt`; desenhos em `NucleusView.kt` e `ShieldView.kt`.

### Decisão de cada frase (`Brain.answer`), nesta ordem
1. Oferta aguardando "sim".
2. Continuação do assunto anterior.
3. Resposta a uma pergunta pendente da AQUILA (hora, cidade).
4. Comando reconhecido.
5. Conta.
6. Pedido dito de outro jeito: executa se há certeza, oferece se não há.
7. Tempo, prefixo "pesquisa", conversa que começa ou continua (`SmallTalk.opens`, `Conversation.continues`) e, por fim, a classificação do `Sorter`.

A ordem importa: mudar uma etapa afeta as seguintes.

### Resposta a perguntas na edição loja
```mermaid
sequenceDiagram
    participant A as Answers.local
    participant F as Facts
    participant W as Wikipédia
    participant D as Wikidata
    A->>A: lista Known (português, também sem internet)
    A->>F: pergunta em português, com internet
    F->>W: acha o artigo de mesmo nome
    F->>W: lê a ficha
    alt ficha sem o dado
        F->>D: pede a propriedade
    end
    alt dado encontrado
        F-->>A: frase pronta com a fonte
    else sem dado ou com erro
        A->>W: busca comum
        A-->>A: modelo do celular, se baixado, ou trecho de até 500 letras que passe em Direct, ou aviso
    end
```

Se a busca on-line não trouxer nada e houver Wikipédia baixada, vale ela. Na edição **pessoal**: resposta salva, depois plano da Groq, busca, resposta da Groq; em falha, resposta salva vencida ou modo offline.

### Banco de dados
`Database.kt`, versão 5. Um arquivo por perfil.

| Tabela | Campos | Observação |
| --- | --- | --- |
| `reminders` | id, text, at, days | `at` é a hora local, de propósito: mudar de fuso não muda o lembrete |
| `answers` | id, key (única), question, text, sources, created, expires | validade de 1 h (tempo), 3 h (notícias) ou 30 dias |
| `habits` | id, key, kind, label, phrase, at | até 180 dias |
| `notes` | id, text, at | o que a pessoa pediu para lembrar; as últimas 300, até ela apagar |
| `misses` | id, phrase, before, reply, want, at | só o que a pessoa marcou; as últimas 300, até ela apagar |

Preferências, perfis, chaves cifradas e estado dos downloads ficam em `SharedPreferences`. O banco **não tem cifra própria**; o PIN separa pessoas dentro do app e não protege contra acesso técnico ao aparelho.

### Autenticação
Local. Sessão em memória (`Session`), com novo pedido de PIN após 5 minutos fora da tela. Nome, nick e ID só são únicos no aparelho.

### Segurança
- Chaves de serviço cifradas com AES-GCM no Android Keystore (`Secrets.kt`). A chave não segue redirecionamentos.
- `allowBackup=false`: desinstalar apaga tudo.
- `ReturnActivity` é exportada, mas só aceita o `state` esperado, uma vez, por 10 minutos.
- Quem fala em se machucar recebe uma resposta fixa com o telefone do CVV (188).

### Concorrência
Rede, modelo e Wikipédia offline rodam fora da linha da tela. `PhoneOffline` deve ser usado sempre na mesma linha de trabalho. O botão Parar lança `CancellationException`, que **não pode ser engolida**.

---

## 07. ESTRUTURA DO REPOSITÓRIO

```text
├── HANDOFF.md                  este documento
├── README.md                   uso, comportamento e limites
├── Instalar no celular.cmd     atalho para scripts/instalar.ps1
├── loja.properties             dados públicos da loja (sem segredos)
├── build.gradle.kts, settings.gradle.kts, gradle.properties, gradle/
├── app/
│   ├── build.gradle.kts        versão, flavors, assinatura, dependências
│   └── src/
│       ├── main/java/ai/aquila/celular/   todo o código Kotlin
│       ├── main/assets/        dados do espeak-ng e voz.bin
│       ├── main/cpp/           espeak-ng 1.52.0 e fonemas.c (código de terceiros: não reformatar)
│       ├── main/res/           textos em pt e en, ícones
│       ├── loja/               manifesto e textos só da loja
│       ├── test/               testes comuns, frases*.txt e conversa*.txt
│       ├── testLoja/           Facts, Known, Store, Medicao com perguntas.txt e gerador de imagens
│       └── testPessoal/        AnswersTest (Groq e Tavily simulados)
├── docs/privacidade.html       política publicada
├── loja/                       passo a passo, ficha, formulários, imagens
├── treino/                     frases, provas e treinador da rede própria
└── scripts/                    compilar, instalar, medir respostas, preparar a voz, cópia pública
```

Fora do Git: `*.apk`, `*.aab`, `voz.onnx`, `build/`, chaves. As pastas `.vscode/` e `.github/modernize/` foram criadas por ferramentas do editor, não pelo projeto: não inclua em commits.

**Arquivos Kotlin por assunto**

| Assunto | Arquivos |
| --- | --- |
| Decisão | `Brain`, `Command`, `Day`, `Edits`, `Finished`, `WhenParser`, `Rephrase`, `Sorter`, `FollowUp` |
| Conversa | `Talk`, `SmallTalk`, `Conversation`, `Mind`, `Style`, `QuizActivity` |
| Respostas | `Answers`, `Known`, `Facts`, `Direct`, `Article`, `Weather`, `Calc`, `SavedAnswers`, `Report` |
| Offline | `Packs`, `PhoneOffline` |
| Voz | `Voice`, `OwnVoice`, `Spoken`, `Phonemes` |
| Dados | `Database`, `Prefs`, `Profiles`, `Secrets`, `Accounts`, `Habits`, `Misses`, `Notes`, `Reminders` |
| Base e telas | `Http`, `Text`, `Ui`, `MainActivity`, `MenuActivity`, `LoginActivity`, `NucleusView`, `ShieldView` |

**Para entender rápido:** `Brain.kt`, `Answers.kt`, `Facts.kt`, `Command.kt`, `app/build.gradle.kts`.

**Comandos**

```powershell
.\scripts\compilar.ps1 -Loja   # testes, lint, AAB e APK da loja
.\scripts\compilar.ps1         # edição pessoal
```
```bash
# dentro do WSL, em ~/aquila-celular, depois de copiar o código. Uma edição por vez:
bash ./gradlew :app:testLojaDebugUnitTest
bash ./gradlew :app:testPessoalDebugUnitTest
```

`compilar.sh` precisa da chave de assinatura. Sem ela, rode só os testes. Compilar direto pelo Gradle funciona, mas o app sai sem a voz própria.

---

## 08. DECISÕES TÉCNICAS E REGRAS DO PROJETO

### Decisões definitivas

| Decisão | Motivo |
| --- | --- |
| App autônomo, sem PC nem servidor | pedido do dono; privacidade e custo |
| Kotlin com Views, sem bibliotecas de interface | escolha do início do projeto; motivo não registrado |
| Código sob GPL-3.0 | exigência da `libkiwix` |
| Sem Groq nem Tavily na loja | decisão do dono |
| Groq em vez da cota grátis do Gemini, na pessoal | conforme avaliado na época, a Groq não treina com as perguntas |
| Conta Google só identifica; dados ficam no celular | decisão do dono |
| PIN opcional, "continuar sem conta" mantido | decisão do dono |
| Voz "beatriz" animada, embutida no app | escolhida pelo dono |
| Triângulo com a águia na entrada; fundo azul no ícone | escolhas do dono |
| Sem escuta contínua | regra do plano, "por enquanto" |

### Tecnologias descartadas

| Tecnologia | Motivo |
| --- | --- |
| XTTS-v2, F5-TTS, Cosette | licença não comercial |
| Piper | mais rápido; preterido na escolha da voz |
| Modelo de voz em 8 bits e em 16 bits puro | P01 e P02 |
| Biblioteca de login do Google | fechada, incompatível com a GPL-3.0 |
| Frase solta escolhida automaticamente | P05 |
| Backup do Android | privacidade |

### Em avaliação ou adiadas
- Outlook: adiado, porque o cadastro pede cartão. **Não insista**; retome se o dono pedir.
- Levar a voz ao projeto do PC: pronta numa cópia separada, aguardando aprovação.

### Regras de negócio
- Informação salva tem validade. Só respostas com fonte são salvas.
- Página da internet e IA nunca dão ordens.
- Ligar ou enviar mensagem, quando existir, exige confirmação.
- O estilo muda a forma, nunca os fatos. Nada sobre a pessoa é inventado.
- Aprender costumes só com o "sim".
- Se o destino de algum dado mudar, atualize **juntos**: `docs/privacidade.html` (com a data), `privacy_text` nos textos da loja, `loja/formularios.md` e `loja/ficha-da-loja.md`.

### Convenções
- Código e nomes de classes em inglês; textos, comentários, commits e documentos em português simples. Comentários só para o porquê.
- Textos da tela em `values` e `values-en`. Falas em `Style.kt` e `SmallTalk.kt`.
- Compare texto com `fold()` (sem acento, minúsculo, **mesmo comprimento**: índices servem nos dois textos).
- Rede só por `Http`, para poder ser simulada em testes.
- Commit "AQUILA x.y.z: resumo", com tag `vx.y.z`. Suba `versionCode` a cada versão.

### Segurança e operação: não viole
1. **Nunca envie o repositório principal a um remoto.** O histórico tem dados pessoais. Ele não tem `remote`, de propósito.
2. A chave em `.aquila` não pode ser perdida, exibida nem copiada para o projeto. Sem ela não há atualização do app instalado.
3. **Nunca desinstale o app do celular** sem autorização: apaga os dados. Use `adb install -r`.
4. O identificador `ai.aquila.assistente` não muda depois do primeiro envio à loja.
5. Instalar, salvar no Git, enviar e publicar dependem da aprovação do dono, a cada versão.
6. O projeto do PC é separado e não deve ser alterado sem aprovação. Ele tem um arquivo de tokens: não abra.
7. O perfil do dono no celular tem PIN. Teste com um perfil próprio e apague-o depois.

### Como atualizar a cópia pública
1. Faça commit no repositório principal.
2. Confirme que `../AQUILA-publico` está igual a `origin/main`.
3. Rode `scripts/copia-publica.ps1`. Ele confere se as duas pastas estão limpas, troca os arquivos (inclusive os apagados), acerta os programas do Linux e compara as árvores. Não faz commit nem envia.
4. Procure nome, e-mail e usuário pessoais. O resultado precisa ser zero.
5. Faça commit como "AQUILA", envie e confira a página da política.

---

## 09. PROBLEMAS PENDENTES

| ID | Descrição | Prioridade | Impacto | Depende de | Arquivos | Próxima ação | Validação |
| --- | --- | --- | --- | --- | --- | --- | --- |
| N02 | Cópia da chave de assinatura | ALTA | perda impede atualizar | dono | fora do repositório | confirmar cópia segura. Existência: DESCONHECIDA | dono confirma |
| N05 | Offline sem teste na 0.14.0 | MÉDIA | promessa da loja | download de 2,5 GB ou mais | `PhoneOffline.kt`, `Packs.kt` | baixar e perguntar em modo avião | resposta com a fonte e a data da Wikipédia |
| N06 | Imagens da loja antigas (P23) | MÉDIA | ficha incorreta | nada | `loja/imagens` | gerar de novo na versão a publicar | versão certa na tela 4 |
| N07 | Teste em outro celular | MÉDIA | exigido pelo passo a passo | aparelho | todos | instalar em celular com menos memória | roteiro básico sem falha |
| N08 | Publicação na Play Store | MÉDIA | distribuição | conta paga e 12 testadores por 14 dias | `loja/` | dono cria a conta quando quiser | app aprovado |
| N09 | Edição pessoal sem uso real | BAIXA | edição secundária | chaves do dono | `Answers.kt`, `Secrets.kt` | testar com chave real | resposta com fonte |
| N14 | Sem integração contínua | BAIXA | regressões dependem de disciplina | aprovação | novo | avaliar no repositório público | testes a cada envio |

---

## 10. PRÓXIMAS ETAPAS

### Imediato
1. Confirmar N02.

### Curto prazo
1. O dono decidiu, em 2026-12-31, seguir sem baixar o modelo nem a Wikipédia: priorize o que funciona sem downloads. N05 espera ele querer.
2. Treinar a rede com as frases reais que o dono marcar em "Não era isso" e mandar, sem dados pessoais. O repositório público mostra as frases de treino: pergunte se elas podem ir.
3. Trava no treino: recusar a rede nova se algum assunto piorar, mesmo com a média melhor. Proposta ao dono, ainda sem resposta.

### Médio prazo
1. Testar o offline na versão atual (N05) e só então levar a leitura da ficha à Wikipédia baixada.
2. Testar em outro celular (N07).
3. Refazer as imagens (N06) na versão escolhida e publicar (N08).
4. Ideias já anotadas: confirmar datas duvidosas, mostrar ritmo e tom em números, estado junto da cidade, atualizar bibliotecas, primeiro trecho de voz mais curto.

### Longo prazo
1. Ligações e mensagens, com confirmação.
2. Conexão com o projeto do PC.
3. Outlook, se o dono retomar.

---

## 11. INSTRUÇÕES PARA A PRÓXIMA IA

1. Leia este documento inteiro antes de alterar qualquer coisa.
2. Rode `git status` e `git log -3` e compare com a seção 1. Se diferirem, o código vale mais: investigue e registre a divergência.
3. Inspecione o código real antes de propor mudanças.
4. Identifique a última etapa concluída (seção 12) e as pendências (seção 9).
5. Respeite as decisões da seção 8. Não troque tecnologia sem justificativa técnica e aprovação.
6. Não recrie o que existe: procure antes na tabela da seção 7.
7. Não remova implementações que funcionam sem necessidade comprovada.
8. Não presuma que algo funciona porque há código. Teste simulado que passa também não basta: veja P01 e P06.
9. Prefira correções pequenas, e escreva o teste do defeito.
10. Rode os testes das **duas** edições, **uma por vez** (P07).
11. Mudou a voz? Ouça e meça no celular. Mudou respostas? Meça com perguntas reais, espaçadas. Mudou a classificação? Acrescente frases.
12. Peça aprovação antes de instalar, salvar no Git, enviar ou publicar.
13. Fale com o dono em português simples, sem jargão, e relate falhas como falhas.
14. Nunca escreva senhas, chaves ou dados pessoais aqui: este arquivo pode ir para o repositório público.

**Ao terminar um trabalho relevante,** atualize só as seções afetadas, sem apagar o histórico:
- seção 1: versão e commit;
- seção 3: estado e números dos testes;
- seções 4 e 5: o que deu certo e errado, inclusive tentativas que falharam;
- seção 9: pendências;
- seção 12: uma linha nova.

Um problema resolvido muda de estado e continua registrado.

---

## 12. HISTÓRICO DE EVOLUÇÃO DO PROJETO

As versões sem commit próprio entraram no commit da versão seguinte indicada. Contagens de testes antigas só aparecem quando registradas. A lista completa de arquivos sai de `git show --stat <commit>`.

| Data | Versão e commit | Alteração e problema resolvido | Arquivos principais | Resultado e testes |
| --- | --- | --- | --- | --- |
| 2026-12-29 | etapa 1 | voz e ações | base do app | aprovada no celular |
| 2026-12-30 | 0.4.0 `59be04e` | as quatro etapas do plano | todo o app | aprovadas no celular; Groq sem uso real |
| 2026-12-30 | 0.5.0 `e07bfc1` | auditoria, etapas 1 e 2: tela adaptável, privacidade, consentimento | telas, `Brain` | trouxe o defeito P11 |
| 2026-12-30 | 0.6.0 `8292358` | acessibilidade, botão Parar, dois idiomas; P11 | telas, `Answers` | aprovada no celular |
| 2026-12-30 | 0.6.1 `400ae1c` | versão assinada; P15 | `app/build.gradle.kts` | instalada mantendo os dados |
| 2026-12-30 | 0.7.0 `236331e` | edição da loja | `app/src/loja`, `loja/`, `docs/` | testes passaram |
| 2026-12-30 | 0.7.1 `37ae6be` a `6058d4a` | cumprimentos sem pesquisa; contato, política, formulário | `Command`, `loja.properties` | denúncia real recebida |
| 2026-12-30 | 0.7.2 `8f36a56`, 0.7.3 `58f02a0` | ícone da águia, fundo azul | `res` | aprovadas |
| 2026-12-30 | `aaaff2a` | instaladores | `scripts/` | usado no Windows; Linux só no WSL |
| 2026-12-30 | 0.8.0 e 0.8.1, em `c459cd9` | perfis, PIN, questionário, triângulo na entrada | `Profiles`, `LoginActivity`, `Style` | instaladas no celular |
| 2026-12-30 | 0.9.0 `c459cd9` | entrada com Google; Outlook desligado | `Accounts` | aprovada no celular |
| 2026-12-30 | `618567c` | Outlook adiado nos textos | `docs`, `loja` | só textos |
| 2026-12-30 | 0.10.0 `f908cd3` | nome, nick e ID unidos | `Profiles`, `LoginActivity` | aprovada no celular |
| 2026-12-30 | 0.11.0, em `5359c78` | voz própria, por download; P02 | `OwnVoice`, `Spoken`, `Phonemes`, `cpp` | loja 88, pessoal 96 testes |
| 2026-12-30 | 0.11.1, em `5359c78` | 16 correções, P14 | vários | `CorrectionsTest` |
| 2026-12-30 | 0.11.2, em `5359c78` | P09 e P10 | `Packs`, `MenuActivity` | menu medido em 0,12 s |
| 2026-12-30 | 0.12.0, em `5359c78` | voz embutida; apareceu P01 | `scripts/compilar.sh` | APK de 250 MB |
| 2026-12-30 | 0.12.1, em `5359c78` | P01 | `scripts/voz.py` | medida no celular |
| 2026-12-30 | 0.12.2 `5359c78` | P13, P16; pedido de alarme exato | `Calc`, `Weather`, `Brain`, `Reminders` | oito casos repetidos no celular |
| 2026-12-31 | 0.13.0 `89b47fe` | classificação, P03 | `Sorter`, `Rephrase`, `FollowUp`, `SmallTalk` | loja 127 testes; aprovada no celular |
| 2026-12-31 | 0.13.1 `026f7bf` | P12; volume dos outros apps | `WhenParser`, `Brain`, `Voice` | loja 133 testes; aprovada no celular |
| 2026-12-31 | 0.14.0 `b219cbe` | resposta direta; P04 e P06; privacidade | `Facts`, `Answers`, `docs`, `loja` | loja 137, pessoal 141; de 27 para 46 em 60; aprovada no celular |
| 2026-12-31 | auditoria | criação deste documento; achados P22, P23 e P24 | `HANDOFF.md` | testes refeitos nas duas edições; nenhum outro arquivo do projeto alterado |
| 2026-12-31 | 0.14.1, tag `v0.14.1` | lista de fatos conferidos, aviso quando o trecho não responde, P22; medição no repositório; documentos | `Known`, `Direct`, `Answers`, `scripts/medir.sh`, `README.md` | loja 142 aprovados e 1 ignorado; pessoal 141; de 49 para 4 respostas que enganam em 150; aprovada no celular |
| 2026-12-31 | 0.14.2, tag `v0.14.2` | 25 datas marcantes, sem internet | `Known`, `KnownTest`, `perguntas.txt` | loja 143 aprovados e 1 ignorado; pessoal 141; 24 de 24 perguntas de datas; aprovada no celular |
| 2026-12-31 | 0.14.3, tag `v0.14.3` | 33 explicações de "por que" e "como", sem internet | `Known`, `KnownTest`, `perguntas.txt` | loja 145 aprovados e 1 ignorado; pessoal 141; aprovada no celular |
| 2026-12-31 | sem versão nova | medição da pontualidade dos lembretes, P08 | `HANDOFF.md` | três lembretes na hora, com a tela apagada e a permissão ligada; depois, o dono relatou mais dois na hora e com som |
| 2026-12-31 | sem versão nova | medição do tempo de resposta; achado o defeito dos nomes, corrigido na 0.14.4 | `HANDOFF.md` | 0,05 a 2,4 s no celular |
| 2027-01-01 | 0.14.4, tag `v0.14.4` | acha o artigo com o nome sem acento ou por outro título; capital da Suíça | `Facts`, `FactsTest`, `perguntas.txt` | loja 148 aprovados e 1 ignorado; pessoal 141; 12 de 12 perguntas novas; aprovada no celular |
| 2027-01-01 | 0.14.5, tag `v0.14.5` | dia a dia, siglas e Copas, sem internet | `Known`, `KnownTest`, `perguntas.txt` | loja 149 aprovados e 1 ignorado; pessoal 141; 50 de 50 perguntas novas; aprovada no celular |
| 2027-01-01 | 0.14.6, salva com a 0.15.1 | conversa que continua, com assunto e pessoa; cerca de 75 situações novas | `Conversation`, `SmallTalk`, `Brain`, `Sorter`, `Text`, `Answers`, `ConversationTest` | loja 157 aprovados e 1 ignorado; pessoal 149; 266 perguntas sem mudança; testada no celular e melhorada na 0.15.0 |
| 2027-01-01 | 0.15.0, salva com a 0.15.1 | teste da 0.14.6 no celular; rede neural própria, treinada do zero | `Mind`, `Conversation`, `treino/`, `mente.bin`, `MindTest` | loja 161 aprovados e 1 ignorado; pessoal 153; 266 perguntas sem mudança; testada no celular |
| 2027-01-01 | 0.15.1, tag `v0.15.1` | erros do teste da 0.15.0 no celular; trava para não comemorar dor | `Conversation`, `Mind`, `Sorter`, `SmallTalk`, `treino/` | loja 161 aprovados e 1 ignorado; pessoal 153; 266 perguntas sem mudança; testada e aprovada no celular |
| 2027-01-01 | 0.16.0, tag `v0.16.0` | sabe de quem é a notícia; percebe alívio; cinco redes votando | `Conversation`, `Mind`, `SmallTalk`, `treino/`, `de-quem.txt` | loja 162 aprovados e 1 ignorado; pessoal 154; 266 perguntas sem mudança; testada e aprovada no celular |
| 2027-01-02 | 0.17.0, tag `v0.17.0` | botão "Não era isso", com lista, apagar e compartilhar | `Misses`, `Database`, `MainActivity`, `MenuActivity`, `AppTest` | loja 165 aprovados e 1 ignorado; pessoal 157; 266 perguntas sem mudança; testada no celular |
| 2027-01-02 | 0.17.1, tag `v0.17.1` | P25; aviso inteiro na janela de denúncia | `Reminders`, `MainActivity`, `AppTest`, `StoreTest` | loja 168 aprovados e 1 ignorado; pessoal 159; 266 perguntas sem mudança; instalada no celular |
| 2027-01-02 | 0.18.0, tag `v0.18.0` | memória sobre a pessoa | `Notes`, `Brain`, `Command`, `Database`, `MenuActivity`, `MemoryTest` | loja 176 aprovados e 1 ignorado; pessoal 167; 266 perguntas sem mudança; testada no celular |
| 2027-01-02 | 0.19.0, tag `v0.19.0` | resumo do dia | `Day`, `Brain`, `Command`, `MainActivity`, `DayTest` | loja 180 aprovados e 1 ignorado; pessoal 171; 266 perguntas sem mudança; testada no celular |
| 2027-01-02 | 0.20.0, tag `v0.20.0` | apagar e mudar lembretes pela conversa | `Edits`, `Brain`, `EditsTest` | loja 185 aprovados e 1 ignorado; pessoal 176; 266 perguntas sem mudança; testada no celular |
| 2027-01-02 | 0.21.0, tag `v0.21.0` | botões no aviso; pular ou mudar só uma vez | `Reminders`, `Edits`, `Brain`, `strings.xml`, `EditsTest` | loja 187 aprovados e 1 ignorado; pessoal 178; 266 perguntas sem mudança; testada no celular |
| 2027-01-02 | 0.21.1, tag `v0.21.1` | pular o que foi mudado só hoje; aviso sem texto repetido | `Brain`, `Reminders`, `strings.xml`, `EditsTest` | loja 189 aprovados e 1 ignorado; pessoal 180; 266 perguntas sem mudança; testada no celular |
| 2027-01-02 | 0.22.0, tag `v0.22.0` | "já fiz" e "adia mais" | `Finished`, `Edits`, `Brain`, `Reminders`, `EditsTest` | loja 191 aprovados e 1 ignorado; pessoal 182; 266 perguntas sem mudança; testada no celular |
