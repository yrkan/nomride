package com.nomride.engine

import com.nomride.karoo.consumerFlow
import com.nomride.karoo.streamDataFlow
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.SystemNotification
import io.hammerhead.karooext.models.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import timber.log.Timber

class CarbBurnEngine(
    private val karooSystem: KarooSystemService,
    private val tracker: CarbBalanceTracker,
) {
    private var prevCalories = -1.0
    private var job: Job? = null
    var hasFtp: Boolean = false
        private set

    fun start(scope: CoroutineScope) {
        job = scope.launch {
            val profileFlow = karooSystem.consumerFlow<UserProfile>()
            val userProfile = profileFlow.first()
            hasFtp = userProfile.ftp > 0
            Timber.d("User FTP: %d", userProfile.ftp)

            if (!hasFtp) {
                karooSystem.dispatch(
                    SystemNotification(
                        "nomride-no-ftp",
                        "Set your FTP in your Karoo profile for accurate carb tracking.",
                    ),
                )
            }

            val caloriesFlow = karooSystem.streamDataFlow(DataType.Type.CALORIES)
                .mapNotNull { (it as? StreamState.Streaming)?.dataPoint?.singleValue }

            // Power as % of the Karoo profile's FTP, or null when there is no power reading (no
            // power meter, dropout). Burn then uses the fixed estimate; before, it waited for a
            // reading and recorded nothing on rides without power.
            val ftpPercentFlow: Flow<Double?> = karooSystem.streamDataFlow(DataType.Type.PERCENT_MAX_FTP)
                .map { (it as? StreamState.Streaming)?.dataPoint?.singleValue }
                .onStart { emit(null) }

            // Live, so an FTP change in the Karoo profile applies without restarting NomRide.
            val profileFtpFlow = profileFlow.map { it.ftp }.onStart { emit(userProfile.ftp) }

            val rideStateFlow = karooSystem.consumerFlow<RideState>()

            combine(caloriesFlow, ftpPercentFlow, profileFtpFlow, rideStateFlow) { totalCalories, ftpPercent, profileFtp, rideState ->
                BurnSample(totalCalories, ftpPercent, profileFtp, rideState)
            }.collect { (totalCalories, ftpPercent, profileFtp, rideState) ->
                when (rideState) {
                    is RideState.Recording -> {
                        if (prevCalories < 0) {
                            // First tick — initialize, don't compute delta
                            prevCalories = totalCalories
                            return@collect
                        }
                        val deltaKcal = totalCalories - prevCalories
                        prevCalories = totalCalories
                        if (deltaKcal > 0 && deltaKcal < 50) {
                            hasFtp = profileFtp > 0
                            val carbFraction = if (hasFtp && ftpPercent != null) {
                                IntensityZone.getCarbFraction(ftpPercent)
                            } else {
                                DEFAULT_CARB_FRACTION
                            }
                            val deltaCarbsGrams = deltaKcal * carbFraction / 4.0
                            tracker.addBurned(deltaCarbsGrams)
                        }
                    }
                    is RideState.Idle -> {
                        prevCalories = -1.0
                    }
                    else -> {
                        // Paused — update prevCalories so we don't get a spike on resume
                        prevCalories = totalCalories
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private data class BurnSample(
        val totalCalories: Double,
        val ftpPercent: Double?,
        val profileFtp: Int,
        val rideState: RideState,
    )

    companion object {
        /** Share of calories from carbs when intensity is unknown (no FTP or no power). */
        private const val DEFAULT_CARB_FRACTION = 0.55
    }
}
