package app.multidrive.drive

/** The groups the dashboard totals files by. The order is also the order of the chart colours. */
enum class FileKind(val label: String) {
    Documents("Documents"),
    Presentations("Presentations"),
    Spreadsheets("Spreadsheets"),
    Images("Images"),
    Videos("Videos"),
    Pdfs("PDFs"),
    Other("Other"),
}

/** [bytes] is what the files count against the account's storage. */
data class Totals(val count: Int, val bytes: Long) {
    operator fun plus(other: Totals) = Totals(count + other.count, bytes + other.bytes)
}

fun fileKind(mimeType: String): FileKind = when {
    mimeType == "application/pdf" -> FileKind.Pdfs
    mimeType.startsWith("image/") -> FileKind.Images
    mimeType.startsWith("video/") -> FileKind.Videos
    // Checked before documents: every Office type contains "officedocument".
    "spreadsheet" in mimeType || "ms-excel" in mimeType || mimeType == "text/csv" -> FileKind.Spreadsheets
    "presentation" in mimeType || "ms-powerpoint" in mimeType -> FileKind.Presentations
    mimeType.endsWith(".document") || "wordprocessingml" in mimeType || mimeType == "application/msword" ||
        mimeType == "text/plain" -> FileKind.Documents
    else -> FileKind.Other
}
