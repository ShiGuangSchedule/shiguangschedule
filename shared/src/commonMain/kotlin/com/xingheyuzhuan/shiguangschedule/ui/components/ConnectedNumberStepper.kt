package com.xingheyuzhuan.shiguangschedule.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_decrease
import shiguangschedule.shared.generated.resources.a11y_increase
import shiguangschedule.shared.generated.resources.action_cancel
import shiguangschedule.shared.generated.resources.action_confirm
import shiguangschedule.shared.generated.resources.add_24px
import shiguangschedule.shared.generated.resources.label_range
import shiguangschedule.shared.generated.resources.placeholder_input_value
import shiguangschedule.shared.generated.resources.remove_24px

/**
 * 基于 M3 [ButtonGroup] 的 connected 数字步进器，由减号、数值、加号三格组成。
 *
 * 到达 [minValue] 或 [maxValue] 时对应一侧按钮自动禁用。
 * 点击中间数值格弹出输入对话框，输入值裁剪到范围内；[disableValueInput] 为 true 时关闭该能力。
 *
 * @param value 当前数值
 * @param onValueChange 数值变更回调
 * @param minValue 最小值
 * @param maxValue 最大值
 * @param step 增减步长，必须大于 0
 * @param unit 数值与输入框右侧显示的单位，null 表示不显示
 * @param enabled 整体是否启用
 * @param disableValueInput 是否禁用中间数值的点击输入
 */
@Composable
fun ConnectedNumberStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    minValue: Int = Int.MIN_VALUE,
    maxValue: Int = Int.MAX_VALUE,
    step: Int = 1,
    unit: String? = null,
    enabled: Boolean = true,
    disableValueInput: Boolean = false,
) {
    val safeStep = step.coerceAtLeast(1)
    val safeMin = minValue.coerceAtMost(maxValue)
    val safeMax = maxValue.coerceAtLeast(minValue)
    val currentValue = value.coerceIn(safeMin, safeMax)
    val canDecrease = enabled && (currentValue.toLong() - safeStep) >= safeMin.toLong()
    val canIncrease = enabled && (currentValue.toLong() + safeStep) <= safeMax.toLong()
    val inputEnabled = enabled && !disableValueInput

    val decreaseIcon = vectorResource(Res.drawable.remove_24px)
    val increaseIcon = vectorResource(Res.drawable.add_24px)

    var showInputDialog by remember { mutableStateOf(false) }

    fun decrease() {
        onValueChange(
            (currentValue.toLong() - safeStep).coerceAtLeast(safeMin.toLong()).toInt()
        )
    }

    fun increase() {
        onValueChange(
            (currentValue.toLong() + safeStep).coerceAtMost(safeMax.toLong()).toInt()
        )
    }

    ButtonGroup(
        overflowIndicator = { menuState ->
            ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
        },
        modifier = modifier,
        expandedRatio = 0f,
        horizontalArrangement =
            Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        customItem(
            buttonGroupContent = {
                ToggleButton(
                    checked = false,
                    onCheckedChange = { decrease() },
                    modifier = Modifier
                        .height(48.dp)
                        .widthIn(min = 48.dp),
                    enabled = canDecrease,
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                ) {
                    Icon(
                        imageVector = decreaseIcon,
                        contentDescription = stringResource(Res.string.a11y_decrease),
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
            menuContent = {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = decreaseIcon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    text = { Text(stringResource(Res.string.a11y_decrease)) },
                    onClick = { decrease() },
                    enabled = canDecrease,
                )
            },
        )

        customItem(
            buttonGroupContent = {
                ToggleButton(
                    checked = false,
                    onCheckedChange = { showInputDialog = true },
                    modifier = Modifier
                        .height(48.dp)
                        .widthIn(min = 80.dp),
                    enabled = inputEnabled,
                    shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(currentValue.toString())
                        if (!unit.isNullOrBlank()) {
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = unit,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            },
            menuContent = {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (unit.isNullOrBlank()) currentValue.toString()
                            else "$currentValue $unit"
                        )
                    },
                    onClick = { showInputDialog = true },
                    enabled = inputEnabled,
                )
            },
        )

        customItem(
            buttonGroupContent = {
                ToggleButton(
                    checked = false,
                    onCheckedChange = { increase() },
                    modifier = Modifier
                        .height(48.dp)
                        .widthIn(min = 48.dp),
                    enabled = canIncrease,
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                ) {
                    Icon(
                        imageVector = increaseIcon,
                        contentDescription = stringResource(Res.string.a11y_increase),
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
            menuContent = {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = increaseIcon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    text = { Text(stringResource(Res.string.a11y_increase)) },
                    onClick = { increase() },
                    enabled = canIncrease,
                )
            },
        )
    }

    if (showInputDialog) {
        var inputText by remember { mutableStateOf(currentValue.toString()) }
        val parsed = inputText.toIntOrNull()
        val isValid = parsed != null && parsed.toLong() in safeMin.toLong()..safeMax.toLong()
        val rangeHint = stringResource(Res.string.label_range) + "：" + safeMin + " - " + safeMax

        AlertDialog(
            onDismissRequest = { showInputDialog = false },
            text = {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { text ->
                        if (text.length <= 11 && text.matches(Regex("-?\\d*"))) {
                            inputText = text
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = !isValid,
                    label = { Text(rangeHint) },
                    placeholder = { Text(stringResource(Res.string.placeholder_input_value)) },
                    suffix = if (unit.isNullOrBlank()) null else ({ Text(unit) }),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isValid) {
                            onValueChange(parsed)
                            showInputDialog = false
                        }
                    },
                    enabled = isValid,
                ) {
                    Text(stringResource(Res.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showInputDialog = false }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}
