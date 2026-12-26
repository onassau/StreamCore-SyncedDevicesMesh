package nl.streamcore.mesh

import android.app.*
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Bounded delivery for queued bundles when Core is no longer on screen. */
class MeshSyncJob : JobService() {
    @Volatile private var stopped = false
    override fun onStartJob(params: JobParameters): Boolean {
        val engine = runCatching { MeshSyncEngine.get(this) }.getOrNull() ?: return false
        if (!engine.pending()) return false
        thread(name = "mesh-job", isDaemon = true) {
            engine.acquire(OWNER)
            try {
                val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(75)
                while (!stopped && System.nanoTime() < end && engine.pending()) Thread.sleep(1000)
            } catch (_: InterruptedException) { }
            finally {
                engine.release(OWNER)
                // Exponential system back-off; a finished queue ends the job completely.
                if (!stopped) jobFinished(params, engine.pending())
            }
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { stopped = true; return true }
    companion object {
        private const val ID = 4100
        private const val OWNER = "job"
        fun schedule(context: Context, needed: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (!needed) { scheduler.cancel(ID); return }
            if (scheduler.getPendingJob(ID) != null) return
            runCatching {
                scheduler.schedule(JobInfo.Builder(ID, ComponentName(context, MeshSyncJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(30_000)
                    .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).setPersisted(true).build())
            }
        }
    }
}

/** Optional and user-enabled: keeps this device reachable for its paired devices. Without it, the
 * device synchronizes while StreamCore is open and through scheduled delivery. */
class MeshPresenceService : Service() {
    private var engine: MeshSyncEngine? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nl = MeshLanguage.apply { attach(this@MeshPresenceService) }.nl
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,
            if (nl) "Kennissynchronisatie" else "Knowledge sync", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MeshActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setContentTitle(if (nl) "Beschikbaar voor gekoppelde apparaten" else "Available to paired devices").setContentIntent(open).setOngoing(true).build()
        val started = runCatching { startForeground(4100, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) }.isSuccess
        if (!started || !enabled(this)) { stopSelf(); return START_NOT_STICKY }
        if (engine == null) engine = runCatching { MeshSyncEngine.get(this).also { it.acquire(OWNER) } }.getOrNull()
        return START_STICKY
    }
    override fun onDestroy() { engine?.release(OWNER); engine = null; super.onDestroy() }
    companion object {
        private const val CHANNEL = "mesh_presence"
        private const val OWNER = "presence"
        private fun prefs(context: Context) = context.getSharedPreferences("mesh_presence_v1", Context.MODE_PRIVATE)
        fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
        /** Paired devices should find each other without extra steps; an earlier choice is respected. */
        fun enableByDefault(context: Context) { if (!prefs(context).contains("enabled")) set(context, true) }
        fun set(context: Context, value: Boolean) { if (prefs(context).edit().putBoolean("enabled", value).commit()) apply(context) }
        fun apply(context: Context) {
            val intent = Intent(context, MeshPresenceService::class.java)
            runCatching { if (enabled(context)) context.startForegroundService(intent) else context.stopService(intent) }
        }
    }
}
class MeshBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) MeshPresenceService.apply(context)
    }
}

/** Someone in the household waits in StreamCore while it is not open here. Tapping only opens the
 * StreamCore that the owner authorized; what it is about is known to StreamCore alone. */
internal object LiveInvitation {
    private const val CHANNEL = "mesh_live"
    private const val ID = 4101
    fun show(context: Context, grant: MeshHostGrant, label: String) {
        val host = grant.current() ?: return
        val nl = MeshLanguage.apply { attach(context) }.nl
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, if (nl) "Uitnodigingen" else "Invitations", NotificationManager.IMPORTANCE_HIGH))
        val open = context.packageManager.getLaunchIntentForPackage(host.packageName) ?: return
        val pending = PendingIntent.getActivity(context, 1, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            manager.notify(ID, Notification.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(if (nl) "$label nodigt je uit" else "$label invites you")
                .setContentText(if (nl) "Open StreamCore om mee te doen." else "Open StreamCore to join.")
                .setContentIntent(pending).setAutoCancel(true).setTimeoutAfter(LiveHub.INVITE_MS).build())
        }
    }
    fun clear(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)
}
