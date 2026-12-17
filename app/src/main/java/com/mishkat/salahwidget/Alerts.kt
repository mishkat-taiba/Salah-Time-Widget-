package com.mishkat.salahwidget

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build

/** One thing to do at one moment. */
data class Alert(val at: Long, val kind: String, val key: String, val title: String, val text: String)

/**
 * Adhan notifications, the iqama reminder, silent-at-iqama with restore, Tahajjud, Jumu'ah and al-Kahf.
 * Only the next moment is set as an alarm; when it fires, everything due then is done and the next one is set.
 */
object Alerts {
    private const val CH_ADHAN = "adhan"
    private const val CH_TONE = "tone"
    private const val CH_QUIET = "quiet"
    const val ACTION = "com.mishkat.salahwidget.ALERT"
    const val ACTION_ONCE = "com.mishkat.salahwidget.ONCE"
    /** The supplication after the adhan (Sahih al-Bukhari 614). */
    private const val DUA = "اللَّهُمَّ رَبَّ هَذِهِ الدَّعْوَةِ التَّامَّةِ، وَالصَّلَاةِ الْقَائِمَةِ، آتِ مُحَمَّدًا الْوَسِيلَةَ وَالْفَضِيلَةَ، وَابْعَثْهُ مَقَامًا مَحْمُودًا الَّذِي وَعَدْتَهُ"


    /** Everything due from now through the next day and a half. */
    fun upcoming(context: Context, now: Long): List<Alert> {
        val prefs = Prefs(context)
        fun hm(t: Long) = Fmt.time(context, t)
        val out = ArrayList<Alert>()
        val today = PrayerCalc.today(now)
        for (d in today - 1..today + 1) {
            val day = PrayerCalc.dayTimes(d, prefs)
            val friday = java.time.LocalDate.ofEpochDay(d).dayOfWeek.value == 5
            for (p in day.filter { it.salah }) {
                val iq = p.at + prefs.iqama(p.key) * 60_000L
                if (prefs.notifyOn && prefs.alertMode(p.key) < 2)
                    out += Alert(p.at, "adhan", p.key, p.name, "Sunnah: ${Sunnah.of(p.key, p.name == "Jumu'ah")}" +
                        if (prefs.adhanDua) "\n\n$DUA" else "")
                val before = prefs.beforeAdhan(p.key)
                if (prefs.notifyOn && before > 0)
                    out += Alert(p.at - before * 60_000L, "before", p.key, "${p.name} in $before min", "${p.name} at ${hm(p.at)}")
                if (prefs.notifyOn && prefs.iqamaReminder > 0 && prefs.iqama(p.key) > prefs.iqamaReminder)
                    out += Alert(iq - prefs.iqamaReminder * 60_000L, "remind", p.key, "Iqama in ${prefs.iqamaReminder} min", "${p.name} iqama at ${hm(iq)}")
                if (prefs.silentAtIqama) {
                    out += Alert(iq, "silent", p.key, "", "")
                    out += Alert(iq + prefs.silentMinutes * 60_000L, "restore", p.key, "", "")
                }
            }
            if (prefs.notifyOn && friday) {
                val jumuah = day[3].at
                if (prefs.jumuahReminder > 0) out += Alert(jumuah - prefs.jumuahReminder * 60_000L, "jumuah", "dhuhr", "Jumu'ah", "Jumu'ah at ${hm(jumuah)}")
                if (prefs.kahfReminder) out += Alert(day[2].at, "kahf", "", "Friday", "Surah al-Kahf")
            }
            if (prefs.notifyOn && prefs.tahajjud) {
                val last = PrayerCalc.nightTimes(d, prefs)[1].at + prefs.tahajjudOffset * 60_000L
                out += Alert(last, "tahajjud", "", "Tahajjud", "The last third of the night has begun")
            }
        }
        return out.sortedBy { it.at }
    }

