package app.multidrive.drive

import java.io.File
import java.io.IOException

/**
 * Copies a file from one account to another by way of a temporary file on the phone. Nothing is
 * shared between the accounts, so the copy is owned outright by the destination account.
 */
suspend fun DriveApi.copyBetweenAccounts(
    file: DriveFile,
    from: String,
    to: String,
    cacheDir: File,
    toFolderId: String = "root",
) {
    if (!file.isTransferable()) throw IOException("${file.name} can't be copied")
    val export = exportFormatFor(file.mimeType)
    val temp = File.createTempFile("transfer", null, cacheDir)
    try {
        temp.outputStream().use { download(from, file, it) }
        upload(
            account = to,
            source = temp,
            name = if (export?.reimportAs != null) file.name else file.downloadName(),
            mimeType = export?.mimeType ?: file.mimeType.ifEmpty { "application/octet-stream" },
            parentId = toFolderId,
            convertTo = export?.reimportAs,
        )
    } finally {
        temp.delete()
    }
}
