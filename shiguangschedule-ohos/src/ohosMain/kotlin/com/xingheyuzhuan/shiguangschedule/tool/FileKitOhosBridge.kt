package com.xingheyuzhuan.shiguangschedule.tool

import io.github.vinceglb.filekit.dialogs.FileKitOhos
import io.github.vinceglb.filekit.dialogs.OhosDocumentPicker
import io.github.vinceglb.filekit.dialogs.OhosDocumentSaveRequest
import io.github.vinceglb.filekit.dialogs.OhosDocumentSelectRequest
import io.github.vinceglb.filekit.dialogs.OhosFileSharer
import io.github.vinceglb.filekit.dialogs.OhosShareRequest
import ohos_ffi.pickDocuments
import ohos_ffi.saveDocument
import ohos_ffi.share
import org.koin.core.annotation.Single

private object OhosDocumentPickerBridge : OhosDocumentPicker {
    override suspend fun pickDocuments(request: OhosDocumentSelectRequest): List<String> =
        pickDocuments(
            multiple = request.multiple,
            maxItems = request.maxItems ?: 0,
            fileSuffixFilters = request.fileSuffixFilters,
        )

    override suspend fun saveDocument(request: OhosDocumentSaveRequest): String? =
        saveDocument(
            suggestedName = request.suggestedName,
            defaultExtension = request.defaultExtension.orEmpty(),
            allowedExtensions = request.allowedExtensions?.toList().orEmpty(),
        )
}

private object OhosFileSharerBridge : OhosFileSharer {
    override suspend fun share(request: OhosShareRequest) {
        share(
            files = request.files,
            mimeType = request.mimeType,
            metaTitle = request.metaTitle.orEmpty(),
        )
    }
}

@Single(createdAtStart = true)
class FileKitOhosBridgeInitializer {
    init {
        FileKitOhos.documentPicker = OhosDocumentPickerBridge
        FileKitOhos.fileSharer = OhosFileSharerBridge
    }
}
