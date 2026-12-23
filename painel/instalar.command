#!/bin/bash
# Publica o painel na sua conta do Cloudflare. Pode rodar de novo quando quiser: não apaga nada.
cd "$(dirname "$0")" || exit 1
W="npx --yes wrangler@4.177.0"
export WRANGLER_SEND_METRICS=false
parar() { echo; echo "PAROU: $1"; echo "Tire uma foto desta tela e mande para o Claude."; read -r -p "Enter para fechar."; exit 1; }

echo "=== Painel do Órion ==="
command -v node >/dev/null || for d in /opt/homebrew/bin /usr/local/bin "$HOME"/.nvm/versions/node/*/bin; do [ -x "$d/node" ] && export PATH="$d:$PATH"; done
command -v node >/dev/null || parar "falta o Node.js. Instale em https://nodejs.org e abra este arquivo de novo."
[ "$(node -p 'process.versions.node.split(".")[0]')" -ge 22 ] || parar "o Node.js está antigo ($(node -v)). Instale o mais novo em https://nodejs.org"

if ! $W whoami 2>&1 | grep -q "@"; then
  echo; echo "1. Vai abrir o navegador. Entre no Cloudflare com a sua conta e clique em Allow (Permitir)."
  $W login || parar "o login não terminou."
fi
EMAIL=$($W whoami 2>&1 | grep -oE "[A-Za-z0-9._+-]+@[A-Za-z0-9.-]+\.[A-Za-z]+" | head -1)
echo; echo "Conta conectada: $EMAIL"
read -r -p "É essa a conta certa? (s/n) " R
case "$R" in s|S|sim|Sim) ;; *) $W logout; parar "saí dessa conta. Abra este arquivo de novo e entre na certa." ;; esac

echo; echo "2. Preparando o banco..."
achar() { $W d1 list --json 2>/dev/null | node -e 'let t="";process.stdin.on("data",d=>t+=d).on("end",()=>{try{const b=JSON.parse(t.slice(t.indexOf("["))).find(x=>x.name==="orion-painel");if(b)console.log(b.uuid)}catch{}})'; }
ID=$(achar)
[ -n "$ID" ] || { $W d1 create orion-painel </dev/null || parar "não consegui criar o banco."; ID=$(achar); }
[ -n "$ID" ] || parar "não encontrei o banco."
sed "s/ID_DO_BANCO/$ID/" wrangler.modelo.toml > wrangler.toml
$W d1 execute orion-painel --remote --yes --file=esquema.sql || parar "não consegui preparar o banco."

echo; echo "3. Publicando o painel..."
echo "   Se perguntar sobre workers.dev, responda y e digite o nome que você quer no endereço."
# "script" grava a saída sem tirar do Cloudflare a chance de fazer perguntas
script -q .publicacao.log $W deploy || parar "a publicação falhou."
URL=$(grep -oE "https://orion-painel\.[a-z0-9-]+\.workers\.dev" .publicacao.log | head -1)

SEGREDOS=$($W secret list 2>/dev/null)
if ! echo "$SEGREDOS" | grep -q '"CHAVE"'; then
  openssl rand -hex 32 | $W secret put CHAVE || parar "não consegui guardar a chave."
fi
TROCAR=s
if echo "$SEGREDOS" | grep -q '"SENHA"'; then echo; read -r -p "O painel já tem senha. Quer trocar? (s/n) " TROCAR; fi
case "$TROCAR" in s|S|sim|Sim)
  echo; echo "4. Crie a senha do painel (12 letras ou mais). Ela não aparece enquanto você digita."
  while true; do
    read -r -s -p "Senha: " A; echo; read -r -s -p "Repita: " B; echo
    [ "$A" = "$B" ] || { echo "Não são iguais. Tente de novo."; continue; }
    [ ${#A} -ge 12 ] || { echo "Muito curta. Use 12 ou mais."; continue; }
    break
  done
  printf '%s' "$A" | $W secret put SENHA || parar "não consegui guardar a senha."
  unset A B ;;
esac

[ -n "$URL" ] || parar "publicou, mas não achei o endereço."
printf '%s\n' "$URL" > endereco.txt
echo; echo "PRONTO! Seu painel: $URL"
echo "Agora escreva para o Claude: painel pronto"
open "$URL" 2>/dev/null
read -r -p "Enter para fechar."
