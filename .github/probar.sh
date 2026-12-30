P=com.android.vending
sleep 30
adb shell "pm disable-user --user 0 $P" | sed 's/^/R /'; adb shell pm list packages -d | grep vending | sed 's/^/R apagada: /'
adb shell "pm enable $P 2>&1" | sed 's/^/R /'; echo "R siguen apagadas:"; adb shell pm list packages -d | grep vending | sed 's/^/R /'
sleep 3
adb shell "am start -a android.intent.action.VIEW -p $P -d 'market://details?id=com.netflix.ninja' 2>&1" | sed 's/^/R /'
sleep 6; adb shell dumpsys activity activities | grep mResumedActivity | sed 's/^/R /'
