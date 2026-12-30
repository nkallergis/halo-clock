package io.github.nkallergis.haloclock

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** [fast] is only ever true while [charging]. */
data class Battery(val percent: Int, val charging: Boolean, val fast: Boolean = false) {
    companion object {
        // Xiaomi's own quick charging signal, also behind the phone's charging display. 0 is normal charging.
        const val XIAOMI_ACTION = "miui.intent.action.ACTION_QUICK_CHARGE_TYPE"
        private const val XIAOMI_TYPE = "miui.intent.extra.quick_charge_type"

        // Undocumented extras of ACTION_BATTERY_CHANGED, in microamperes and microvolts.
        private const val MAX_CURRENT = "max_charging_current"
        private const val MAX_VOLTAGE = "max_charging_voltage"
        private const val NORMAL_WATTS = 10

        fun read(context: Context): Battery {
            // Sticky broadcast: returns the last known state without registering anything.
            fun sticky(action: String) =
                context.applicationContext.registerReceiver(null, IntentFilter(action))
            val i = sticky(Intent.ACTION_BATTERY_CHANGED)
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else
                context.getSystemService(BatteryManager::class.java)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val charging = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            return Battery(
                percent.coerceIn(0, 100), charging, charging && isFast(i, sticky(XIAOMI_ACTION)),
            )
        }

        private fun isFast(battery: Intent?, xiaomi: Intent?): Boolean {
            if (xiaomi != null) return xiaomi.getIntExtra(XIAOMI_TYPE, 0) > 0
            val amps = (battery?.getIntExtra(MAX_CURRENT, 0) ?: 0) / 1e6
            val volts = (battery?.getIntExtra(MAX_VOLTAGE, 0) ?: 0) / 1e6
            return amps * volts > NORMAL_WATTS
        }
    }
}
