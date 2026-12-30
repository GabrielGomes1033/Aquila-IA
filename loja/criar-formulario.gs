// Cria o formulário de denúncias da AQUILA na conta do Google de quem executa.
// Cole em https://script.google.com e clique em Executar uma vez só: cada execução cria outro formulário.
function criarFormulario() {
  const form = FormApp.create('Denúncias da AQUILA', true)
    .setDescription('Recebe as respostas da IA denunciadas no aplicativo AQUILA. Não escreva dados pessoais.')
    .setCollectEmail(false)
    .setLimitOneResponsePerUser(false);

  // a ordem importa: motivo, pergunta, resposta
  const exemplo = form.createResponse();
  ['Motivo', 'Pergunta', 'Resposta'].forEach(titulo => {
    const campo = form.addParagraphTextItem().setTitle(titulo).setRequired(false);
    exemplo.withItemResponse(campo.createResponse(titulo.toLowerCase()));
  });

  Logger.log('COPIE ESTE LINK:\n' + exemplo.toPrefilledUrl());
  Logger.log('Para ler as denúncias:\n' + form.getEditUrl());
}
