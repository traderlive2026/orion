#!/bin/bash
# Publica a versão nova do painel, sem perguntas. Senha, listas e TVs continuam como estão.
cd "$(dirname "$0")" || exit 1
W="npx --yes wrangler@4.177.0"
export WRANGLER_SEND_METRICS=false
parar() { echo; echo "PAROU: $1"; echo "Tire uma foto desta tela e mande para o Claude."; read -r -p "Enter para fechar."; exit 1; }

echo "=== Atualizando o painel do Órion ==="
command -v node >/dev/null || for d in /opt/homebrew/bin /usr/local/bin "$HOME"/.nvm/versions/node/*/bin; do [ -x "$d/node" ] && export PATH="$d:$PATH"; done
command -v node >/dev/null || parar "falta o Node.js. Instale em https://nodejs.org e abra este arquivo de novo."
[ "$(node -p 'process.versions.node.split(".")[0]')" -ge 22 ] || parar "o Node.js está antigo ($(node -v)). Instale o mais novo em https://nodejs.org"

[ -f wrangler.toml ] || parar "o painel ainda não foi instalado. Abra instalar.command primeiro."
ID=$(sed -n 's/^database_id = "\(.*\)"/\1/p' wrangler.toml)
# Só continua se a conta conectada for a dona deste painel
$W d1 list --json 2>/dev/null | grep -q "$ID" || parar "o Terminal não está na conta certa do Cloudflare. Abra instalar.command para entrar nela."
$W d1 execute orion-painel --remote --yes --file=esquema.sql || parar "não consegui preparar o banco."
$W deploy || parar "a publicação falhou."
echo; echo "PRONTO! Atualize a página do painel."
read -r -p "Enter para fechar."
