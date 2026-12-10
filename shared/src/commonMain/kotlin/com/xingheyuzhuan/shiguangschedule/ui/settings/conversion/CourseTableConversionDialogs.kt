package com.xingheyuzhuan.shiguangschedule.ui.settings.conversion

import androidx.compose.runtime.Composable
import com.xingheyuzhuan.shiguangschedule.ui.components.CourseTablePickerDialog
import org.jetbrains.compose.resources.stringResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.dialog_title_select_export_table
import shiguangschedule.shared.generated.resources.dialog_title_select_import_table

/**
 * 课表转换相关弹窗的统一管理中心组件。
 * 根据当前的 UI 状态（ConversionUiState）动态分发渲染导入或导出各类格式的对应弹窗。
 */
@Composable
fun ConversionDialogOverlay(
    uiState: ConversionUiState,
    onDismiss: () -> Unit,
    onConfirmImport: (String) -> Unit,
    onConfirmExport: (String) -> Unit
) {
    if (uiState.showImportTableDialog) {
        CourseTablePickerDialog(
            title = stringResource(Res.string.dialog_title_select_import_table),
            onDismissRequest = onDismiss,
            onTableSelected = { onConfirmImport(it.id) }
        )
    }

    if (uiState.showExportTableDialog) {
        CourseTablePickerDialog(
            title = stringResource(Res.string.dialog_title_select_export_table),
            onDismissRequest = onDismiss,
            onTableSelected = { onConfirmExport(it.id) }
        )
    }
}
