package app.multidrive.local

import android.app.Application
import android.os.StatFs
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Internal storage, or an SD card. */
data class Volume(val name: String, val root: File, val free: Long, val total: Long)

data class Entry(val file: File, val isFolder: Boolean, val size: Long, val modified: Long)

data class LocalState(
    val volumes: List<Volume> = emptyList(),
    /** Null while the list of volumes is showing. */
    val folder: File? = null,
    val entries: List<Entry> = emptyList(),
    val readable: Boolean = true,
    val selected: Set<File> = emptySet(),
    /** Waiting to be pasted. */
    val clipboard: List<File> = emptyList(),
    val moving: Boolean = false,
    val showHidden: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
)

class LocalViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(LocalState())
    val state: StateFlow<LocalState> = _state

    /** Called whenever the screen comes back, as files may have changed underneath it. */
    fun reload() {
        viewModelScope.launch { load() }
    }

    fun open(folder: File?) {
        _state.update { it.copy(folder = folder, entries = emptyList(), selected = emptySet()) }
        reload()
    }

    /** One level up; from the top of a volume, back to the list of volumes. */
    fun up() {
        val current = _state.value.folder ?: return
        open(current.parentFile.takeUnless { _state.value.volumes.any { it.root == current } })
    }

    fun toggle(file: File) = _state.update {
        it.copy(selected = if (file in it.selected) it.selected - file else it.selected + file)
    }

    fun selectAll() = _state.update { state -> state.copy(selected = state.entries.map { it.file }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }

    fun toggleHidden() {
        _state.update { it.copy(showHidden = !it.showHidden, selected = emptySet()) }
        reload()
    }

    fun hold(files: List<File>, moving: Boolean) =
        _state.update { it.copy(clipboard = files, moving = moving, selected = emptySet()) }

    fun dropClipboard() = _state.update { it.copy(clipboard = emptyList()) }

    fun paste() {
        val current = _state.value
        val into = current.folder ?: return
        each(if (current.moving) "Moved" else "Copied", current.clipboard) {
            if (current.moving) LocalFiles.move(it, into) else LocalFiles.copy(it, into)
        }
        dropClipboard()
    }

    fun moveInto(files: List<File>, folder: File) =
        each("Moved into ${folder.name}:", files) { LocalFiles.move(it, folder) }

    fun delete(files: List<File>) = each("Deleted", files, LocalFiles::delete)

    fun rename(file: File, name: String) = each("Renamed", listOf(file)) { LocalFiles.rename(it, name) }

    fun newFolder(name: String) {
        val parent = _state.value.folder ?: return
        each("Created", listOf(parent)) { LocalFiles.newFolder(it, name) }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** Runs one change at a time. A failure on one item doesn't stop the others. */
    private fun each(done: String, files: List<File>, change: (File) -> Unit) {
        if (_state.value.busy) {
            _state.update { it.copy(message = "Wait for the current operation to finish") }
            return
        }
        _state.update { it.copy(busy = true, selected = emptySet()) }
        viewModelScope.launch {
            var succeeded = 0
            var failure: String? = null
            withContext(Dispatchers.IO) {
                files.forEach { file ->
                    runCatching { change(file) }
                        .onSuccess { succeeded++ }
                        .onFailure { failure = it.message ?: "Something went wrong" }
                }
            }
            val items = if (succeeded == 1) "1 item" else "$succeeded items"
            val message = failure?.let { "$done $succeeded of ${files.size}. $it" } ?: "$done $items"
            _state.update { it.copy(busy = false, message = message) }
            load()
        }
    }

    private suspend fun load() {
        val folder = _state.value.folder
        val hidden = _state.value.showHidden
        val (volumes, listed) = withContext(Dispatchers.IO) {
            findVolumes() to folder?.let { LocalFiles.list(it, hidden) }
                ?.map { Entry(it, it.isDirectory, it.length(), it.lastModified()) }
        }
        _state.update { state ->
            // The user may have moved on while this was loading.
            if (state.folder != folder) state.copy(volumes = volumes)
            else state.copy(
                volumes = volumes,
                entries = listed.orEmpty(),
                readable = folder == null || listed != null,
                selected = state.selected.intersect(listed.orEmpty().map { it.file }.toSet()),
            )
        }
    }

    /** The app's own directory on each volume sits under <root>/Android, which gives the root. */
    private fun findVolumes(): List<Volume> = getApplication<Application>().getExternalFilesDirs(null)
        .filterNotNull()
        .map { File(it.path.substringBefore("/Android/")) }
        .mapIndexed { index, root ->
            val space = runCatching { StatFs(root.path) }.getOrNull()
            Volume(
                name = if (index == 0) "Internal storage" else "SD card",
                root = root,
                free = space?.availableBytes ?: 0,
                total = space?.totalBytes ?: 0,
            )
        }
}
