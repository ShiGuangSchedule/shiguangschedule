@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.xingheyuzhuan.shiguangschedule.ui.components.ConnectedNumberStepper

/** 带数字步进器的设置行，右侧使用步进器，不对外暴露点击状态。 */
@Composable
fun SettingsStepperRow(
    modifier: Modifier = Modifier,
    title: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    minValue: Int = Int.MIN_VALUE,
    maxValue: Int = Int.MAX_VALUE,
    step: Int = 1,
    unit: String? = null,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    shapes: ListItemShapes? = null,
) {
    SettingsRow(
        modifier = modifier,
        title = title,
        subtitle = subtitle,
        leading = leading,
        trailing = {
            ConnectedNumberStepper(
                value = value,
                onValueChange = onValueChange,
                minValue = minValue,
                maxValue = maxValue,
                step = step,
                unit = unit,
                enabled = enabled,
            )
        },
        enabled = enabled,
        shapes = shapes,
    )
}
