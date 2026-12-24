#!/bin/bash
# Libera o Órion para abrir sozinho quando a TV liga (Fire TV e Android TV). Precisa ser feito uma vez em cada TV.
cd "$(dirname "$0")" || exit 1
fim() { echo; echo "$1"; read -r -p "Enter para fechar."; exit "${2:-1}"; }
A=$(command -v adb); F="$HOME/Library/Application Support/Orion/platform-tools"
[ -z "$A" ] && [ -x "$F/adb" ] && A="$F/adb"
if [ -z "$A" ]; then
  echo "Baixando a ferramenta oficial do Google (só na primeira vez)…"
  T=$(mktemp -d); mkdir -p "$(dirname "$F")"
  curl -fsSL -o "$T/f.zip" https://dl.google.com/android/repository/platform-tools-latest-darwin.zip && unzip -q "$T/f.zip" -d "$(dirname "$F")" || fim "PAROU: não consegui baixar. Confira a internet e tente de novo."
  A="$F/adb"
fi
echo "=== Liberar o Órion para abrir sozinho ==="
echo
echo "Antes, na TV (o Mac e a TV precisam estar no mesmo Wi-Fi):"
echo
echo "FIRE TV"
echo " 1. Configurações > Minha Fire TV > Sobre: aperte OK 7 vezes em cima do nome da Fire TV."
echo " 2. Volte e entre em Opções do desenvolvedor: ligue a Depuração ADB."
echo " 3. O endereço IP aparece em Sobre > Rede."
echo
echo "GOOGLE TV (só se a tela de liberar não aparecer)"
echo " 1. Configurações > Sistema > Sobre: aperte OK 7 vezes em cima de Versão."
echo " 2. Em Opções do desenvolvedor, ligue a Depuração USB ou de rede."
echo
read -r -p "Digite o IP da TV (ex.: 192.168.0.15): " IP
[[ "$IP" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]] || fim "PAROU: esse IP não parece certo."
echo "Olhe a TV: se aparecer uma pergunta, marque Sempre permitir e escolha OK."
"$A" connect "$IP:5555" >/dev/null 2>&1
for i in $(seq 1 30); do [ "$("$A" -s "$IP:5555" get-state 2>/dev/null)" = device ] && break; sleep 2; "$A" connect "$IP:5555" >/dev/null 2>&1; done
[ "$("$A" -s "$IP:5555" get-state 2>/dev/null)" = device ] || fim "PAROU: a TV não respondeu. Confira o IP, a Depuração e a pergunta na tela da TV."
P=com.traderlive.orion
"$A" -s "$IP:5555" shell pm path $P 2>/dev/null | grep -q package || fim "PAROU: o Órion não está instalado nessa TV."
"$A" -s "$IP:5555" shell appops set $P SYSTEM_ALERT_WINDOW allow
if "$A" -s "$IP:5555" shell appops get $P SYSTEM_ALERT_WINDOW | grep -q allow; then R=ok; fi
"$A" disconnect "$IP:5555" >/dev/null 2>&1
[ "$R" = ok ] || fim "PAROU: a TV não aceitou a liberação."
fim "PRONTO! No Órion, ligue: Ajustes > Abrir ao ligar a TV. Depois pode desligar a Depuração na TV." 0
