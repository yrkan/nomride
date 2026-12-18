package com.nomride.glance

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import com.nomride.karoo.LayoutSize
import com.nomride.karoo.NO_DATA
import com.nomride.karoo.getLayoutSize
import io.hammerhead.karooext.models.ViewConfig

@Composable
fun QuickLogStatusView(
    lastIntakeName: String?,
    lastIntakeEmoji: String?,
    lastIntakeTimestampMs: Long,
    balance: Double,
    burnRateGph: Double,
    viewConfig: ViewConfig,
    lastIntakeAmount: String? = null,
    tapAction: Action? = null,
) {
    val layoutSize = getLayoutSize(viewConfig)
    val hasIntake = lastIntakeName != null
    val emoji = lastIntakeEmoji ?: ""
    val name = lastIntakeName ?: NO_DATA
    // "⚡ Energy Gel · 25g". The amount is left out when the name already ends with it
    // ("500ml water", "Custom 30g").
    val nameDisplay = if (emoji.isNotEmpty() && hasIntake) "$emoji $name" else name
    val display = if (lastIntakeAmount != null && hasIntake && !name.endsWith(lastIntakeAmount)) {
        "$nameDisplay · $lastIntakeAmount"
    } else {
        nameDisplay
    }
    val nameColor = if (hasIntake) GlanceColors.Food else GlanceColors.Label
    val timeAgo = formatMinutesAgo(lastIntakeTimestampMs)
    val minutesAgo = if (lastIntakeTimestampMs > 0) {
        ((System.currentTimeMillis() - lastIntakeTimestampMs) / 60_000).toInt()
    } else -1
    val timeColor = if (minutesAgo >= 0) GlanceColors.timeSinceColor(minutesAgo) else GlanceColors.Label

    DataFieldContainer(tapAction = tapAction) {
        when (layoutSize) {
            LayoutSize.SMALL -> {
                Column(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LabelText(text = "LAST FOOD", fontSize = 10.sp)
                    ValueText(text = nameDisplay, color = nameColor, fontSize = 15.sp, maxLines = 2)
                    if (hasIntake && lastIntakeAmount != null && !name.endsWith(lastIntakeAmount)) {
                        ValueText(text = lastIntakeAmount, color = GlanceColors.White, fontSize = 20.sp)
                    }
                }
            }

            LayoutSize.SMALL_WIDE -> {
                Column(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LabelText(text = "LAST FOOD", fontSize = 10.sp)
                    ValueText(text = display, color = nameColor, fontSize = 18.sp)
                    if (hasIntake) {
                        LabelText(text = timeAgo, fontSize = 11.sp, color = timeColor)
                    }
                }
            }

            LayoutSize.MEDIUM_WIDE -> {
                Column(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LabelText(text = "LAST FOOD", fontSize = 10.sp)
                    ValueText(text = display, color = nameColor, fontSize = 18.sp)
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    DualMetric(
                        label1 = "AGO",
                        value1 = timeAgo,
                        value1Color = timeColor,
                        label2 = "BAL",
                        value2 = "${balance.toInt()}g",
                        value2Color = GlanceColors.White,
                        labelFontSize = 9.sp,
                        valueFontSize = 14.sp,
                    )
                }
            }

            LayoutSize.MEDIUM -> {
                Column(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LabelText(text = "LAST FOOD", fontSize = 11.sp)
                    ValueText(text = display, color = nameColor, fontSize = 18.sp, maxLines = 2)
                    if (lastIntakeTimestampMs > 0) {
                        Spacer(modifier = GlanceModifier.height(2.dp))
                        LabelText(text = timeAgo, fontSize = 12.sp, color = timeColor)
                    }
                }
            }

            LayoutSize.LARGE -> {
                Column(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LabelText(text = "LAST FOOD", fontSize = 11.sp)
                    ValueText(text = display, color = nameColor, fontSize = 28.sp, maxLines = 2)
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    GlanceDivider()
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    MetricValueRow(
                        label = "TIME",
                        value = timeAgo,
                        valueColor = timeColor,
                        fontSize = 16.sp,
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    MetricValueRow(
                        label = "BALANCE",
                        value = "${balance.toInt()}g",
                        valueColor = GlanceColors.White,
                        fontSize = 16.sp,
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    MetricValueRow(
                        label = "BURN RATE",
                        value = "${burnRateGph.toInt()}g/h",
                        valueColor = GlanceColors.burnRateColor(burnRateGph),
                        fontSize = 16.sp,
                    )
                }
            }

            LayoutSize.NARROW -> {
                Column(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LabelText(text = "LAST FOOD", fontSize = 11.sp)
                    ValueText(text = display, color = nameColor, fontSize = 16.sp, maxLines = 3)
                    if (lastIntakeTimestampMs > 0) {
                        Spacer(modifier = GlanceModifier.height(2.dp))
                        LabelText(text = timeAgo, fontSize = 13.sp, color = timeColor)
                    }
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    LabelText(text = "Bal: ${balance.toInt()}g", fontSize = 13.sp)
                }
            }
        }
    }
}
