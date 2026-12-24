#!/bin/bash
# Скриншоты «Озвучь» в эмуляторе для RuStore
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
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher || true; adb shell settings put global hide_error_dialogs 1 || true
adb shell pm grant $P android.permission.POST_NOTIFICATIONS || true
adb shell cmd notification allow_listener $P/$P.CalendarListener
adb shell am start -n $P/.MainActivity --ez demo true; sleep 5; adb shell am force-stop $P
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
adb root; sleep 4; adb wait-for-device
adb shell cmd alarm set-timezone Asia/Yakutsk || adb shell setprop persist.sys.timezone Asia/Yakutsk
adb shell date
adb shell am start -n $P/.MainActivity --ez demo true; sleep 6
shot 01-main
tap_text "История"; shot 02-history
tap_text "Источники"; shot 03-apps
tap_text "Настройки"; shot 04-settings
adb shell input swipe 540 1900 540 700 400; sleep 1; shot 05-settings-voice
adb shell input swipe 540 1900 540 500 400; sleep 1; shot 06-settings-sound
# возврат с оплаты: неверный код не должен включать PRO
adb shell am start -a android.intent.action.VIEW -d "ozvuch://pro?code=bad.code" ; shot 07-pro-badcode
adb shell am start -n $P/.MainActivity; tap_text "Главная"; tap_text "Купить PRO за 299 ₽"; shot 08-pro-dialog
ls -la $OUT
