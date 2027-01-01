#!/bin/bash
# Opens the release app on a virtual phone, goes through its screens and takes pictures.
P=com.polemarxos.horizontag; mkdir -p shots
ui(){ adb shell "uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml"; }
shot(){ adb exec-out screencap -p > "shots/$1.png"; alive "$1"; }
alive(){ adb shell pidof $P >/dev/null || { echo "::error::the app is gone at $1"; adb logcat -d | grep -A25 'FATAL EXCEPTION'; exit 1; }; }
tap(){ for i in 1 2 3 4 5 6; do b=$(ui | tr '>' '\n' | grep -F "\"$1" | head -1 | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | grep -oE '[0-9]+' | tr '\n' ' '); [ -n "$b" ] && break; sleep 2; done
  [ -z "$b" ] && { echo "::error::no $1 on the screen"; adb exec-out screencap -p > shots/lost.png; ui | grep -oE 'text="[^"]+"'; exit 1; }; set -- $b; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 2; }
adb install -r HorizonTag.apk || exit 1
for x in CAMERA ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do adb shell pm grant $P android.permission.$x; done
adb emu geo fix 23.7431 37.9819 250; adb logcat -c
adb shell am start -W -n $P/.ui.MainActivity; sleep 5; shot 1-welcome; tap Start; sleep 4
for i in 1 2 3 4 5; do adb emu geo fix 23.743$i 37.9819 250; sleep 3; done; shot 2-camera
tap Align; shot 3-align; tap Automatic; sleep 3; shot 3b-automatic; tap Done; tap Photo; sleep 3; shot 4-photo; adb shell ls -la /sdcard/Pictures/HorizonTag
tap Summits; sleep 2; shot 4b-summits; tap Summits; tap Drawn; sleep 3; shot 5-drawn; adb shell input swipe 800 1000 200 1000 400; sleep 2; shot 6-turned
tap List; sleep 2; shot 7-list; tap Parnitha; shot 8-card; tap "Show me"; sleep 2; shot 9-show
tap Map; sleep 8; shot 10-map; tap Settings; shot 11-settings
adb shell input swipe 500 1500 500 500 300; sleep 1; tap "Check now"; sleep 4; shot 12-check
tap "Other countries"; sleep 4; shot 13-countries; tap Download; sleep 15; shot 14-downloaded
ui | grep -q 'On the phone' || { echo "::error::the download did not finish"; exit 1; }
tap View; for i in 1 2 3 4 5; do adb emu geo fix 19.818$i 41.3275 110; sleep 3; done; shot 15-tirana
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 4; shot 16-sideways
adb logcat -d | grep -E 'FATAL EXCEPTION|ANR in com.polemarxos' && exit 1
echo "all screens opened"
