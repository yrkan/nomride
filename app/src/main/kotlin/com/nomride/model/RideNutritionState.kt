package com.nomride.model

import kotlinx.serialization.Serializable

@Serializable
data class RideNutritionState(
    val totalBurned: Double = 0.0,
    val totalEaten: Double = 0.0,
    val totalWaterMl: Double = 0.0,
    val burnRateGph: Double = 0.0,
    val lastIntakeTimestampMs: Long = 0L,
    val lastIntakeName: String? = null,
    val lastIntakeEmoji: String? = null,
    val intakeLog: List<IntakeEntry> = emptyList(),
) {
    val balance: Double get() = totalEaten - totalBurned

    /** Time of the last food entry (water excluded), or 0 if none. */
    val lastFoodTimestampMs: Long
        get() = intakeLog.lastOrNull { it.type == IntakeEntry.IntakeType.FOOD }?.timestampMs ?: 0L

    /** Time of the last water entry, or 0 if none. */
    val lastWaterTimestampMs: Long
        get() = intakeLog.lastOrNull { it.type == IntakeEntry.IntakeType.WATER }?.timestampMs ?: 0L
}
