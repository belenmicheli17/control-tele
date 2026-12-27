set -x
APK=app/build/outputs/apk/debug/app-debug.apk
adb install -r -g $APK; adb install -r $(ls app/build/outputs/apk/androidTest/debug/*.apk)
adb shell am start -n com.belen.controltele.test/com.belen.prueba.Reproductor; sleep 4
adb shell dumpsys media_session | grep -E 'package=|state=Playback|metadata'
echo "=== 1. el programita solo, como usuario shell"
adb push $APK /data/local/tmp/a.apk
(sleep 3; echo 30000; sleep 1; echo 30000; sleep 4; echo -10000; sleep 1) | adb shell "CLASSPATH=/data/local/tmp/a.apk exec app_process / com.belen.controltele.Servidor" | sed 's/^/RESPUESTA /'
adb logcat -d -s REPRODUCTOR
echo "=== 2. la app completa, conectada a su propio Android"
adb logcat -c
adb shell "run-as com.belen.controltele sh -c 'mkdir -p shared_prefs; echo \"<map><string name=\\\"ip\\\">127.0.0.1</string></map>\" > shared_prefs/MainActivity.xml; cat shared_prefs/MainActivity.xml'"
adb shell am start -n com.belen.controltele/.MainActivity; sleep 25
adb shell "ps -A -o USER,ARGS | grep -E 'monkey|Servidor|app_process'; ls -l /data/local/tmp"
adb shell wm size
adb shell uiautomator dump /sdcard/x.xml >/dev/null; adb exec-out screencap -p > /tmp/p.png
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); echo "TAM $W"
adb shell dumpsys window | grep -E 'mCurrentFocus|mStable='
adb logcat -d | grep -E 'AndroidRuntime|FATAL' | head
echo "CAPTURA_INICIO"; base64 -w 4000 /tmp/p.png; echo "CAPTURA_FIN"
