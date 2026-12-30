package io.github.nkallergis.haloclock

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

/**
 * Follows the battery live once a refresh has noticed that the phone is charging. That way the double
 * bolt shows as soon as quick charging kicks in, and the bolt goes when the phone is unplugged. Android
 * allows it ten minutes at a time. It can't notice the plug itself: Android doesn't wake apps for that.
 */
class ChargingJob : JobService() {
    private var shown: Battery? = null
    private var receiver: BroadcastReceiver? = null

    override fun onStartJob(params: JobParameters): Boolean {
        receiver = object : BroadcastReceiver() {
            // Also sent for every change in temperature or voltage, hence the comparison.
            override fun onReceive(context: Context, intent: Intent) = update(params)
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply { addAction(Battery.XIAOMI_ACTION) }
        registerReceiver(receiver, filter, RECEIVER_EXPORTED)
        update(params)
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        // Time is up. Not by returning true, which makes Android wait longer each time.
        if (HaloWidget.ids(this).isNotEmpty()) schedule(this)
        return false
    }

    override fun onDestroy() {
        receiver?.let(::unregisterReceiver)
        super.onDestroy()
    }

    private fun update(params: JobParameters) {
        val battery = Battery.read(this)
        if (battery == shown) return
        shown = battery
        HaloWidget.refresh(this)
        if (!battery.charging) jobFinished(params, false)
    }

    companion object {
        private const val ID = 1

        /** Does nothing if it is already waiting or running, because rescheduling would stop it. */
        fun ensureScheduled(context: Context) {
            if (context.getSystemService(JobScheduler::class.java).getPendingJob(ID) == null) schedule(context)
        }

        private fun schedule(context: Context) {
            context.getSystemService(JobScheduler::class.java).schedule(
                // Android wants at least one condition; this one means "right away".
                JobInfo.Builder(ID, ComponentName(context, ChargingJob::class.java)).setOverrideDeadline(0).build(),
            )
        }

        fun cancel(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(ID)
    }
}
