package io.github.ghghuser.correctmode

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log

/**
 * Android 17 silently ignores ringer mode / volume changes of an app that has neither a visible screen nor a
 * foreground service ("background audio hardening"). Everything that can change them without a screen (auto
 * release, timer start, the notification button, boot) therefore runs in this SHORT-LIVED foreground service:
 * it stops itself as soon as the job is done, nothing stays resident. Not exported.
 */
class BgService : Service() {
    /** What to do. All of them re-read the saved state, so running one twice is harmless. */
    enum class Job { RECONCILE, RELEASE, SCHEDULES, BOOT }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val job = Job.entries.firstOrNull { it.name == intent?.action }
        try {
            startForeground(Notifier.ID_WORKING, Notifier.working(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: Exception) {
            Log.w(TAG, "startForeground", e) // the job still runs; Engine verifies and reports what did not work
        }
        // posted: the system gets the foreground state before the audio calls (Engine also reads back and retries)
        Handler(Looper.getMainLooper()).post {
            try {
                if (job != null) perform(applicationContext, job)
            } finally {
                unlock()
                stopSelf(startId) // only stops when no newer job is waiting
            }
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val TAG = "CorrectMode"
        private const val WAKE_MS = 30_000L
        private var wake: PowerManager.WakeLock? = null

        /** Keeps the CPU awake between the end of the alarm receiver and the end of the job. */
        private fun lock(app: Context) {
            val w = wake ?: app.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CorrectMode:switch")
                .also { wake = it }
            w.acquire(WAKE_MS)
        }

        private fun unlock() {
            try { wake?.let { if (it.isHeld) it.release() } } catch (e: RuntimeException) { Log.w(TAG, "unlock", e) }
        }

        /**
         * Runs [job] in the foreground service. When Android does not allow starting one (an inexact alarm, because
         * "exact alarms" is not granted), the job runs right here; a change that is then ignored is reported by Engine.
         */
        fun run(ctx: Context, job: Job) {
            val app = ctx.applicationContext
            try {
                lock(app)
                app.startForegroundService(Intent(app, BgService::class.java).setAction(job.name))
            } catch (e: Exception) {
                Log.w(TAG, "start service for $job", e)
                try { perform(app, job) } finally { unlock() }
            }
        }

        /** reconcile() only touches the ringer / volumes when it releases: only then is the service needed. */
        fun reconcile(ctx: Context) {
            val st = Store.state(ctx)
            val releasing = st.activeId != null && (Store.profile(ctx, st.activeId) == null ||
                (st.expiresAt > 0 && System.currentTimeMillis() >= st.expiresAt - 2000))
            if (releasing) run(ctx, Job.RECONCILE) else Engine.reconcile(ctx)
        }

        private fun perform(app: Context, job: Job) {
            try {
                when (job) {
                    Job.RECONCILE -> Engine.reconcile(app)
                    Job.RELEASE -> Engine.release(app, Reason.USER)
                    Job.SCHEDULES -> Schedules.runDue(app)
                    Job.BOOT -> {
                        Engine.reconcile(app)
                        Schedules.runDue(app) // also re-registers the timer alarm
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "job $job", e)
                Store.setLastError(app, Loc.str(app, R.string.err_apply_failed, e.javaClass.simpleName + ": " + (e.message ?: "")))
            }
        }
    }
}
