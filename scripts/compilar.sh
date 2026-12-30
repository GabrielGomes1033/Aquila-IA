#!/usr/bin/env bash
# Roda dentro do WSL: testa, confere e gera o APK assinado. Uso: compilar.sh <projeto> <chaves> [pessoal|loja]
set -euo pipefail
origem="$1"
export AQUILA_CHAVES="${2:?Falta a pasta das chaves}"
[ -f "$AQUILA_CHAVES/chave.properties" ] || { echo "Chave de assinatura não encontrada em $AQUILA_CHAVES"; exit 1; }
destino="$HOME/aquila-celular"
export ANDROID_HOME="${ANDROID_HOME:-/opt/android}"
mkdir -p "$destino"
# compila fora do OneDrive; só copia o código, sem apagar nada na origem
tar -C "$origem" --exclude=./build --exclude=./app/build --exclude=./.gradle --exclude='*.apk' --exclude='*.aab' -cf - . | {
    rm -rf "$destino/app/src"
    tar -C "$destino" -xf -
}
cd "$destino"
sed -i 's/\r$//' gradlew
if [ "${3:-pessoal}" = loja ]; then
    bash ./gradlew --console=plain --continue :app:testLojaDebugUnitTest :app:lintLojaDebug :app:bundleLojaRelease :app:assembleLojaRelease
    cp app/build/outputs/bundle/lojaRelease/app-loja-release.aab "$origem/AQUILA-loja.aab"
    cp app/build/outputs/apk/loja/release/app-loja-release.apk "$origem/AQUILA-loja.apk"
    echo "Pacote da Play Store pronto: AQUILA-loja.aab. Para instalar no celular: AQUILA-loja.apk"
else
    bash ./gradlew --console=plain --continue :app:testPessoalDebugUnitTest :app:lintPessoalDebug :app:assemblePessoalRelease
    cp app/build/outputs/apk/pessoal/release/app-pessoal-release.apk "$origem/AQUILA-celular.apk"
    echo "APK pronto: AQUILA-celular.apk"
fi
