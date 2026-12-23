#!/bin/bash
# Gera o APK assinado e o arquivo que avisa os aparelhos da versão nova.
# Antes de rodar: aumente versionCode e versionName em app/build.gradle.kts
# Uso: ./publicar.sh "O que mudou nesta versão"
set -e
cd "$(dirname "$0")"
[ -f chave/chave.properties ] || { echo "Falta a pasta chave/ com a assinatura."; exit 1; }
./gradlew :app:testDebugUnitTest :app:assembleRelease
mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk dist/Orion.apk
CODIGO=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)
NOME=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
# O APK vai antes, sozinho, e o aviso aponta para esse envio: assim ninguém recebe o aviso novo com o arquivo velho
git add -A && git commit -qm "APK $NOME" && COMMIT=$(git rev-parse HEAD)
SOMA=$( (shasum -a 256 dist/Orion.apk 2>/dev/null || sha256sum dist/Orion.apk) | cut -d' ' -f1)
NOVIDADES="${1:-Melhorias e correções}" CODIGO=$CODIGO NOME=$NOME SOMA=$SOMA COMMIT=$COMMIT python3 - <<'P'
import json, os
e = os.environ
json.dump({"codigo": int(e["CODIGO"]), "nome": e["NOME"],
  "apk": f"https://raw.githubusercontent.com/traderlive2026/orion/{e['COMMIT']}/dist/Orion.apk",
  "sha256": e["SOMA"], "novidades": e["NOVIDADES"]}, open("dist/versao.json", "w"), ensure_ascii=False, indent=2)
P
echo "Pronto: versão $NOME em dist/. Agora envie para o GitHub (git add, commit e push)."
