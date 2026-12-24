#!/bin/bash
# Abrir ao ligar a TV: acordar da espera e reiniciar de verdade, com a versão que vai para as pessoas
R=/tmp/res; P=com.traderlive.orion; D=/data/data/$P
anotar() { echo "$*" >> $R/resumo.txt; }
topo() { adb shell dumpsys activity activities | grep -E "mResumedActivity|ResumedActivity|mFocusedActivity" | grep -q $P && echo sim || echo nao; }
dormir() { adb shell input keyevent KEYCODE_HOME; sleep 5; a=$(topo); adb shell input keyevent 223; sleep 6; t=$(adb shell dumpsys power | grep -m1 -oE "mWakefulness=[A-Za-z]+"); adb shell input keyevent 224; sleep 12; anotar "$1: na tela antes=$a ($t), depois de acordar=$(topo)"; }
abrir() { adb shell am start -n $P/.MainActivity > /dev/null; sleep 8; anotar "aberto: $(topo)"; }
adb root; sleep 5; adb wait-for-device
abrir; adb shell am force-stop $P; sleep 2
adb shell cat $D/shared_prefs/ajustes.xml > /tmp/aj.xml 2>/dev/null; grep -q "</map>" /tmp/aj.xml || printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n</map>\n' > /tmp/aj.xml
sed -i '/abrirAoLigar/d; s#</map>#<boolean name="abrirAoLigar" value="true" /></map>#' /tmp/aj.xml
adb push /tmp/aj.xml /data/local/tmp/aj.xml
adb shell "mkdir -p $D/shared_prefs; cp /data/local/tmp/aj.xml $D/shared_prefs/ajustes.xml; chown -R \$(stat -c %u:%g $D) $D/shared_prefs; chmod 771 $D/shared_prefs; chmod 660 $D/shared_prefs/ajustes.xml; restorecon -R $D/shared_prefs"
anotar "opção: $(adb shell cat $D/shared_prefs/ajustes.xml | grep -o 'abrirAoLigar" value="[a-z]*')"
adb shell appops set $P SYSTEM_ALERT_WINDOW deny; abrir; dormir "sem liberar"
adb shell appops set $P SYSTEM_ALERT_WINDOW allow; abrir
anotar "vigia: $(adb shell dumpsys activity services $P | grep -cE 'ServiceRecord.*VigiaDaTv')"; dormir "liberado"
adb exec-out screencap -p > $R/acordou.png
adb shell input keyevent KEYCODE_HOME; sleep 3; adb logcat -d -t 400 > $R/log-dormir.txt; adb reboot; sleep 20; timeout 200 adb wait-for-device
for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 4; done
for i in $(seq 1 25); do sleep 6; [ "$(topo)" = sim ] && break; done; anotar "depois de reiniciar: $(topo) em $((i*6)) s"; sleep 5; adb exec-out screencap -p > $R/religou.png
