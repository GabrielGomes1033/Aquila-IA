# Leva o codigo da ultima versao salva no Git para ..\AQUILA-publico, sem o historico, e deixa pronto para o commit.
# Nao faz commit nem envia nada para a internet. O passo a passo esta na secao 8 do HANDOFF.md.
param([string]$Destino)
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot -Parent
if (-not $Destino) { $Destino = Join-Path (Split-Path $raiz -Parent) 'AQUILA-publico' }
if (git -C $raiz status --porcelain --untracked-files=no) { throw 'Ha mudancas que ainda nao foram salvas no Git.' }
if (Select-String -Path (Join-Path $raiz 'docs\privacidade.html') -Pattern 'A-DEFINIR' -Quiet) { throw 'Falta preencher docs\privacidade.html.' }
# nada pessoal pode ir junto: nome e e-mail do Git e pasta do usuario
$pessoal = @((git -C $raiz config user.name), (git -C $raiz config user.email), $env:USERNAME) | Where-Object { $_ }
foreach ($texto in $pessoal) {
    if (git -C $raiz grep -i -l -F -e $texto HEAD) { throw 'O codigo contem seu nome, e-mail ou usuario. Tire antes de publicar.' }
}
if (-not (Test-Path (Join-Path $destino '.git'))) { throw "A pasta $destino nao existe ou nao e um repositorio do Git." }
if (git -C $destino status --porcelain) { throw "Ha mudancas em $destino que nao foram salvas. Confira antes." }
# troca todos os arquivos, para que os apagados no projeto tambem sumam da copia. O que havia esta salvo no Git dela
git -C $destino rm -r -q .
if ($LASTEXITCODE -ne 0) { throw 'O Git nao conseguiu limpar a copia.' }
$pacote = Join-Path ([IO.Path]::GetTempPath()) "aquila-publico-$PID.zip"
git -C $raiz archive --format=zip -o $pacote HEAD
if ($LASTEXITCODE -ne 0) { throw 'O Git nao conseguiu copiar.' }
Expand-Archive $pacote $destino -Force
Remove-Item $pacote
git -C $destino add -A
# o Windows nao guarda quais arquivos sao programas do Linux
foreach ($linha in git -C $raiz ls-files -s) { if ($linha -match '^100755 .*\t(.+)$') { git -C $destino update-index --chmod=+x $Matches[1] } }
if ((git -C $destino write-tree) -ne (git -C $raiz rev-parse 'HEAD^{tree}')) { throw 'A copia ficou diferente da versao salva.' }
Write-Output "Pronto: $destino. Confira com 'git status' antes do commit."
