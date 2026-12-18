package com.nomride.karoo

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.nomride.ui.NomRideExtensionHolder
import com.nomride.ui.QuickLogActivity
import io.hammerhead.karooext.models.PlayBeepPattern
import timber.log.Timber

/**
 * Receives taps on NomRide's graphical data fields and opens the food or water log screen.
 *
 * The Karoo ignores data field taps that try to open an activity directly, so the field sends a
 * broadcast here instead (the same route ClipRide uses), and the activity is started from NomRide's
 * own process, as the Log Food bonus action does.
 */
class FieldTapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_OPEN_LOG) return
        val mode = intent.getStringExtra(QuickLogActivity.EXTRA_MODE) ?: QuickLogActivity.MODE_FOOD
        Timber.d("Data field tapped, opening %s log", mode)

        if (NomRideExtensionHolder.tracker?.rideActive != true) {
            Toast.makeText(context, QuickLogActivity.NO_RIDE_MESSAGE, Toast.LENGTH_SHORT).show()
            return
        }

        // Short tick so the rider knows the tap registered.
        NomRideExtensionHolder.karooSystem?.dispatch(
            PlayBeepPattern(listOf(PlayBeepPattern.Tone(frequency = 1500, durationMs = 60))),
        )

        try {
            context.startActivity(QuickLogActivity.intent(context, mode))
        } catch (e: Exception) {
            Timber.e(e, "Could not open the %s log screen", mode)
        }
    }

    companion object {
        const val ACTION_OPEN_LOG = "com.nomride.OPEN_LOG"

        // Each mode needs its own data URI: Glance otherwise gives every field the same one, so
        // Android would merge the food and water taps into a single PendingIntent.
        fun intent(context: Context, mode: String): Intent =
            Intent(ACTION_OPEN_LOG)
                .setComponent(ComponentName(context, FieldTapReceiver::class.java))
                .setData(Uri.parse("nomride://open-log/$mode"))
                .putExtra(QuickLogActivity.EXTRA_MODE, mode)
    }
}
