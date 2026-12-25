@file:OptIn(ExperimentalMaterial3Api::class)

package app.multidrive.local

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import app.multidrive.ui.DragList
import app.multidrive.ui.DragState
import app.multidrive.ui.dragRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.multidrive.drive.formatBytes
import app.multidrive.ui.Icons
import app.multidrive.ui.StorageBar
import app.multidrive.ui.mimeForName
import java.io.File

private fun hasAccess(context: Context) =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

/**
 * The files on the phone itself. [onUpload] sends files to a Drive account; [onMessage] shows a
 * short notice.
 */
@Composable
fun PhoneScreen(
    accounts: List<String>,
    onUpload: (List<File>, String) -> Unit,
    onMessage: (String) -> Unit,
    /** Opens the side panel; null where it is docked. */
    onMenu: (() -> Unit)?,
    local: LocalViewModel = viewModel(),
) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(hasAccess(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = hasAccess(context)
        if (allowed) local.reload()
        onPauseOrDispose {}
    }
    if (!allowed) {
        AccessRequest {
            allowed = hasAccess(context)
            if (allowed) local.reload()
        }
        return
    }

    val state by local.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.message) {
        state.message?.let {
            local.messageShown()
            onMessage(it)
        }
    }
    BackHandler(enabled = state.folder != null) { local.up() }
    BackHandler(enabled = state.selected.isNotEmpty()) { local.clearSelection() }

    var sheet by remember { mutableStateOf<Entry?>(null) }
    var deleting by remember { mutableStateOf<List<File>?>(null) }
    var renaming by remember { mutableStateOf<File?>(null) }
    var uploading by remember { mutableStateOf<List<File>?>(null) }
    var naming by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        val folder = state.folder
        if (folder == null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                onMenu?.let { Action(Icons.Menu, "Open side panel", it) }
                Text("Phone", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(12.dp))
            }
        } else if (state.selected.isEmpty()) {
            FolderHeader(state, onUp = local::up, onNewFolder = { naming = true }, onHidden = local::toggleHidden)
        } else {
            val chosen = state.selected.toList()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
            ) {
                Action(Icons.Close, "Clear selection", local::clearSelection)
                Text("${chosen.size}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Action(Icons.SelectAll, "Select all", local::selectAll)
                Action(Icons.Copy, "Copy") { local.hold(chosen, moving = false) }
                Action(Icons.Move, "Move") { local.hold(chosen, moving = true) }
                if (accounts.isNotEmpty() && chosen.any { it.isFile }) {
                    Action(Icons.Upload, "Upload to Drive") { uploading = chosen.filter { it.isFile } }
                }
                Action(Icons.Trash, "Delete") { deleting = chosen }
            }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        val drag = remember { DragState() }
        val list = rememberLazyListState()
        fun entryOf(path: String) = state.entries.firstOrNull { it.file.path == path }
        // Dragging something ticked takes everything ticked with it.
        fun carried(path: String): List<File> {
            val file = entryOf(path)?.file ?: return emptyList()
            return if (file in state.selected) state.selected.toList() else listOf(file)
        }
        DragList(
            drag,
            list,
            label = { path ->
                val files = carried(path)
                files.singleOrNull()?.name ?: "${files.size} items"
            },
            onLongPress = { path -> entryOf(path)?.let { local.toggle(it.file) } },
            onDrop = { from, onto ->
                val target = entryOf(onto)
                val files = carried(from)
                if (target != null && target.isFolder && target.file !in files) local.moveInto(files, target.file)
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (folder == null) {
                items(state.volumes, key = { it.root.path }) { volume ->
                    ListItem(
                        headlineContent = { Text(volume.name) },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (volume.total > 0) StorageBar(1f - volume.free.toFloat() / volume.total, 6.dp)
                                Text("${formatBytes(volume.free)} free of ${formatBytes(volume.total)}")
                            }
                        },
                        leadingContent = { Icon(Icons.Phone, contentDescription = null) },
                        modifier = Modifier.clickable { local.open(volume.root) },
                    )
                }
            } else if (state.entries.isEmpty()) {
                item {
                    Text(
                        if (state.readable) "No files" else "Android doesn't let apps open this folder.",
                        Modifier.padding(16.dp),
                    )
                }
            } else {
                items(state.entries, key = { it.file.path }) { entry ->
                    val ticked = entry.file in state.selected
                    val target = entry.isFolder && drag.over == entry.file.path &&
                        entry.file.path != drag.held && !(ticked && drag.held?.let { entryOf(it)?.file } in state.selected)
                    ListItem(
                        headlineContent = { Text(entry.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(details(context, entry)) },
                        leadingContent = {
                            Icon(
                                if (ticked) Icons.Checked else if (entry.isFolder) Icons.Folder else Icons.File,
                                contentDescription = if (ticked) "Selected" else null,
                                tint = if (ticked) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingContent = if (state.selected.isNotEmpty()) null else {
                            { Action(Icons.More, "Options for ${entry.file.name}") { sheet = entry } }
                        },
                        colors = if (ticked || target) {
                            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                        } else {
                            ListItemDefaults.colors()
                        },
                        modifier = Modifier
                            .dragRow(drag, entry.file.path)
                            .semantics { onLongClick("Select") { local.toggle(entry.file); true } }
                            .clickable {
                                when {
                                    state.selected.isNotEmpty() -> local.toggle(entry.file)
                                    entry.isFolder -> local.open(entry.file)
                                    else -> openFile(context, entry.file, share = false, onMessage)
                                }
                            },
                    )
                }
            }
        }
        }

        if (state.clipboard.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                val count = if (state.clipboard.size == 1) "1 item" else "${state.clipboard.size} items"
                Text("$count to ${if (state.moving) "move" else "copy"}", Modifier.weight(1f))
                TextButton(onClick = local::dropClipboard) { Text("Cancel") }
                TextButton(onClick = local::paste, enabled = folder != null && state.readable && !state.busy) {
                    Text("Paste here")
                }
            }
        }
    }

    sheet?.let { entry ->
        fun choose(action: () -> Unit) {
            sheet = null
            action()
        }
        ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Text(
                entry.file.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (!entry.isFolder) {
                if (accounts.isNotEmpty()) {
                    SheetRow(Icons.Upload, "Upload to Drive") { choose { uploading = listOf(entry.file) } }
                }
                SheetRow(Icons.Open, "Share") { choose { openFile(context, entry.file, share = true, onMessage) } }
            }
            SheetRow(Icons.Copy, "Copy") { choose { local.hold(listOf(entry.file), moving = false) } }
            SheetRow(Icons.Move, "Move") { choose { local.hold(listOf(entry.file), moving = true) } }
            SheetRow(Icons.Rename, "Rename") { choose { renaming = entry.file } }
            SheetRow(Icons.Trash, "Delete") { choose { deleting = listOf(entry.file) } }
            Spacer(Modifier.height(16.dp))
        }
    }

    deleting?.let { files ->
        val what = files.singleOrNull()?.name ?: "${files.size} items"
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete permanently?") },
            text = {
                Text(
                    "$what will be deleted from this phone. This can't be undone." +
                        if (files.any { it.isDirectory }) " Folders go with everything in them." else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    local.delete(files)
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    renaming?.let { file ->
        NameDialog("Rename", file.name, { renaming = null }) {
            renaming = null
            local.rename(file, it)
        }
    }
    if (naming) {
        NameDialog("New folder", "", { naming = false }) {
            naming = false
            local.newFolder(it)
        }
    }
    uploading?.let { files ->
        AlertDialog(
            onDismissRequest = { uploading = null },
            title = { Text("Upload to") },
            text = {
                Column {
                    accounts.forEach { email ->
                        TextButton(onClick = {
                            uploading = null
                            local.clearSelection()
                            onUpload(files, email)
                        }) { Text(email) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { uploading = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AccessRequest(onAnswered: () -> Unit) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAnswered() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(32.dp),
    ) {
        Icon(Icons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text("Manage files on this phone", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            "To browse, move and delete them, MultiDrive needs access to the phone's files. " +
                "Nothing is uploaded unless you choose to.",
            textAlign = TextAlign.Center,
        )
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val mine = Uri.fromParts("package", context.packageName, null)
                try {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, mine))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else {
                ask.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }) { Text("Allow access") }
    }
}

@Composable
private fun FolderHeader(state: LocalState, onUp: () -> Unit, onNewFolder: () -> Unit, onHidden: () -> Unit) {
    val folder = state.folder ?: return
    val volume = state.volumes.firstOrNull { folder.startsWith(it.root) }
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
        Action(Icons.Back, "Back", onUp)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            val name = if (folder == volume?.root) volume.name else folder.name
            Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val trail = volume?.let { folder.path.removePrefix(it.root.path).trim('/') }.orEmpty()
            if (trail.isNotEmpty()) {
                Text(
                    "${volume?.name}/$trail",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
            }
        }
        if (state.readable) Action(Icons.Add, "New folder", onNewFolder)
        Action(Icons.More, "View options") { menu = true }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem({ Text(if (state.showHidden) "Hide hidden files" else "Show hidden files") }, {
                menu = false
                onHidden()
            })
        }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, contentDescription = label) }
}

@Composable
private fun SheetRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    // The name is selected up to its extension, so typing replaces it and keeps the file type.
    var field by remember {
        val end = initial.lastIndexOf('.').takeIf { it > 0 } ?: initial.length
        mutableStateOf(TextFieldValue(initial, TextRange(0, end)))
    }
    val focus = remember { FocusRequester() }
    val name = field.text
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(field, { field = it }, Modifier.focusRequester(focus), singleLine = true)
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun details(context: Context, entry: Entry): String {
    val date = DateUtils.formatDateTime(context, entry.modified, DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_DATE)
    return if (entry.isFolder) date else "${formatBytes(entry.size)} · $date"
}

/** Hands one file to another app, which gets access to that file only. */
private fun openFile(context: Context, file: File, share: Boolean, onMessage: (String) -> Unit) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val type = mimeForName(file.name)
        val intent = if (share) {
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                file.name,
            )
        } else {
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        onMessage("No app on this phone opens ${file.name}")
    } catch (_: IllegalArgumentException) {
        onMessage("Couldn't open ${file.name}")
    }
}
