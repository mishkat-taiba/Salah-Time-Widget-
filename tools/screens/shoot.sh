#!/bin/bash
# Screenshots of every screen in several conditions, for visual review.
# Runs inside the emulator job of .github/workflows/build.yml.
set -u
PKG=com.mishkat.salahwidget
OUT=screens
mkdir -p "$OUT"
adb install -r Mawqut.apk
adb root >/dev/null 2>&1; sleep 2
adb shell service call alarm 3 s16 Asia/Riyadh >/dev/null 2>&1
adb shell settings put global auto_time_zone 0 >/dev/null 2>&1
adb shell setprop persist.sys.timezone Asia/Riyadh >/dev/null 2>&1

APP=(today:prayers: month:prayers:month prepare:prayers:prepare sunnah:sunnah: sunnah-today:sunnah:today sunnah-adhan:sunnah:adhan sunnah-prayers:sunnah:prayers sunnah-dhikr:sunnah:dhikr sunnah-salam:sunnah:salam sunnah-night:sunnah:night sunnah-jumuah:sunnah:jumuah calendar:calendar: weather:weather: compare:weather:compare qibla:qibla:)
SET=(home location city prayer madhhab quick fajr isha finetune iqama notify voice each upcoming silent widget font calendar weather model appearance backup about)

shot() { # name
  adb exec-out screencap -p > "$OUT/$COND/$1.png"
  adb shell input swipe 540 1800 540 500 400; sleep 1
  adb exec-out screencap -p > "$OUT/$COND/$1-2.png"
}

run() { # condition size(unused) density fontscale theme
  COND=$1; mkdir -p "$OUT/$COND"
  adb shell wm density "$3"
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
    sleep 9
    shot "app-$name"
  done
  for p in "${SET[@]}"; do
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.MainActivity --ez qa true --ei qa_theme "$5" --ei qa_setup 0 --es qa_settings "$p" >/dev/null
    sleep 3
    shot "set-$p"
  done
  # Each widget's own settings, with its live preview: made-up ids standing for each kind
  k=0
  for kind in full two one ring hijri month dua; do
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.WidgetConfigActivity --ei appWidgetId $((7 + k)) --ei qa_kind $k >/dev/null
    sleep 4
    shot "widget-$kind"
    k=$((k + 1))
  done
  # The compact widget and the ring in each theme, to see each theme's picture
  for t in 0 1 2 3 4 5 6 7 8 9; do
    for pair in full:0:50 two:1:20 ring:3:30; do
      IFS=: read -r kind kk base <<< "$pair"
      adb shell am force-stop $PKG
      adb shell am start -W -n $PKG/.WidgetConfigActivity --ei appWidgetId $((base + t)) --ei qa_kind $kk --ei qa_wtheme $t >/dev/null
      sleep 3
      adb exec-out screencap -p > "$OUT/$COND/theme$t-$kind.png"
    done
  done
  # The calendar and the month widget in the light and gold themes
  for t in 4 5 8; do
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.MainActivity --ez qa true --ei qa_theme $t --ei qa_setup 0 --es tab calendar >/dev/null
    sleep 4
    adb exec-out screencap -p > "$OUT/$COND/theme$t-calendar.png"
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.WidgetConfigActivity --ei appWidgetId $((70 + t)) --ei qa_kind 5 --ei qa_wtheme $t >/dev/null
    sleep 3
    adb exec-out screencap -p > "$OUT/$COND/theme$t-month.png"
  done
  # Switching to Smoked Glass from inside the app, then scrolling: no old frames may be left behind
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity --ez qa true --ei qa_theme 2 --ei qa_setup 0 --es qa_settings appearance >/dev/null
  sleep 4
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  B=$(adb shell cat /sdcard/u.xml | grep -o 'text="Smoked Glass"[^>]*bounds="[^"]*"' | grep -o '\[[0-9]*,[0-9]*\]' | head -1 | tr -d '[]')
  if [ -n "$B" ]; then
    adb shell input tap $((${B%,*} + 60)) $((${B#*,} + 20)); sleep 3
    adb exec-out screencap -p > "$OUT/$COND/switch-glass-1.png"
    adb shell input swipe 540 1700 540 900 300; adb shell input swipe 540 900 540 1700 300; sleep 1
    adb exec-out screencap -p > "$OUT/$COND/switch-glass-2.png"
    adb shell input keyevent 4; sleep 3
    adb shell input swipe 540 1700 540 700 300; sleep 1
    adb exec-out screencap -p > "$OUT/$COND/switch-glass-3.png"
    adb shell input swipe 540 700 540 1700 300; sleep 1
    adb exec-out screencap -p > "$OUT/$COND/switch-glass-4.png"
  fi
  # Occasion page and the year ahead
  for sub in occasion:isra year; do
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.MainActivity --ez qa true --ei qa_theme "$5" --ei qa_setup 0 --es tab calendar --es qa_sub "$sub" >/dev/null
    sleep 4
    shot "cal-${sub#occasion:}"
  done
}

# The device is 1080 px wide: density sets the width in dp (440: 393 dp, 480: 360 dp, 270: 640 dp unfolded)
# Routine builds: the main phone size only. "[all screens]" in the commit message: every condition.
run phone - 440 1.0 0
if [ "${ALL_SCREENS:-false}" = "true" ]; then
  run small - 480 1.0 0
  run bigfont - 440 1.3 0
  run wide - 270 1.0 0
  run paper - 440 1.0 4
  run green - 440 1.0 2
fi
adb shell wm size reset; adb shell wm density reset
cd "$OUT" && zip -qr ../screens.zip .
