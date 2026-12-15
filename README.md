# Salah Widget

An Android home screen widget for Madinah (or any city): the time, Gregorian and Hijri dates, the weather, all the day's times in one row, and a bar to the next point.

## Get the app

Every push to `main` builds the app. Open **Releases** on this repository, take the newest build, and download `SalahWidget.apk` on your phone. Open it to install (allow installs from your browser if Android asks). New builds install over the old one.

## What it shows

- Clock, date and Hijri date (Umm al-Qura), weather from Open-Meteo (current, condition, high and low).
- Fajr, Sunrise, Duha, Dhuhr, Asr, Maghrib, Isha, Midnight, Last third. The five salahs are underlined; the next salah is in gold.
- A bar from the last point to the next, with a live countdown. Between an adhan and its iqama the bar turns green and counts down to the iqama.
- Optional "Stages" timeline: Sunrise, Duha, Dhuhr in the morning and Isha, Midnight, Last third, Fajr at night.

## Settings (open the app, or tap the widget)

City or phone location, calculation method, Standard or Hanafi Asr, Duha offset, a fine-tune for each time, iqama minutes per salah, timeline style, clock and text size, clear or tinted background, and colours for the next salah and the iqama (colour wheel).

Midnight and the last third are measured over the night from Maghrib to Fajr.

## Signing

`keystore/salah.keystore` is a key made only for this personal app, so that each build updates the installed one.
