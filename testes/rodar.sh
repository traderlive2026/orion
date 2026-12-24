#!/bin/bash
# Roda no emulador: testes de vídeo, fotos, fluidez da lista, memória e toques aleatórios
R=/tmp/res; mkdir -p $R; P=com.traderlive.orion; echo "$1 $(date)" > $R/resumo.txt
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -c; adb logcat -G 8M
adb logcat -v time -s ORION_TESTE:I > $R/medidas.txt 2>/dev/null & L=$!
( sleep 40; for i in $(seq 1 30); do adb exec-out screencap -p > $R/foto$i.png; sleep 12; done ) &
adb shell am instrument -w -r $P.test/androidx.test.runner.AndroidJUnitRunner > $R/instrumentacao.txt 2>&1
kill $!; kill $L
sed 's/.*ORION_TESTE[^:]*: //' $R/medidas.txt >> $R/resumo.txt
grep -E "^(OK|Tests run|FAILURES)|Error|AssertionError" $R/instrumentacao.txt | head -30 >> $R/resumo.txt
adb logcat -d -b crash > $R/quedas.txt
# abertura a frio, com a lista dos testes
for i in 1 2 3; do adb shell am force-stop $P; sleep 2; adb shell am start -W -n $P/.MainActivity | grep TotalTime >> $R/resumo.txt; sleep 4; done
sleep 8; adb exec-out screencap -p > $R/tocando.png
adb shell dumpsys gfxinfo $P reset > /dev/null
for i in $(seq 1 40); do adb shell input keyevent KEYCODE_DPAD_DOWN; done; adb exec-out screencap -p > $R/lista.png
adb shell dumpsys gfxinfo $P | grep -E "Total frames|Janky frames:|50th|90th|95th|99th" >> $R/resumo.txt
adb shell dumpsys meminfo $P | grep -E "TOTAL PSS|TOTAL:|Java Heap|Native Heap" | head -4 >> $R/resumo.txt
# toques e teclas aleatórios, nos dois modos
adb shell monkey -p $P --pct-syskeys 0 --pct-nav 45 --pct-majornav 25 --pct-touch 20 --pct-motion 10 --throttle 60 -s 7 --ignore-security-exceptions 4000 2>&1 | tail -4 >> $R/resumo.txt
adb exec-out screencap -p > $R/monkey.png
echo "quedas: $(adb logcat -d -b crash | grep -c 'FATAL EXCEPTION')  ANR: $(adb logcat -d | grep -c 'ANR in com.traderlive')" >> $R/resumo.txt
adb logcat -d -b crash >> $R/quedas.txt; adb logcat -d | grep -iE "orion|ExoPlayer|AndroidRuntime" | tail -400 > $R/log.txt

# Atualização de verdade pela tela: baixa com a conexão caindo no meio, confirma no Android e confere se instalou
if [ "$SEM_ATUALIZACAO" != 1 ]; then
  achar() { adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb shell cat /sdcard/u.xml | python3 testes/achar.py "$@"; }
  apertar() { for x in $(seq 1 15); do p=$(achar "$@"); [ -n "$p" ] && { adb shell input tap $p; return 0; }; sleep 2; done; echo "nao achei: $*" >> $R/resumo.txt; return 1; }
  antes=$(adb shell dumpsys package $P | grep -m1 lastUpdateTime)
  adb shell settings put secure install_non_market_apps 1; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow || true
  adb shell am force-stop $P; adb shell am start -n $P/.MainActivity --es versao http://10.0.2.2:8900/versao.json; sleep 6
  adb exec-out screencap -p > $R/atu1.png; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 2; adb exec-out screencap -p > $R/atu2.png; sleep 12; adb exec-out screencap -p > $R/atu3.png
  apertar update install instalar atualizar "continue"; sleep 15; adb exec-out screencap -p > $R/atu4.png
  depois=$(adb shell dumpsys package $P | grep -m1 lastUpdateTime)
  [ "$antes" != "$depois" ] && echo "atualizou pela tela: ok ($antes -> $depois)" >> $R/resumo.txt || echo "FALHA: nao atualizou ($antes)" >> $R/resumo.txt
