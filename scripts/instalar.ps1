# Compila a versão atual e instala no celular ligado pelo cabo USB, por cima da anterior. Nunca desinstala nada.
# -Pessoal: edição pessoal em vez da edição da loja. -SemCompilar: usa o último APK gerado.
param([switch]$Pessoal, [switch]$SemCompilar)
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot -Parent
$adb = if ($env:AQUILA_ADB) { $env:AQUILA_ADB } else { Join-Path $env:LOCALAPPDATA 'Android\platform-tools\adb.exe' }
$apk = Join-Path $raiz $(if ($Pessoal) { 'AQUILA-celular.apk' } else { 'AQUILA-loja.apk' })
$id = if ($Pessoal) { 'ai.aquila.celular' } else { 'ai.aquila.assistente' }

try {
    if (-not (Test-Path $adb)) { throw "O adb não foi encontrado em $adb." }
    # confere o celular antes de compilar, para não fazer esperar à toa
    $celulares = @(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\S+\s+\S+' })
    if ($celulares.Count -eq 0) { throw 'Nenhum celular encontrado. Ligue o cabo e ative a Depuração USB.' }
    if ($celulares.Count -gt 1) { throw 'Há mais de um celular conectado. Deixe só um.' }
    if ($celulares[0] -match 'unauthorized') { throw 'O celular não autorizou este computador. Desbloqueie a tela, toque em Permitir e tente de novo.' }
    if ($celulares[0] -notmatch '\sdevice$') { throw 'O celular não está respondendo. Desligue e ligue o cabo.' }

    if (-not $SemCompilar) {
        Write-Host 'Testando e compilando. Leva cerca de um minuto...'
        if ($Pessoal) { & "$PSScriptRoot\compilar.ps1" } else { & "$PSScriptRoot\compilar.ps1" -Loja }
    }
    if (-not (Test-Path $apk)) { throw 'O APK não existe. Rode de novo sem -SemCompilar.' }

    Write-Host 'Instalando...'
    & $adb install -r $apk
    if ($LASTEXITCODE -ne 0) { throw 'O Android recusou a instalação. O motivo está acima. Nada foi apagado do celular.' }
    & $adb shell am start -n "$id/ai.aquila.celular.MainActivity" | Out-Null
    $versao = (& $adb shell dumpsys package $id | Select-String 'versionName=(\S+)' | Select-Object -First 1).Matches.Groups[1].Value
    Write-Host "Pronto: AQUILA $versao instalada e aberta no celular." -ForegroundColor Green
} catch {
    Write-Host "Não deu certo: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
