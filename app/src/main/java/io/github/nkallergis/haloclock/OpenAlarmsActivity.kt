package io.github.nkallergis.haloclock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.widget.Toast

/** Invisible stop between the widget and the clock app: refreshes the battery, then opens alarms. */
class OpenAlarmsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HaloWidget.refresh(this)
        val opened = candidates().any { runCatching { startActivity(it) }.isSuccess }
        if (!opened) Toast.makeText(this, R.string.no_clock_app, Toast.LENGTH_SHORT).show()
        finish()
    }

    /** The alarm list, or failing that just the clock app. */
    private fun candidates() = listOfNotNull(
        Intent(AlarmClock.ACTION_SHOW_ALARMS),
        packageManager.getLaunchIntentForPackage("com.android.deskclock"),
        packageManager.getLaunchIntentForPackage("com.google.android.deskclock"),
    ).map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
}
