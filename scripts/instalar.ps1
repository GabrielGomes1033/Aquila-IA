# Instala o APK no celular ligado pelo cabo USB, com a depuracao USB ativada, e abre o aplicativo.
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android\platform-tools\adb.exe'
$apk = Join-Path (Split-Path $PSScriptRoot -Parent) 'AQUILA-celular.apk'
if (-not (Test-Path $adb)) { throw 'adb nao encontrado.' }
if (-not (Test-Path $apk)) { throw 'APK nao encontrado. Rode antes scripts\compilar.ps1' }
& $adb install -r $apk
if ($LASTEXITCODE -ne 0) { throw 'Nao instalou: confira o cabo e a depuracao USB.' }
& $adb shell am start -n ai.aquila.celular/.MainActivity | Out-Null
Write-Output 'AQUILA instalada e aberta no celular.'
