#!/usr/bin/env bash
# Roda dentro do WSL, sem outro Gradle aberto: mede as respostas da edição da loja com a Wikipédia real. Uso: medir.sh <projeto> [pasta]
# As páginas ficam guardadas na pasta: a segunda vez é rápida. Apague a pasta para medir com páginas novas.
set -euo pipefail
origem="$1"
export AQUILA_MEDIR="${2:-$HOME/aquila-medicao}"
export ANDROID_HOME="${ANDROID_HOME:-/opt/android}"
destino="$HOME/aquila-celular"
mkdir -p "$destino" "$AQUILA_MEDIR"
tar -C "$origem" --exclude=./build --exclude=./app/build --exclude=./.gradle --exclude=./.git --exclude='*.apk' --exclude='*.aab' -cf - . | {
    rm -rf "$destino/app/src"
    tar -C "$destino" -xf -
}
cd "$destino"
sed -i 's/\r$//' gradlew
bash ./gradlew --console=plain -q :app:testLojaDebugUnitTest --tests '*Medicao' --rerun
grep -E '^(ERRA|avisa|TOTAL|==)' "$AQUILA_MEDIR/resultado.txt"
