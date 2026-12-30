# Testa e gera AQUILA-celular.apk usando o Android SDK que está no WSL (Ubuntu).
# Com -Loja, gera AQUILA-loja.aab para a Play Store.
param([switch]$Loja)
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot -Parent
function ConvertTo-Linux($p) { '/mnt/' + $p.Substring(0, 1).ToLower() + $p.Substring(2).Replace('\', '/') }
$linux = ConvertTo-Linux $raiz
# a chave que assina o aplicativo fica fora do projeto: sem ela nao da para atualizar
$chaves = ConvertTo-Linux (Join-Path $env:USERPROFILE '.aquila')
wsl -d Ubuntu -- bash "$linux/scripts/compilar.sh" "$linux" "$chaves" $(if ($Loja) { 'loja' } else { 'pessoal' })
if ($LASTEXITCODE -ne 0) { throw 'A compilacao falhou. Veja as mensagens acima.' }
