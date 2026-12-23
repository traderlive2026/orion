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
cat $R/resumo.txt
