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
# a voz da AQUILA, 163 MB: grande demais para o Git. Baixada, preparada e conferida uma vez. Só entra no aplicativo final
voz="$HOME/aquila-voz.onnx"
confere() { echo "$1  $2" | sha256sum -c --status 2>/dev/null; }
pronta=b5abf008dd294b34fa5a1001a217787b8f44a999d61989ce8aa04d00ec77c0c1
if ! confere $pronta "$voz"; then
    echo "Preparando a voz da AQUILA (baixa 326 MB)..."
    oficina="$HOME/aquila-voz"
    mkdir -p "$oficina"
    original=b0c55f6b4125b551159bc13b6d27a31750f670392dacf0c7e829b1a7b304d1c7
    confere $original "$oficina/model.onnx" || curl -fL --retry 3 -o "$oficina/model.onnx" https://huggingface.co/empiriolabsai/canora-portuguese/resolve/31b9c7c904c196c84c530df7d3211e64dc8cd4b4/onnx/model.onnx
    confere $original "$oficina/model.onnx" || { echo "O arquivo da voz veio diferente do esperado"; exit 1; }
    python3 -m venv "$oficina/venv"
    "$oficina/venv/bin/pip" install -q onnx==1.24.0
    "$oficina/venv/bin/python" "$destino/scripts/voz.py" "$oficina/model.onnx" "$voz"
    confere $pronta "$voz" || { echo "A voz preparada saiu diferente da testada"; exit 1; }
fi
mkdir -p "$destino/app/src/release/assets"
cp "$voz" "$destino/app/src/release/assets/voz.onnx"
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
