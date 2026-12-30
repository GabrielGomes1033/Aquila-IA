@echo off
rem Clique duas vezes: compila a AQUILA e instala no celular ligado pelo cabo.
title AQUILA - instalar no celular
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\instalar.ps1" %*
echo.
pause
