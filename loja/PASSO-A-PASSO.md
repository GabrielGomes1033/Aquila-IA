# Como publicar a AQUILA na Play Store

A edição da loja é separada da pessoal: tem outro identificador (`ai.aquila.assistente`), então as duas convivem no mesmo
celular. O identificador **não pode mudar** depois do primeiro envio.

## 1. Criar o que só você pode criar

1. ~~**E-mail** só para o app.~~ Feito: `AquilaTechnology@proton.me`. Ele fica público na loja.
2. ~~**Formulário do Google** para as denúncias~~ Feito e testado. Para refazer: crie com três perguntas de *parágrafo*, nesta ordem: Motivo, Pergunta, Resposta.
   - O jeito mais rápido é colar `criar-formulario.gs` em script.google.com e executar uma vez: ele cria tudo e mostra o link preenchido.
   - Não exija login nem colete e-mails. Nenhuma pergunta deve ser obrigatória.
   - Nos três pontos, use **Gerar link preenchido**, escreva algo em cada campo e copie o link. Os números `entry.123...` são os campos.
   - Endereço do formulário: o do link, trocando `viewform?...` por `formResponse`.
   - Leia as denúncias com frequência e apague as que passarem de 12 meses, como a política promete.
3. **Repositório público** para o código, exigido pela GPL-3.0, com GitHub Pages ligado na pasta `docs` para a política.
4. **Conta de desenvolvedor** no Google Play: taxa única de US$ 25 e documento de identidade. A loja mostra dados do
   desenvolvedor, como nome legal; veja na tela o que ficará público.

## 2. Preencher

Feito: os dados públicos estão em `loja.properties`. Se a política mudar, atualize a data em `docs/privacidade.html`.

## 3. Publicar o código

```powershell
.\scripts\copia-publica.ps1   # cria ..\AQUILA-publico, sem o histórico do Git, que contém seu nome e e-mail
```

Confira a pasta e envie ao repositório. A cada versão publicada na loja, publique também o código dela.

## 4. Gerar o pacote

```powershell
.\scripts\compilar.ps1 -Loja   # gera AQUILA-loja.aab; recusa se faltar algum dado
```

## 5. No Play Console

1. Crie o app e aceite a Assinatura de apps do Google Play.
2. Preencha a ficha com `ficha-da-loja.md` e as imagens de `loja/imagens`. A quarta tela mostra o contato e a versão: gere-a de novo
   se um deles mudar.
3. Responda aos formulários com `formularios.md`.
4. Contas pessoais novas: teste fechado com **12 pessoas por 14 dias seguidos** antes de pedir a publicação.

## Antes de enviar, confirme

- [ ] Uma denúncia de teste chegou ao formulário.
- [ ] A política abre no navegador sem login e mostra o contato certo.
- [ ] O nome AQUILA não é marca registrada de outro aplicativo (pesquise no INPI e na loja).
- [ ] O app foi testado em pelo menos mais um celular, de preferência com menos memória.
- [ ] O Open-Meteo grátis só aceita uso não comercial: sem anúncios nem assinatura.

## Entrada com Outlook (adiada)

O botão só aparece depois deste cadastro. É preciso ter uma conta do Azure. A gratuita pede telefone
e cartão de crédito para verificação.

1. Abra https://entra.microsoft.com e vá em **Entra ID > App registrations > New registration**.
2. Nome: `AQUILA`. Em **Supported account types**, escolha **Any Entra ID Tenant + Personal Microsoft accounts**. Toque em **Register**.
3. Em **Authentication > Add Redirect URI**, escolha **Mobile and desktop applications** e coloque `ai.aquila.assistente://entrar`.
   Para a edição pessoal, acrescente `ai.aquila.celular://entrar`.
4. Deixe **Allow public client flows** desligado: a entrada pelo navegador não usa essa opção. Não crie senha nem segredo.
5. Em **Overview**, copie o **Application (client) ID** para `microsoft.cliente`, em `loja.properties`, e gere o app de novo.
6. Antes de publicar, volte a citar o Outlook e a Microsoft em `docs/privacidade.html`, `formularios.md` e `ficha-da-loja.md`.
