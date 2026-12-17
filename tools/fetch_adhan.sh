#!/usr/bin/env bash
# Fetches the adhan recordings into res/raw at build time. They are not kept in the repository.
# Source: Voices and Faces of the Adhan: Cairo, Anna Kipervaser, On Look Films, LLC,
# World Oral Literature Project, University of Cambridge. CC BY-NC-ND 3.0: used unedited, with credit.
# A recording that cannot be fetched is left out; the app then offers the phone's alarm sound for it.
set -u
out=app/src/main/res/raw
mkdir -p "$out"
fetch() { # name media clip
  local name=$1 media=$2 clip=$3 dest="$out/$1.mp3"
  [ -s "$dest" ] && return 0
  local page; page=$(curl -sL --max-time 30 "https://sms.cam.ac.uk/media/$media" || true)
  local links; links=$(printf '%s' "$page" | grep -oE "href=\"[^\"]*$clip[^\"]*\"" | sed -E 's/^href="//; s/"$//; s/&amp;/\&/g' | sort -u)
  for u in $links "https://sms.cam.ac.uk/media/$media/download/$clip" "https://sms.cam.ac.uk/media/$media/download?clip=$clip" "https://sms.cam.ac.uk/download/$clip"; do
    case "$u" in http*) ;; *) u="https://sms.cam.ac.uk$u" ;; esac
    rm -f /tmp/a.bin
    curl -sL --max-time 60 -o /tmp/a.bin "$u" || continue
    local size; size=$(stat -c %s /tmp/a.bin 2>/dev/null || echo 0)
    if [ "$size" -gt 200000 ] && file /tmp/a.bin | grep -qiE 'audio|mpeg|ID3'; then
      mv /tmp/a.bin "$dest"; echo "adhan: $name from $u ($size bytes)"; return 0
    fi
  done
  local code; code=$(curl -s -o /dev/null -w "%{http_code}" --max-time 30 "https://sms.cam.ac.uk/media/$media")
  local hrefs; hrefs=$(printf '%s' "$page" | grep -oE 'href="[^"]*"' | grep -iE 'download|clip|mp3|media' | head -12 | tr '\n' ' ')
  echo "::warning::adhan: could not fetch $name (page $code, ${#page} bytes) links: $hrefs"
}
fetch adhan_hamed_fajr 1145011 1145018
fetch adhan_said 1144927 1144934
fetch adhan_ahmed 1144905 1144912
exit 0
