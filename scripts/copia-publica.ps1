# Copia o codigo da ultima versao salva no Git para ..\AQUILA-publico, sem o historico. Nao envia nada para a internet.
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot -Parent
$destino = Join-Path (Split-Path $raiz -Parent) 'AQUILA-publico'
if (Test-Path $destino) { throw "A pasta $destino ja existe. Mova ou apague antes." }
if (git -C $raiz status --porcelain) { throw 'Ha mudancas que ainda nao foram salvas no Git.' }
if (Select-String -Path (Join-Path $raiz 'docs\privacidade.html') -Pattern 'A-DEFINIR' -Quiet) { throw 'Falta preencher docs\privacidade.html.' }
# nada pessoal pode ir junto: nome e e-mail do Git e pasta do usuario
$pessoal = @((git -C $raiz config user.name), (git -C $raiz config user.email), $env:USERNAME) | Where-Object { $_ }
foreach ($texto in $pessoal) {
    if (git -C $raiz grep -i -l -F -e $texto HEAD) { throw 'O codigo contem seu nome, e-mail ou usuario. Tire antes de publicar.' }
}
$pacote = Join-Path $env:TEMP 'aquila-publico.zip'
git -C $raiz archive --format=zip -o $pacote HEAD
if ($LASTEXITCODE -ne 0) { throw 'O Git nao conseguiu copiar.' }
Expand-Archive $pacote $destino
Remove-Item $pacote
Write-Output "Pronto: $destino. Confira os arquivos antes de publicar."
