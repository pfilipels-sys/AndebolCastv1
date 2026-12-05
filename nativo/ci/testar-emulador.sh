#!/usr/bin/env bash
# Instala a aplicação no telemóvel simulado, corre os testes e recolhe os resultados.
set -x
pacote=com.filipepimentel.andebolcast.nativo
saida=resultados
mkdir -p "$saida"

adb install -r -g nativo/app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r -g nativo/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
# Sem janelas do próprio telemóvel simulado a tapar as capturas
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_WAKEUP
# O telemóvel simulado acaba de arrancar: abre a aplicação uma vez e deixa-o assentar,
# senão pode reiniciar janelas a meio do primeiro teste
sleep 40
adb shell am start -W -n "$pacote/com.filipepimentel.andebolcast.MainActivity"
sleep 40
adb shell am force-stop "$pacote"
adb logcat -G 16M
adb logcat -c
# Se o telemóvel simulado ficar lento, o Android mostra "o Launcher não responde" e isso tira o foco à aplicação:
# fecha essas janelas do sistema de poucos em poucos segundos durante os testes
( while true; do adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; sleep 3; done ) &
fechador=$!
# Servidor RTMP no computador do teste: recebe a emissão em direto da aplicação (o simulado vê-no em 10.0.2.2)
servidor=""
if command -v ffmpeg >/dev/null 2>&1; then
  ffmpeg -v warning -y -listen 1 -f flv -i rtmp://0.0.0.0:19350/live/teste -c copy "$saida/emissao.mp4" 2> "$saida/emissao-servidor.log" &
  servidor=$!
fi
timeout 1500 adb shell am instrument -w -r "$pacote.test/androidx.test.runner.AndroidJUnitRunner" | tee "$saida/testes.txt"

kill "$fechador" 2>/dev/null
if [ -n "$servidor" ]; then
  sleep 3
  kill "$servidor" 2>/dev/null
fi
adb logcat -d > "$saida/logcat-completo.txt"
grep -E "AndebolCast|AndroidRuntime|TestRunner|CameraX|Recorder|OverlayEffect|SurfaceProcessor|StreamSharing|VideoCapture" \
  "$saida/logcat-completo.txt" | tail -n 40000 > "$saida/logcat.txt"
gzip -9 "$saida/logcat-completo.txt"
# Para ler a pasta da aplicação; o telemóvel simulado demora a voltar depois disto
adb root
sleep 10
adb wait-for-device
adb pull /sdcard/Movies/AndebolCast "$saida/videos"
adb pull "/sdcard/Android/data/$pacote/files/capturas" "$saida/capturas"

# O que chegou ao servidor: streams, duração e uma imagem para ver o placar na emissão
if [ -s "$saida/emissao.mp4" ]; then
  ffprobe -v error -show_entries stream=codec_name,width,height,nb_frames,duration -of compact "$saida/emissao.mp4" > "$saida/emissao-streams.txt" 2>&1
  ffmpeg -v error -y -ss 4 -i "$saida/emissao.mp4" -frames:v 1 "$saida/emissao-quadro.png" 2>> "$saida/emissao-streams.txt"
fi

grep -qE "^OK \([0-9]+ tests?\)" "$saida/testes.txt"
