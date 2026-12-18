package com.nomride.engine

import com.nomride.model.IntakeEntry
import com.nomride.model.RideNutritionState
import com.nomride.util.Preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/**
 * Holds the ride's nutrition state. The burn engine updates it from a background thread while
 * logging happens on the main thread, so every read-modify-write of the state is @Synchronized;
 * otherwise a burn update could overwrite a food entry logged at the same moment.
 */
class CarbBalanceTracker(private val preferences: Preferences) {
    private val _stateFlow = MutableStateFlow(RideNutritionState())
    val stateFlow: StateFlow<RideNutritionState> = _stateFlow.asStateFlow()

    private val burnRateSamples = mutableListOf<Pair<Long, Double>>()

    private var lastSaveTimeMs = 0L
    private val saveIntervalMs = 30_000L
    private val debounceMs = 3_000L
    private var lastLogTimeMs = 0L

    private var isRiding = false

    /**
     * True while a ride is recording or paused, set by NomRideExtension from the Karoo's ride state.
     * Food and water are only logged then, so nothing logged on the ride screen before Start (or
     * after the ride) ends up in a ride's totals.
     */
    @Volatile
    var rideActive: Boolean = false

    enum class LogResult { LOGGED, TOO_SOON, NO_RIDE }

    fun init() {
        val saved = preferences.loadNutritionState()
        if (saved != null) {
            _stateFlow.value = saved
            Timber.d("Restored nutrition state: burned=%.1f eaten=%.1f", saved.totalBurned, saved.totalEaten)
        }
    }

    fun onRideStart() {
        if (!isRiding) {
            isRiding = true
            // NomRideExtension has already reset the state unless this ride is being resumed.
            val current = _stateFlow.value
            Timber.d("Ride recording: burned=%.1f eaten=%.1f", current.totalBurned, current.totalEaten)
        }
    }

    fun onRideEnd() {
        if (isRiding) {
            isRiding = false
            forceSave()
            Timber.d("Ride ended, state saved. Burned=%.1f Eaten=%.1f", _stateFlow.value.totalBurned, _stateFlow.value.totalEaten)
        }
    }

    fun onNewRide() {
        Timber.d("New ride — resetting nutrition state")
        reset()
    }

    @Synchronized
    fun addBurned(grams: Double) {
        if (grams <= 0) return
        val now = System.currentTimeMillis()
        val current = _stateFlow.value

        burnRateSamples.add(now to grams)
        val cutoff = now - 5 * 60 * 1000L
        burnRateSamples.removeAll { it.first < cutoff }

        val burnRate = if (burnRateSamples.size > 1) {
            val windowMs = burnRateSamples.last().first - burnRateSamples.first().first
            if (windowMs > 0) {
                val totalGrams = burnRateSamples.sumOf { it.second }
                totalGrams / (windowMs / 3_600_000.0)
            } else 0.0
        } else 0.0

        _stateFlow.value = current.copy(
            totalBurned = current.totalBurned + grams,
            burnRateGph = burnRate,
        )
        maybeSave(now)
    }

    /** Logs [entry] unless no ride is active or something was logged in the last few seconds. */
    @Synchronized
    fun logIntake(entry: IntakeEntry): LogResult {
        if (!rideActive) return LogResult.NO_RIDE
        val now = System.currentTimeMillis()
        if (now - lastLogTimeMs < debounceMs) {
            Timber.d("Debounced intake log")
            return LogResult.TOO_SOON
        }
        lastLogTimeMs = now

        val current = _stateFlow.value
        _stateFlow.value = current.copy(
            totalEaten = current.totalEaten + entry.carbsGrams,
            lastIntakeTimestampMs = entry.timestampMs,
            lastIntakeName = entry.templateName,
            lastIntakeEmoji = entry.templateEmoji,
            intakeLog = current.intakeLog + entry,
        )
        maybeSave(now)
        Timber.d("Logged food: %s %.0fg", entry.templateName, entry.carbsGrams)
        return LogResult.LOGGED
    }

    /** Logs water, with the same conditions as [logIntake]. */
    @Synchronized
    fun logWater(ml: Double): LogResult {
        if (!rideActive) return LogResult.NO_RIDE
        val now = System.currentTimeMillis()
        if (now - lastLogTimeMs < debounceMs) return LogResult.TOO_SOON
        lastLogTimeMs = now

        val entry = IntakeEntry(
            timestampMs = now,
            carbsGrams = 0.0,
            type = IntakeEntry.IntakeType.WATER,
            templateName = "${ml.toInt()}ml water",
            waterMl = ml,
        )
        val current = _stateFlow.value
        _stateFlow.value = current.copy(
            totalWaterMl = current.totalWaterMl + ml,
            lastIntakeTimestampMs = now,
            lastIntakeName = entry.templateName,
            lastIntakeEmoji = "💧",
            intakeLog = current.intakeLog + entry,
        )
        maybeSave(now)
        Timber.d("Logged water: %.0fml", ml)
        return LogResult.LOGGED
    }

    /** Removes and returns the last entry, or null if there is none within the undo window. */
    @Synchronized
    fun undoLast(): IntakeEntry? {
        val current = _stateFlow.value
        val lastEntry = current.intakeLog.lastOrNull() ?: return null

        val now = System.currentTimeMillis()
        if (now - lastEntry.timestampMs > UNDO_WINDOW_MS) {
            Timber.d("Undo window expired")
            return null
        }

        val newLog = current.intakeLog.dropLast(1)
        val prevEntry = newLog.lastOrNull()

        _stateFlow.value = when (lastEntry.type) {
            IntakeEntry.IntakeType.FOOD -> current.copy(
                totalEaten = (current.totalEaten - lastEntry.carbsGrams).coerceAtLeast(0.0),
                lastIntakeTimestampMs = prevEntry?.timestampMs ?: 0L,
                lastIntakeName = prevEntry?.templateName,
                lastIntakeEmoji = prevEntry?.templateEmoji,
                intakeLog = newLog,
            )
            IntakeEntry.IntakeType.WATER -> current.copy(
                totalWaterMl = (current.totalWaterMl - lastEntry.waterMl).coerceAtLeast(0.0),
                lastIntakeTimestampMs = prevEntry?.timestampMs ?: 0L,
                lastIntakeName = prevEntry?.templateName,
                lastIntakeEmoji = prevEntry?.templateEmoji,
                intakeLog = newLog,
            )
        }
        Timber.d("Undid last entry: %s", lastEntry.templateName)
        return lastEntry
    }

    @Synchronized
    fun reset() {
        _stateFlow.value = RideNutritionState()
        burnRateSamples.clear()
        lastLogTimeMs = 0L
        preferences.clearNutritionState()
    }

    /** The last entry if it can still be undone, else null. */
    fun undoableEntry(): IntakeEntry? =
        _stateFlow.value.intakeLog.lastOrNull()
            ?.takeIf { System.currentTimeMillis() - it.timestampMs <= UNDO_WINDOW_MS }

    @Synchronized
    fun forceSave() {
        preferences.saveNutritionState(_stateFlow.value)
    }

    private fun maybeSave(now: Long) {
        if (now - lastSaveTimeMs > saveIntervalMs) {
            preferences.saveNutritionState(_stateFlow.value)
            lastSaveTimeMs = now
        }
    }

    companion object {
        /** How long after logging an entry it can be undone. */
        const val UNDO_WINDOW_MS = 60_000L
    }
}
