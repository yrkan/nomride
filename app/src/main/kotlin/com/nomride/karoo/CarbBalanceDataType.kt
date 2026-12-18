package com.nomride.karoo

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.glance.appwidget.action.actionSendBroadcast
import com.nomride.engine.CarbBalanceTracker
import com.nomride.ui.QuickLogActivity
import com.nomride.util.Preferences
import com.nomride.glance.CarbBalanceView
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class CarbBalanceDataType(
    private val tracker: CarbBalanceTracker,
    private val preferences: Preferences,
    extension: String,
) : DataTypeImpl(extension, "carb-balance") {
    private val glance = GlanceRemoteViews()

    override fun startStream(emitter: Emitter<StreamState>) {
        val job = CoroutineScope(Dispatchers.IO).launch {
            tracker.stateFlow.collect { state ->
                emitter.onNext(
                    StreamState.Streaming(
                        DataPoint(
                            dataTypeId,
                            values = mapOf(DataType.Field.SINGLE to state.balance),
                        ),
                    ),
                )
            }
        }
        emitter.setCancellable { job.cancel() }
    }

    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        val configJob = CoroutineScope(Dispatchers.IO).launch {
            emitter.onNext(UpdateGraphicConfig(showHeader = false))
        }
        val viewJob = CoroutineScope(Dispatchers.IO).launch {
            if (config.preview) {
                val result = glance.compose(context, DpSize.Unspecified) {
                    CarbBalanceView(
                        balance = -47.0,
                        burned = 82.0,
                        eaten = 35.0,
                        burnRateGph = 45.0,
                        lastIntakeTimestampMs = System.currentTimeMillis() - 12 * 60_000,
                        viewConfig = config,
                    )
                }
                emitter.updateView(result.remoteViews)
            } else {
                // Unless turned off in settings, tapping the field opens the food log screen.
                val tapAction = actionSendBroadcast(FieldTapReceiver.intent(context, QuickLogActivity.MODE_FOOD))
                combine(tracker.stateFlow, preferences.tapToLogFlow()) { state, tap -> state to tap }.collect { (state, tapEnabled) ->
                    val result = glance.compose(context, DpSize.Unspecified) {
                        CarbBalanceView(
                            balance = state.balance,
                            burned = state.totalBurned,
                            eaten = state.totalEaten,
                            burnRateGph = state.burnRateGph,
                            lastIntakeTimestampMs = state.lastIntakeTimestampMs,
                            viewConfig = config,
                            tapAction = tapAction.takeIf { tapEnabled },
                        )
                    }
                    emitter.updateView(result.remoteViews)
                }
            }
        }
        emitter.setCancellable {
            configJob.cancel()
            viewJob.cancel()
        }
    }
}