    private fun pending(context: Context) = PendingIntent.getBroadcast(context, 40,
        Intent(context, AlertReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Sets the alarm for the next moment, or clears it if nothing is on. */
    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val next = upcoming(context, now).firstOrNull { it.at > now + 1_000 }
        val pi = pending(context)
        if (next == null) { am.cancel(pi); return }
        runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi) }
            .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi) }
    }

    /** Does everything due within the last two minutes. */
    fun fire(context: Context) {
        val now = System.currentTimeMillis()
        for (a in upcoming(context, now).filter { it.at in (now - 120_000)..(now + 30_000) }) {
            when (a.kind) {
                "silent" -> goSilent(context)
                "restore" -> restore(context)
                else -> notify(context, a)
            }
        }
        schedule(context)
    }

    /** A single reminder set from the Prepare screen. */
    fun once(context: Context, at: Long, title: String, text: String) {
        val i = Intent(context, AlertReceiver::class.java).setAction(ACTION_ONCE).putExtra("title", title).putExtra("text", text)
        val pi = PendingIntent.getBroadcast(context, 42, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val am = context.getSystemService(AlarmManager::class.java)
        runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    fun postOnce(context: Context, title: String, text: String) = notify(context, Alert(System.currentTimeMillis(), "once", "", title, text))

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val alarmAttrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val notifAttrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()
        // The adhan channel uses the phone's alarm sound as a stand-in until a recorded adhan is added
        nm.createNotificationChannel(NotificationChannel(CH_ADHAN, "Adhan", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), alarmAttrs)
        })
        nm.createNotificationChannel(NotificationChannel(CH_TONE, "Short tone", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), notifAttrs)
        })
        nm.createNotificationChannel(NotificationChannel(CH_QUIET, "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        // One channel per recording: a channel's sound cannot change once made. Played whole, as recorded.
        for (raw in ADHAN_RAW.drop(1) + ADHAN_FAJR_RAW) {
            val uri = rawUri(context, raw) ?: continue
            nm.createNotificationChannel(NotificationChannel(channelFor(raw), "Adhan: " + voiceName(raw), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(uri, alarmAttrs)
            })
        }
    }

    private fun channelFor(raw: String) = "adhan_rec_$raw"
    private fun voiceName(raw: String) = if (raw == ADHAN_FAJR_RAW) "Sheikh Hamed (Fajr)" else ADHAN_VOICES[ADHAN_RAW.indexOf(raw)]

    /** The bundled recording, or null if this build has none (it is fetched when the app is built). */
    fun rawUri(context: Context, raw: String): android.net.Uri? {
        if (raw.isEmpty()) return null
        val id = context.resources.getIdentifier(raw, "raw", context.packageName)
        return if (id == 0) null else android.net.Uri.parse("android.resource://${context.packageName}/$id")
    }

    /** The adhan channel for this prayer: the chosen voice's recording (Sheikh Hamed's at Fajr), else the alarm sound. */
    private fun adhanChannel(context: Context, key: String, prefs: Prefs): String {
        val voice = prefs.adhanVoice.coerceIn(0, ADHAN_VOICES.size - 1)
        if (voice == 0) return CH_ADHAN
        val raw = if (key == "fajr") ADHAN_FAJR_RAW else ADHAN_RAW[voice]
        return if (rawUri(context, raw) != null) channelFor(raw) else CH_ADHAN
    }

    fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun notify(context: Context, a: Alert) {
        if (!canNotify(context)) return
        channels(context)
        val prefs = Prefs(context)
        val channel = when {
            a.kind == "adhan" && prefs.alertMode(a.key) == 0 -> adhanChannel(context, a.key, prefs)
            a.kind == "adhan" || a.kind == "tahajjud" -> CH_TONE
            else -> CH_QUIET
        }
        val tab = if (a.kind == "adhan" || a.kind == "remind" || a.kind == "before") "prepare" else "prayers"
        val open = PendingIntent.getActivity(context, 41, Intent(context, MainActivity::class.java).putExtra("tab", tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(a.title)
            .setContentText(a.text.substringBefore("\n"))
            .setStyle(Notification.BigTextStyle().bigText(a.text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(if (channel == CH_ADHAN || channel.startsWith("adhan_rec_")) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(a.kind.hashCode() + a.key.hashCode(), n)
    }

    fun canSilence(context: Context) = context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    private fun goSilent(context: Context) {
        val prefs = Prefs(context)
        val am = context.getSystemService(AudioManager::class.java)
        if (am.ringerMode == AudioManager.RINGER_MODE_SILENT) return
        prefs.savedRinger = am.ringerMode
        runCatching { am.ringerMode = if (canSilence(context)) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_VIBRATE }
    }

    private fun restore(context: Context) {
        val prefs = Prefs(context)
        val saved = prefs.savedRinger
        if (saved < 0) return
        runCatching { context.getSystemService(AudioManager::class.java).ringerMode = saved }
        prefs.savedRinger = -1
    }
}

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            Alerts.ACTION -> Alerts.fire(app)
            Alerts.ACTION_ONCE -> Alerts.postOnce(app, intent.getStringExtra("title") ?: "", intent.getStringExtra("text") ?: "")
            else -> { Alerts.schedule(app); SalahWidgetProvider.refreshAll(app) }
        }
    }
}
