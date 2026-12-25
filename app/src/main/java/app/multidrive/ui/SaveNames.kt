package app.multidrive.ui

import android.webkit.MimeTypeMap

/**
 * The type to create a saved file as, taken from its name. The system numbers a clashing name
 * before the extension ("a (1).pdf") only when the two agree.
 */
internal fun mimeForName(name: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        ?: "application/octet-stream"
