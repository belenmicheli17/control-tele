P=com.android.vending
ver() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -oE 'text="[^"]+"' | sed "s/^/PANTALLA$1 /"; }
toca() { c=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep "text=\"$1\"" | grep -oE 'bounds="[^"]+"' | tail -1 | grep -oE '[0-9]+' | tr '\n' ' '); set -- $c; [ -z "$1" ] && return; echo "TOCA $c"; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
abrir() { adb shell "am start -a android.intent.action.VIEW -p $P -d 'market://details?id=com.netflix.ninja' 2>&1" | sed "s/^/R$1 /"; }
adb shell "pm disable-user --user 0 $P" | sed 's/^/R /'; abrir desactivada
adb shell pm list packages -d | sed 's/^/R apagados /'
adb shell "run-as com.belen.controltele sh -c 'mkdir -p shared_prefs; echo \"<map><string name=\\\"ip\\\">127.0.0.1</string></map>\" > shared_prefs/MainActivity.xml'"
adb shell am start -n com.belen.controltele/.MainActivity; sleep 8; ver permiso; toca 'Always allow from this computer'; sleep 1; toca Allow; sleep 8; ver permiso2; toca 'Always allow from this computer'; toca Allow; sleep 30; ver app
adb shell "pm disable-user --user 0 $P" | sed 's/^/R /'; adb shell pm list packages -d | sed 's/^/R apagados /'
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); w=${W%x*}
for y in 6 8 10 12 14; do adb shell input swipe $((w/2)) $((w*y/100)) $((w/2)) $((w*y/100)) 1200; sleep 2; ver $y; adb shell cat /sdcard/u.xml | grep -q "Netflix en la tele" && break; done
toca "Netflix en la tele"; sleep 8; ver pregunta; toca "Activar"; sleep 1; toca "ACTIVAR"; sleep 20
adb shell pm list packages -d | grep vending; echo "R estado final (vacio=activada)"
adb shell dumpsys activity activities | grep -E 'mResumedActivity|ResumedActivity' | sed 's/^/R /'
adb logcat -d | grep -E 'FATAL' -A5 | head
