package io.github.ghghuser.correctmode

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

/** Expiry alarm. Exact when the user allowed it, otherwise a (slightly late) inexact one. */
object Scheduler {
    const val ACTION_EXPIRE = "io.github.ghghuser.correctmode.EXPIRE"

    private fun pi(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 1,
        Intent(ctx, ExpireReceiver::class.java).setAction(ACTION_EXPIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun canExact(ctx: Context): Boolean = ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun schedule(ctx: Context, at: Long) {
        // "no expiry" only removes the expiry alarm: the recheck / watch alarms belong to a profile that stays on
        if (at <= 0) { ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx)); return }
        val am = ctx.getSystemService(AlarmManager::class.java)
        try {
            if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx))
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx))
        }
    }

    fun cancel(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx))
        ctx.getSystemService(AlarmManager::class.java).cancel(recheckPi(ctx))
        ctx.getSystemService(AlarmManager::class.java).cancel(watchPi(ctx))
    }

    const val ACTION_REDRAW = "io.github.ghghuser.correctmode.REDRAW"

    private fun redrawPi(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 9,
        Intent(ctx, ExpireReceiver::class.java).setAction(ACTION_REDRAW),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Safety net for the greyed "busy" look of the widgets: redraw them even if the app process is gone by then. */
    fun scheduleRedraw(ctx: Context, delayMs: Long) {
        try {
            ctx.getSystemService(AlarmManager::class.java)
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, redrawPi(ctx))
        } catch (e: Exception) { /* best effort */ }
    }

    const val ACTION_WATCH = "io.github.ghghuser.correctmode.WATCH"
    private const val WATCH_MS = 15 * 60_000L

    private fun watchPi(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 8,
        Intent(ctx, ExpireReceiver::class.java).setAction(ACTION_WATCH),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * While a profile is on, look at the real state now and then (inexact, cheap). Without this a volume key or
     * another app that made the phone louder is only noticed at the next tap, so the widget would claim "on".
     */
    fun scheduleWatch(ctx: Context) {
        try {
            ctx.getSystemService(AlarmManager::class.java)
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + WATCH_MS, watchPi(ctx))
        } catch (e: Exception) {
            Store.setLastError(ctx, Loc.str(ctx, R.string.err_schedule, e.javaClass.simpleName + ": " + (e.message ?: "")))
        }
    }

    const val ACTION_RECHECK = "io.github.ghghuser.correctmode.RECHECK"

    private fun recheckPi(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 5,
        Intent(ctx, ExpireReceiver::class.java).setAction(ACTION_RECHECK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** One short "look at the real state again" alarm (Bluetooth race, failed media-permission update). */
    fun scheduleRecheck(ctx: Context, delayMs: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val at = System.currentTimeMillis() + delayMs
        try {
            if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, recheckPi(ctx))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, recheckPi(ctx))
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, recheckPi(ctx))
        }
    }
}

/**
 * Every channel here is SILENT (no sound, no vibration, low importance), so the app itself can never
 * make a noise while a quiet profile is on.
 */
object Notifier {
    /** Not "active": a channel keeps the importance it was created with, so the raised one needs a new id. */
    private const val CH_ACTIVE = "active2"
    private const val CH_ACTIVE_OLD = "active"
    private const val CH_INFO = "info"
    private const val ID_ACTIVE = 1
    private const val ID_INFO = 2
    const val ID_WORKING = 3
    const val ACTION_RELEASE = "io.github.ghghuser.correctmode.RELEASE"
    const val ACTION_REPOST = "io.github.ghghuser.correctmode.REPOST"

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    private fun ensureChannels(ctx: Context) {
        val c = Loc.wrap(ctx)
        // DEFAULT (not MIN / LOW): the notification sits in the top section, right under the quick settings tiles.
        // It stays silent: no sound, no vibration, no light (set below), and it only alerts once.
        // a user who had switched the old channel off keeps it off (importance can only be chosen when the channel is created)
        val oldOff = nm(ctx).getNotificationChannel(CH_ACTIVE_OLD)?.importance == NotificationManager.IMPORTANCE_NONE
        val active = NotificationChannel(CH_ACTIVE, c.getString(R.string.channel_active),
            if (oldOff) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_DEFAULT)
        val info = NotificationChannel(CH_INFO, c.getString(R.string.channel_info), NotificationManager.IMPORTANCE_LOW)
        for (ch in listOf(active, info)) {
            ch.setSound(null, null)
            ch.enableVibration(false)
            ch.enableLights(false)
            ch.setShowBadge(false)
        }
        nm(ctx).createNotificationChannels(listOf(active, info))
        nm(ctx).deleteNotificationChannel(CH_ACTIVE_OLD) // the old low channel (no-op when it does not exist)
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 2, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun showActive(ctx: Context, p: Profile, st: State) {
        try {
            ensureChannels(ctx)
            val c = Loc.wrap(ctx)
            val release = PendingIntent.getBroadcast(
                ctx, 3, Intent(ctx, ActionReceiver::class.java).setAction(ACTION_RELEASE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val repost = PendingIntent.getBroadcast(
                ctx, 4, Intent(ctx, ActionReceiver::class.java).setAction(ACTION_REPOST),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val timeDlg = PendingIntent.getActivity(
                ctx, 7, Intent(ctx, TimeDialogActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val until = if (st.expiresAt > 0) {
                Ui.untilText(c, st.expiresAt)
            } else c.getString(R.string.no_limit)
            val title = p.titlePrefix() + p.name
            val b = Notification.Builder(ctx, CH_ACTIVE)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(until + " · " + Describe.summary(ctx, p))
                .setStyle(Notification.BigTextStyle().bigText(until + "\n" + Describe.detail(ctx, p)))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setContentIntent(openApp(ctx))
                .setDeleteIntent(repost)
                .addAction(Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_stat), c.getString(R.string.release), release).build())
                .addAction(Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_stat), c.getString(R.string.time_action), timeDlg).build())
            if (st.expiresAt > 0) {
                b.setWhen(st.expiresAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            }
            nm(ctx).notify(ID_ACTIVE, b.build())
        } catch (e: Exception) {
            // no notification permission etc. - the profile itself still works
        }
    }

    /** Notification of BgService (normally not even shown: the system defers it and the job takes a few seconds). */
    fun working(ctx: Context): Notification {
        ensureChannels(ctx)
        return Notification.Builder(ctx, CH_INFO)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(Loc.wrap(ctx).getString(R.string.bg_working))
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
            .build()
    }

    fun cancelActive(ctx: Context) { nm(ctx).cancel(ID_ACTIVE) }

    fun info(ctx: Context, text: String) {
        try {
            ensureChannels(ctx)
            val c = Loc.wrap(ctx)
            val n = Notification.Builder(ctx, CH_INFO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(c.getString(R.string.app_name))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openApp(ctx))
                .build()
            nm(ctx).notify(ID_INFO, n)
        } catch (e: Exception) {
        }
    }
}
