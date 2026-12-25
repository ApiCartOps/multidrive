package app.multidrive.drive

const val FOLDER_MIME = "application/vnd.google-apps.folder"
private const val GOOGLE_PREFIX = "application/vnd.google-apps."
private const val OFFICE = "application/vnd.openxmlformats-officedocument."

data class DriveFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long?,
    val modifiedTime: String,
    val webViewLink: String?,
) {
    val isFolder get() = mimeType == FOLDER_MIME
    val isGoogleNative get() = mimeType.startsWith(GOOGLE_PREFIX)
}

/** What the New menu can create empty in Drive. */
enum class NewType(val label: String, val mimeType: String) {
    Folder("Folder", FOLDER_MIME),
    Document("Google Docs", "${GOOGLE_PREFIX}document"),
    Spreadsheet("Google Sheets", "${GOOGLE_PREFIX}spreadsheet"),
    Presentation("Google Slides", "${GOOGLE_PREFIX}presentation"),
}

/** [limit] is null for accounts with unlimited storage. */
data class Quota(val used: Long, val limit: Long?)

data class Page(val files: List<DriveFile>, val nextPageToken: String?)

/** How a Google-native file leaves Drive: it has no bytes of its own, so it must be exported. */
data class ExportFormat(val mimeType: String, val extension: String, val reimportAs: String?)

private val exports = mapOf(
    "${GOOGLE_PREFIX}document" to ExportFormat(
        "${OFFICE}wordprocessingml.document", ".docx", "${GOOGLE_PREFIX}document",
    ),
    "${GOOGLE_PREFIX}spreadsheet" to ExportFormat(
        "${OFFICE}spreadsheetml.sheet", ".xlsx", "${GOOGLE_PREFIX}spreadsheet",
    ),
    "${GOOGLE_PREFIX}presentation" to ExportFormat(
        "${OFFICE}presentationml.presentation", ".pptx", "${GOOGLE_PREFIX}presentation",
    ),
    "${GOOGLE_PREFIX}drawing" to ExportFormat("image/png", ".png", null),
)

fun exportFormatFor(mimeType: String): ExportFormat? = exports[mimeType]

/** Folders, forms, shortcuts and the like have no content that can be transferred. */
fun DriveFile.isTransferable() = !isGoogleNative || exportFormatFor(mimeType) != null

/** Drive names needn't have an extension, but the phone relies on one to open the file. */
private val extensions = mapOf(
    "application/pdf" to ".pdf",
    "application/zip" to ".zip",
    "${OFFICE}wordprocessingml.document" to ".docx",
    "${OFFICE}spreadsheetml.sheet" to ".xlsx",
    "${OFFICE}presentationml.presentation" to ".pptx",
    "image/jpeg" to ".jpg",
    "image/png" to ".png",
    "image/gif" to ".gif",
    "video/mp4" to ".mp4",
    "audio/mpeg" to ".mp3",
    "text/plain" to ".txt",
    "text/csv" to ".csv",
)

private val hasExtension = Regex("""\.[A-Za-z0-9]{1,5}$""")

fun DriveFile.downloadName(): String {
    // An exported file needs the export's extension whatever it is called; others keep their own.
    exportFormatFor(mimeType)?.extension?.let { extension ->
        return if (name.endsWith(extension, ignoreCase = true)) name else name + extension
    }
    val extension = extensions[mimeType]
    return if (extension == null || hasExtension.containsMatchIn(name)) name else name + extension
}

/** Escapes a value for use inside a quoted string in a Drive `q` expression. */
fun escapeQuery(value: String) = value.replace("\\", "\\\\").replace("'", "\\'")

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return String.format(java.util.Locale.US, "%.1f %s", value, units[unit])
}
