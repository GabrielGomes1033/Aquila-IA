# Cria na Área de Trabalho o botão "Instalar AQUILA no celular". Rode de novo se mudar a pasta do projeto de lugar.
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot -Parent
$atalho = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path ([Environment]::GetFolderPath('Desktop')) 'Instalar AQUILA no celular.lnk'))
$atalho.TargetPath = Join-Path $raiz 'Instalar no celular.cmd'
$atalho.WorkingDirectory = $raiz
$atalho.IconLocation = Join-Path $PSScriptRoot 'aquila.ico'
$atalho.Description = 'Compila a AQUILA e instala no celular ligado pelo cabo'
$atalho.Save()
Write-Host "Botão criado: $($atalho.FullName)"
