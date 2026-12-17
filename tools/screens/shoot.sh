#!/bin/bash
# Screenshots of every screen in several conditions, for visual review.
# Runs inside the emulator job of .github/workflows/build.yml.
set -u
PKG=com.mishkat.salahwidget
OUT=screens
mkdir -p "$OUT"
adb install -r SalahWidget.apk
adb root >/dev/null 2>&1; sleep 2
adb shell service call alarm 3 s16 Asia/Riyadh >/dev/null 2>&1
adb shell settings put global auto_time_zone 0 >/dev/null 2>&1
adb shell setprop persist.sys.timezone Asia/Riyadh >/dev/null 2>&1

APP=(today:prayers: month:prayers:month prepare:prayers:prepare calendar:calendar: weather:weather: compare:weather:compare qibla:qibla:)
SET=(home location city prayer quick fajr isha finetune iqama notify silent widget font calendar weather model appearance backup about)

shot() { # name
  adb exec-out screencap -p > "$OUT/$COND/$1.png"
  adb shell input swipe 500 1500 500 500 300; sleep 1
  adb exec-out screencap -p > "$OUT/$COND/$1-2.png"
}

run() { # condition size density fontscale theme
  COND=$1; mkdir -p "$OUT/$COND"
  adb shell wm size "$2"; adb shell wm density "$3"
  adb shell settings put system font_scale "$4"
  adb shell am force-stop $PKG; sleep 1
  for s in 1 2 3; do
    adb shell am start -W -n $PKG/.MainActivity --ez qa true --ei qa_theme "$5" --ei qa_setup $s >/dev/null; sleep 2
    adb exec-out screencap -p > "$OUT/$COND/setup$s.png"
    adb shell am force-stop $PKG
  done
  for a in "${APP[@]}"; do
    IFS=: read -r name tab sub <<< "$a"
    adb shell am force-stop $PKG
    if [ -n "$sub" ]; then
      adb shell am start -W -n $PKG/.MainActivity --ez qa true --ei qa_theme "$5" --ei qa_setup 0 --es tab "$tab" --es qa_sub "$sub" >/dev/null
    else
      adb shell am start -W -n $PKG/.MainActivity --ez qa true --ei qa_theme "$5" --ei qa_setup 0 --es tab "$tab" >/dev/null
    fi
    sleep 6
    shot "app-$name"
  done
  for p in "${SET[@]}"; do
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.MainActivity --ez qa true --ei qa_theme "$5" --ei qa_setup 0 --es qa_settings "$p" >/dev/null
    sleep 3
    shot "set-$p"
  done
}

run phone 1080x2400 420 1.0 0
run small 720x1280 320 1.0 0
run bigfont 1080x2400 420 1.3 0
run wide 1800x2160 320 1.0 0
run paper 1080x2400 420 1.0 3
run green 1080x2400 420 1.0 1
adb shell wm size reset; adb shell wm density reset
cd "$OUT" && zip -qr ../screens.zip .