fi

# A versão que vai para as pessoas (compactada e assinada), com a mesma lista: abre, troca e aguenta toques?
if [ -f dist/Orion.apk ]; then
  adb exec-out run-as $P tar cf - databases shared_prefs > /tmp/d.tar; adb uninstall $P.test; adb uninstall $P; adb logcat -c; adb logcat -b crash -c
  adb install dist/Orion.apk; adb root; sleep 5; adb wait-for-device; adb push /tmp/d.tar /data/local/tmp/d.tar; D=/data/data/$P
  adb shell "cd $D && tar xf /data/local/tmp/d.tar && chown -R \$(stat -c %u:%g $D) databases shared_prefs && restorecon -R $D"
  echo "=== versão final: $(adb shell dumpsys package $P | grep -m1 versionName)" >> $R/resumo.txt
  for i in 1 2 3 4 5; do adb shell am force-stop $P; sleep 2; adb shell am start -W -n $P/.MainActivity | grep TotalTime >> $R/resumo.txt; sleep 4; done
  sleep 6; adb exec-out screencap -p > $R/final-tocando.png
  for i in $(seq 1 15); do adb shell input keyevent KEYCODE_DPAD_DOWN; done; adb exec-out screencap -p > $R/final-lista.png; sleep 6; adb exec-out screencap -p > $R/final-depois.png
  adb shell monkey -p $P --pct-syskeys 0 --pct-nav 45 --pct-majornav 25 --pct-touch 20 --pct-motion 10 --throttle 60 -s 11 --ignore-security-exceptions 5000 2>&1 | grep injected >> $R/resumo.txt
  adb shell dumpsys meminfo $P | grep -E "TOTAL PSS|TOTAL:" >> $R/resumo.txt
  echo "final: quedas $(adb logcat -d -b crash | grep -c 'FATAL EXCEPTION')  ANR $(adb logcat -d | grep -c 'ANR in com.traderlive')" >> $R/resumo.txt; adb logcat -d -b crash >> $R/quedas.txt
fi

# Abrir ao ligar a TV: acordar da espera e reiniciar de verdade
if [ -f dist/Orion.apk ]; then
  topo() { adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity|mFocusedActivity" | grep -q $P && echo sim || echo nao; }
  dormir() { adb shell input keyevent KEYCODE_HOME; sleep 4; a=$(topo); adb shell input keyevent 223; sleep 6; adb shell input keyevent 224; sleep 12; echo "$1: antes de dormir=$a, depois de acordar=$(topo)" >> $R/resumo.txt; }
  adb shell am force-stop $P
  adb shell "cd /data/data/$P/shared_prefs && sed -i '/abrirAoLigar/d; s#</map>#<boolean name=\"abrirAoLigar\" value=\"true\" /></map>#' ajustes.xml && grep -c abrirAoLigar ajustes.xml" >> $R/resumo.txt
  adb shell appops set $P SYSTEM_ALERT_WINDOW deny; adb shell am start -n $P/.MainActivity; sleep 8; dormir "sem liberar"
  adb shell appops set $P SYSTEM_ALERT_WINDOW allow; adb shell am start -n $P/.MainActivity; sleep 8; dormir "liberado"
  adb exec-out screencap -p > $R/acordou.png
  adb shell dumpsys activity services $P | grep -E "ServiceRecord|isForeground" | head -4 >> $R/resumo.txt
  adb shell dumpsys jobscheduler | grep -m2 "$P/.BuscaDeLista" >> $R/resumo.txt
  adb shell input keyevent KEYCODE_HOME; adb reboot; sleep 20; timeout 200 adb wait-for-device
  for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 4; done
  for i in $(seq 1 20); do sleep 6; [ "$(topo)" = sim ] && break; done; echo "depois de reiniciar: $(topo)" >> $R/resumo.txt; sleep 5; adb exec-out screencap -p > $R/religou.png
fi
cat $R/resumo.txt
