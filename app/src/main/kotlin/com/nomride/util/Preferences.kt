package com.nomride.util

import android.content.Context
import android.content.SharedPreferences
import com.nomride.model.FoodTemplate
import com.nomride.model.RideNutritionState
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber

class Preferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("nomride_prefs", Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true }

    // Eat reminder interval in minutes
    var eatIntervalMinutes: Int
        get() = prefs.getInt(KEY_EAT_INTERVAL, 20)
        set(value) = prefs.edit().putInt(KEY_EAT_INTERVAL, value).apply()

    // Drink reminder interval in minutes
    var drinkIntervalMinutes: Int
        get() = prefs.getInt(KEY_DRINK_INTERVAL, 15)
        set(value) = prefs.edit().putInt(KEY_DRINK_INTERVAL, value).apply()

    // Sound alerts enabled
    var soundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SOUND_ENABLED, value).apply()

    // FIT export enabled
    var fitExportEnabled: Boolean
        get() = prefs.getBoolean(KEY_FIT_EXPORT, false)
        set(value) = prefs.edit().putBoolean(KEY_FIT_EXPORT, value).apply()

    // Tapping a graphical data field opens the log screen. Off keeps the Karoo's
    // long-press-to-edit on those fields (a tappable field takes the whole touch).
    var tapToLog: Boolean
        get() = prefs.getBoolean(KEY_TAP_TO_LOG, true)
        set(value) = prefs.edit().putBoolean(KEY_TAP_TO_LOG, value).apply()

    /** Emits [tapToLog] now and whenever it changes, so open data fields update right away. */
    fun tapToLogFlow(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_TAP_TO_LOG) trySend(tapToLog)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(tapToLog)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    // Set while a ride is recording (or paused), cleared when it ends. With [nutritionStateSavedAtMs]
    // it tells a ride resumed after NomRide or the Karoo restarted from a new ride.
    var rideInProgress: Boolean
        get() = prefs.getBoolean(KEY_RIDE_IN_PROGRESS, false)
        set(value) = prefs.edit().putBoolean(KEY_RIDE_IN_PROGRESS, value).apply()

    /** When the nutrition state was last saved, or 0. */
    val nutritionStateSavedAtMs: Long
        get() = prefs.getLong(KEY_STATE_SAVED_AT, 0L)

    // Start reminders after N minutes
    var reminderStartMinutes: Int
        get() = prefs.getInt(KEY_REMINDER_START, 30)
        set(value) = prefs.edit().putInt(KEY_REMINDER_START, value).apply()

    fun loadFoodTemplates(): List<FoodTemplate> {
        val str = prefs.getString(KEY_FOOD_TEMPLATES, null) ?: return FoodTemplate.DEFAULTS
        return try {
            json.decodeFromString(str)
        } catch (e: Exception) {
            Timber.w(e, "Failed to load food templates")
            FoodTemplate.DEFAULTS
        }
    }

    fun saveFoodTemplates(templates: List<FoodTemplate>) {
        prefs.edit().putString(KEY_FOOD_TEMPLATES, json.encodeToString(templates)).apply()
    }

    fun getDefaultTemplate(): FoodTemplate {
        return loadFoodTemplates().firstOrNull { it.isDefault } ?: FoodTemplate.DEFAULTS.first()
    }

    fun saveNutritionState(state: RideNutritionState) {
        prefs.edit()
            .putString(KEY_NUTRITION_STATE, json.encodeToString(state))
            .putLong(KEY_STATE_SAVED_AT, System.currentTimeMillis())
            .apply()
    }

    fun loadNutritionState(): RideNutritionState? {
        val str = prefs.getString(KEY_NUTRITION_STATE, null) ?: return null
        return try {
            json.decodeFromString(str)
        } catch (e: Exception) {
            Timber.w(e, "Failed to load nutrition state")
            null
        }
    }

    fun clearNutritionState() {
        prefs.edit().remove(KEY_NUTRITION_STATE).apply()
    }

    companion object {
        private const val KEY_EAT_INTERVAL = "eat_interval"
        private const val KEY_DRINK_INTERVAL = "drink_interval"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_FIT_EXPORT = "fit_export"
        private const val KEY_TAP_TO_LOG = "tap_to_log"
        private const val KEY_RIDE_IN_PROGRESS = "ride_in_progress"
        private const val KEY_STATE_SAVED_AT = "nutrition_state_saved_at"
        private const val KEY_REMINDER_START = "reminder_start"
        private const val KEY_FOOD_TEMPLATES = "food_templates"
        private const val KEY_NUTRITION_STATE = "nutrition_state"
    }
}
