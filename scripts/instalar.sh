#!/usr/bin/env bash
# Compila a versão atual e instala no celular ligado pelo cabo USB, por cima da anterior. Nunca desinstala nada.
# Uso: bash scripts/instalar.sh [--pessoal] [--sem-compilar]
# Precisa de Java 17 ou mais novo, Android SDK e da pasta com a chave de assinatura (~/.aquila ou AQUILA_CHAVES).
set -euo pipefail
erro() { echo "Não deu certo: $*" >&2; exit 1; }

edicao=loja compilar=sim
for opcao in "$@"; do
    case "$opcao" in
        --pessoal) edicao=pessoal ;;
        --sem-compilar) compilar=nao ;;
        *) erro "opção desconhecida: $opcao" ;;
    esac
done
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [ "$edicao" = loja ]; then id=ai.aquila.assistente apk="$raiz/AQUILA-loja.apk"; else id=ai.aquila.celular apk="$raiz/AQUILA-celular.apk"; fi

if [ -z "${ANDROID_HOME:-}" ]; then
    for pasta in "$HOME/Android/Sdk" /opt/android; do [ -d "$pasta" ] && { export ANDROID_HOME="$pasta"; break; }; done
fi
chaves="${AQUILA_CHAVES:-$HOME/.aquila}"
adb="${AQUILA_ADB:-$(command -v adb || echo "${ANDROID_HOME:-}/platform-tools/adb")}"
arquivo="$apk"
# no Linux dentro do Windows (WSL), quem enxerga o cabo USB é o adb do Windows
if grep -qi microsoft /proc/version 2>/dev/null && [ -z "${AQUILA_ADB:-}" ]; then
    windows="$(wslpath "$(cd /mnt/c && cmd.exe /c 'echo %USERPROFILE%' 2>/dev/null | tr -d '\r')")"
    adb="$windows/AppData/Local/Android/platform-tools/adb.exe"
    arquivo="$(wslpath -w "$raiz")\\$(basename "$apk")"
    [ -f "$chaves/chave.properties" ] || chaves="$windows/.aquila"
fi
[ -x "$adb" ] || erro "o adb não foi encontrado. Instale o pacote adb ou o Android SDK."

# confere o celular antes de compilar, para não fazer esperar à toa
celulares="$("$adb" devices | tr -d '\r' | tail -n +2 | grep -E '[^[:space:]]+[[:space:]]+[^[:space:]]+' || true)"
[ -n "$celulares" ] || erro "nenhum celular encontrado. Ligue o cabo e ative a Depuração USB."
[ "$(wc -l <<< "$celulares")" -eq 1 ] || erro "há mais de um celular conectado. Deixe só um."
case "$(awk '{print $2}' <<< "$celulares")" in
    device) ;;
    unauthorized) erro "o celular não autorizou este computador. Desbloqueie a tela, toque em Permitir e tente de novo." ;;
    no) erro "o Linux não deixou acessar o celular. Instale o pacote android-sdk-platform-tools-common e religue o cabo." ;;
    *) erro "o celular não está respondendo. Desligue e ligue o cabo." ;;
esac

if [ "$compilar" = sim ]; then
    echo "Testando e compilando. Leva cerca de um minuto..."
    bash "$raiz/scripts/compilar.sh" "$raiz" "$chaves" "$edicao" || erro "a compilação falhou. O motivo está acima."
fi
[ -f "$apk" ] || erro "o APK não existe. Rode de novo sem --sem-compilar."

echo "Instalando..."
"$adb" install -r "$arquivo" || erro "o Android recusou a instalação. O motivo está acima. Nada foi apagado do celular."
"$adb" shell am start -n "$id/ai.aquila.celular.MainActivity" > /dev/null
versao="$("$adb" shell dumpsys package "$id" | tr -d '\r' | sed -n 's/.*versionName=//p' | head -n 1)"
echo "Pronto: AQUILA $versao instalada e aberta no celular."
