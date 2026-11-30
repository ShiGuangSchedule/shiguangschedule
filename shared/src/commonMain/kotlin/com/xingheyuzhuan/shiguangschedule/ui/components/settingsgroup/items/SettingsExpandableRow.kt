@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.items

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.ui.components.settingsgroup.LocalItemShapes
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_collapse
import shiguangschedule.shared.generated.resources.a11y_expand
import shiguangschedule.shared.generated.resources.chevron_right_24px

/** 展开区域的作用域。 */
class ExpandableSettingsScope {
    internal val items = mutableListOf<@Composable () -> Unit>()

    fun item(content: @Composable () -> Unit) {
        items.add(content)
    }
}

/**
 * 可展开设置行，点击整行展开或折叠。展开后父行与子项构成一个连续分段组。
 *
 * @param content 展开区域，可通过 item {} 添加任意数量子项
 */
@Composable
fun SettingsExpandableRow(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    initiallyExpanded: Boolean = false,
    shapes: ListItemShapes? = null,
    content: ExpandableSettingsScope.() -> Unit,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val scope = remember(content) { ExpandableSettingsScope().apply(content) }
    val childCount = scope.items.size
    val groupCount = 1 + childCount
    val parentShapes = if (expanded) {
        ListItemDefaults.segmentedShapes(index = 0, count = groupCount)
    } else {
        shapes ?: LocalItemShapes.current
            ?: ListItemDefaults.segmentedShapes(index = 0, count = 1)
    }

    val rotation by animateFloatAsState(
        targetValue = if (expanded) -90f else 90f,
        animationSpec = tween(300),
    )

    SettingsRow(
        modifier = modifier,
        title = title,
        subtitle = subtitle,
        leading = leading,
        trailing = {
            Icon(
                imageVector = vectorResource(Res.drawable.chevron_right_24px),
                contentDescription = stringResource(
                    if (expanded) Res.string.a11y_collapse else Res.string.a11y_expand
                ),
                modifier = Modifier
                    .size(24.dp)
                    .rotate(rotation),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        onClick = { expanded = !expanded },
        enabled = enabled,
        shapes = parentShapes,
    )

    AnimatedVisibility(
        visible = expanded && enabled,
        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
        exit = fadeOut(tween(300)) + shrinkVertically(tween(300)),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            scope.items.forEachIndexed { index, child ->
                CompositionLocalProvider(
                    LocalItemShapes provides ListItemDefaults.segmentedShapes(
                        index = index + 1,
                        count = groupCount,
                    )
                ) {
                    child()
                }
            }
        }
    }
}
