#!/bin/bash
# Скриншоты «Не забыть» в эмуляторе для RuStore
set -x
P=ru.piletsky.calendarvoice
OUT=shots; mkdir -p $OUT
adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# синтезатор речи RHVoice — чтобы статус был «Я на связи»
curl -sL -o rhvoice.apk https://f-droid.org/repo/com.github.olga_yakovleva.rhvoice.android_118040.apk && adb install -r rhvoice.apk || true
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant $P android.permission.POST_NOTIFICATIONS || true
adb shell cmd notification allow_listener $P/$P.CalendarListener
adb shell am start -n $P/.MainActivity; sleep 5; adb shell am force-stop $P
adb root; sleep 4; adb wait-for-device
cat > settings.xml <<'X'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="enabled" value="true" />
    <set name="cats">
        <string>calendar</string>
        <string>telegram</string>
        <string>max</string>
        <string>sms</string>
        <string>mail</string>
    </set>
    <string name="name">Николай</string>
    <boolean name="quiet_on" value="true" />
    <int name="repeat_min" value="5" />
</map>
X
adb push settings.xml /data/local/tmp/settings.xml
U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
adb shell "mkdir -p /data/data/$P/shared_prefs; cp /data/local/tmp/settings.xml /data/data/$P/shared_prefs/settings.xml; chown -R $U:$U /data/data/$P/shared_prefs; chmod 660 /data/data/$P/shared_prefs/settings.xml; restorecon -R /data/data/$P/shared_prefs"
# чистая строка состояния
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0941
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e mobile show -e level 4
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml ui.xml >/dev/null
  XY=$(python3 - "$1" <<'PY'
import sys,re
t=sys.argv[1]; s=open('ui.xml',encoding='utf-8').read()
for m in re.finditer(r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s):
    if m.group(1)==t:
        x1,y1,x2,y2=map(int,m.groups()[1:]); print((x1+x2)//2,(y1+y2)//2); break
PY
)
  echo "tap $1 -> $XY"; [ -n "$XY" ] && adb shell input tap $XY; sleep 2
}
shot() { sleep 2; adb exec-out screencap -p > $OUT/$1.png; }
adb shell am start -n $P/.MainActivity; sleep 6
shot 01-main
tap_text "Приложения"; shot 02-apps
adb shell input swipe 540 1800 540 700 400; sleep 1; shot 03-apps-more
tap_text "Настройки"; shot 04-settings
adb shell input swipe 540 1900 540 600 400; sleep 1; shot 05-settings-voice
adb shell input swipe 540 1900 540 400 400; sleep 1; shot 06-settings-sound
ls -la $OUT
