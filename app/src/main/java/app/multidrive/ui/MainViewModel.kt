package app.multidrive.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.multidrive.MultiDriveApp
import app.multidrive.auth.ConsentRequiredException
import app.multidrive.drive.DriveFile
import app.multidrive.drive.FileKind
import app.multidrive.drive.NewType
import app.multidrive.drive.Page
import app.multidrive.drive.Quota
import app.multidrive.drive.Totals
import app.multidrive.drive.copyBetweenAccounts
import app.multidrive.drive.downloadName
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Folder(val id: String, val name: String)

data class Item(val account: String, val file: DriveFile) {
    val key get() = "$account/${file.id}"
}

private fun countOf(items: Int) = if (items == 1) "1 item" else "$items items"

sealed interface Screen {
    data object Accounts : Screen
    data object Recent : Screen
    data object Security : Screen
    data object Phone : Screen
    data class Browse(val account: String, val path: List<Folder>, val fromDashboard: Boolean = false) : Screen
    data class Search(val query: String) : Screen
}

data class UiState(
    val screen: Screen = Screen.Recent,
    val accounts: List<String> = emptyList(),
    val quotas: Map<String, Quota> = emptyMap(),
    val items: List<Item> = emptyList(),
    /** Keys of the items ticked for a bulk action. */
    val selected: Set<String> = emptySet(),
    /** Titles of the dashboard sections the user has closed. */
    val collapsed: Set<String> = emptySet(),
    /** The dashboard's parts, top to bottom. */
    val cards: List<String> = DASHBOARD_CARDS,
    /** Width in dp of the side panel where it is docked. */
    val panelWidth: Int = 280,
    /** File totals by type for each account that has been counted. */
    val totals: Map<String, Map<FileKind, Totals>> = emptyMap(),
    /** The dashboard lists only files of this type; null lists the recent ones. */
    val kind: FileKind? = null,
    /** Narrows [kind] to one account, when it was picked from that account's storage. */
    val kindAccount: String? = null,
    val nextPageToken: String? = null,
    val loading: Boolean = false,
    /** Label of the running upload, download or copy; null when idle. */
    val transfer: String? = null,
    val message: String? = null,
    /** A just-created file waiting to be opened. */
    val open: Item? = null,
    /** Consent screen waiting to be shown. */
    val consent: PendingIntent? = null,
) {
    /** The ticked items that are still listed; a bulk action applies to exactly these. */
    val chosen get() = items.filter { it.key in selected }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MultiDriveApp
    private val prefs = application.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        UiState(
            accounts = app.accounts.accounts.value,
            collapsed = prefs.getStringSet("collapsed", null).orEmpty().toSet(),
            cards = cardOrder(prefs.getString("cards", null)),
            panelWidth = prefs.getInt("panelWidth", 280),
        ),
    )
    val state: StateFlow<UiState> = _state

    private var loadJob: Job? = null

    /** Held here so it survives the activity being recreated while the save dialog is open. */
    var pendingDownload: Item? = null
    /** The same for a bulk download waiting on the folder picker. */
    var pendingDownloads: List<Item> = emptyList()
    private var accountAwaitingConsent: String? = null

    init {
        viewModelScope.launch {
            app.accounts.accounts.collect { emails -> _state.update { it.copy(accounts = emails) } }
        }
        refresh()
    }

    // ----- Accounts -----

    fun chooseAccountIntent(): Intent = app.auth.chooseAccountIntent()

    fun connect(email: String) = action {
        val result = app.auth.authorize(email)
        if (result.hasResolution()) throw ConsentRequiredException(email, result.pendingIntent)
        onConnected(email)
    }

    fun consentShown() = _state.update { it.copy(consent = null) }

    fun consentFinished(data: Intent?) {
        val email = accountAwaitingConsent ?: return
        accountAwaitingConsent = null
        action {
            app.auth.resultFrom(data)
            onConnected(email)
        }
    }

    private fun onConnected(email: String) {
        app.accounts.add(email)
        refresh()
    }

    fun removeAccount(email: String) = action {
        // Forget the account even if revoking fails, e.g. because it left the phone.
        val revoked = runCatching { app.auth.revoke(email) }.isSuccess
        app.accounts.remove(email)
        _state.update {
            it.copy(
                quotas = it.quotas - email,
                totals = it.totals - email,
                message = if (revoked) "Removed $email" else
                    "Removed $email. Revoke its access at myaccount.google.com/permissions.",
            )
        }
    }

    /** For a reset of the app lock: nothing of the accounts stays reachable. */
    fun removeAllAccounts() {
        val emails = app.accounts.accounts.value
        emails.forEach(app.accounts::remove)
        loadJob?.cancel()
        _state.update {
            UiState(collapsed = it.collapsed, cards = it.cards, panelWidth = it.panelWidth, message = "App lock reset. Accounts disconnected.")
        }
        action { emails.forEach { email -> runCatching { app.auth.revoke(email) } } }
    }

    // ----- Navigation -----

    fun openAccount(email: String) {
        val fromDashboard = _state.value.screen == Screen.Recent
        show(Screen.Browse(email, listOf(Folder("root", "My Drive")), fromDashboard))
    }

    fun openFolder(item: Item) {
        val current = _state.value.screen
        val path = if (current is Screen.Browse && current.account == item.account) {
            current.path
        } else {
            listOf(Folder("root", "My Drive"))
        }
        // Remembered on the way down, so that going back out ends where the user started.
        val fromDashboard = current == Screen.Recent || (current is Screen.Browse && current.fromDashboard)
        show(Screen.Browse(item.account, path + Folder(item.file.id, item.file.name), fromDashboard))
    }

    fun toggleSection(title: String) {
        _state.update {
            it.copy(
                collapsed = if (title in it.collapsed) it.collapsed - title else it.collapsed + title,
                // Never leave something ticked where it can't be seen.
                selected = emptySet(),
            )
        }
        prefs.edit().putStringSet("collapsed", _state.value.collapsed).apply()
    }

    fun shiftCard(card: String, by: Int) {
        _state.update { it.copy(cards = moveCard(it.cards, card, by)) }
        prefs.edit().putString("cards", _state.value.cards.joinToString(",")).apply()
    }

    fun resizePanel(width: Int) = _state.update { it.copy(panelWidth = width.coerceIn(PANEL_MIN, PANEL_MAX)) }

    fun savePanelWidth() = prefs.edit().putInt("panelWidth", _state.value.panelWidth).apply()

    /** Picking the type that is already picked goes back to the recent files. */
    fun filterByKind(kind: FileKind?, account: String? = null) {
        _state.update {
            val again = kind == it.kind && account == it.kindAccount
            it.copy(
                kind = kind.takeUnless { again },
                kindAccount = account.takeUnless { again || kind == null },
                items = emptyList(),
                selected = emptySet(),
                // The result must be in view.
                collapsed = it.collapsed - "Recent files",
            )
        }
        refresh()
    }

    /** The account buttons take over from an account picked in the storage card. */
    fun dropKindAccount() = _state.update { it.copy(kindAccount = null) }

    fun openAccounts() {
        if (_state.value.screen != Screen.Accounts) show(Screen.Accounts)
    }

    fun openSecurity() {
        if (_state.value.screen != Screen.Security) show(Screen.Security)
    }

    fun openPhone() {
        if (_state.value.screen != Screen.Phone) show(Screen.Phone)
    }

    fun notify(message: String) = _state.update { it.copy(message = message) }

    fun openRecent() {
        if (_state.value.screen != Screen.Recent) show(Screen.Recent)
    }

    fun search(query: String) {
        if (query.isNotBlank()) show(Screen.Search(query.trim()))
    }

    fun back() {
        val screen = _state.value.screen
        if (screen is Screen.Browse && screen.path.size > 1) {
            show(screen.copy(path = screen.path.dropLast(1)))
        } else {
            // The dashboard is the start screen, so it is where the accounts list leads back to.
            val toDashboard = screen == Screen.Accounts || screen == Screen.Security || screen == Screen.Phone ||
                (screen is Screen.Browse && screen.fromDashboard)
            show(if (toDashboard) Screen.Recent else Screen.Accounts)
        }
    }

    private fun show(screen: Screen) {
        _state.update { it.copy(screen = screen, items = emptyList(), selected = emptySet(), nextPageToken = null) }
        refresh()
    }

    // ----- Loading -----

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                when (val screen = _state.value.screen) {
                    Screen.Accounts -> loadQuotas()
                    is Screen.Browse -> loadFolder(screen, null)
                    is Screen.Search -> searchAll(screen.query)
                    Screen.Recent -> loadDashboard()
                    Screen.Security, Screen.Phone -> Unit
                }
            } catch (e: Exception) {
                report(e)
            }
            _state.update { it.copy(loading = false) }
        }
    }

    fun loadMore() {
        val screen = _state.value.screen as? Screen.Browse ?: return
        val token = _state.value.nextPageToken ?: return
        if (_state.value.loading) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                loadFolder(screen, token)
            } catch (e: Exception) {
                report(e)
            }
            _state.update { it.copy(loading = false) }
        }
    }

    private suspend fun loadFolder(screen: Screen.Browse, pageToken: String?) {
        val page = app.drive.listFolder(screen.account, screen.path.last().id, pageToken)
        val items = page.files.map { Item(screen.account, it) }
        _state.update {
            it.copy(
                items = if (pageToken == null) items else it.items + items,
                nextPageToken = page.nextPageToken,
            )
        }
    }

    /** Loads each account separately, so one that fails doesn't hide the others. */
    private suspend fun loadQuotas() = coroutineScope {
        app.accounts.accounts.value.map { email ->
            async {
                attempt { app.drive.quota(email) }?.let { quota ->
                    _state.update { it.copy(quotas = it.quotas + (email to quota)) }
                }
            }
        }.awaitAll()
    }

    private suspend fun loadDashboard() = coroutineScope {
        val kind = _state.value.kind
        launch {
            loadAcrossAccounts { if (kind == null) app.drive.recent(it) else app.drive.filesOfKind(it, kind) }
        }
        launch { loadQuotas() }
        app.accounts.accounts.value.forEach { email ->
            launch {
                attempt { app.drive.totalsByKind(email) }?.let { counted ->
                    _state.update { it.copy(totals = it.totals + (email to counted)) }
                }
            }
        }
    }

    private suspend fun searchAll(query: String) = loadAcrossAccounts { app.drive.search(it, query) }

    /** Merges one page from every account, newest first. */
    private suspend fun loadAcrossAccounts(fetch: suspend (String) -> Page) = coroutineScope {
        val found = app.accounts.accounts.value.map { email ->
            async { attempt { fetch(email).files.map { Item(email, it) } }.orEmpty() }
        }.awaitAll()
        _state.update { state ->
            state.copy(items = found.flatten().sortedByDescending { it.file.modifiedTime })
        }
    }

    // ----- File actions -----

    fun create(type: NewType, name: String) {
        val screen = _state.value.screen as? Screen.Browse ?: return
        action {
            val file = app.drive.create(screen.account, type, name, screen.path.last().id)
            _state.update {
                if (type == NewType.Folder) it.copy(message = "Created $name")
                else it.copy(open = Item(screen.account, file))
            }
            refresh()
        }
    }

    fun opened() = _state.update { it.copy(open = null) }

    fun rename(item: Item, name: String) = action {
        app.drive.rename(item.account, item.file.id, name)
        refresh()
    }

    fun trash(item: Item) = action {
        app.drive.trash(item.account, item.file.id)
        _state.update { it.copy(message = "Moved ${item.file.name} to trash") }
        refresh()
    }

    fun copyTo(item: Item, destination: String) {
        transfer("Copying ${item.file.name}") {
            app.drive.copyBetweenAccounts(item.file, item.account, destination, app.cacheDir)
            "Copied ${item.file.name} to $destination"
        }
    }

    fun download(item: Item, target: Uri) {
        transfer("Downloading ${item.file.name}") {
            val out = app.contentResolver.openOutputStream(target, "wt")
                ?: throw IOException("Couldn't open the destination")
            out.use { app.drive.download(item.account, item.file, it) }
            "Saved ${item.file.name}"
        }
    }

    fun upload(source: Uri) {
        val screen = _state.value.screen as? Screen.Browse ?: return
        transfer("Uploading") {
            val name = displayName(source)
            val temp = File.createTempFile("upload", null, app.cacheDir)
            try {
                withContext(Dispatchers.IO) {
                    val input = app.contentResolver.openInputStream(source)
                        ?: throw IOException("Couldn't read $name")
                    input.use { from -> temp.outputStream().use { from.copyTo(it) } }
                }
                val type = app.contentResolver.getType(source) ?: "application/octet-stream"
                app.drive.upload(screen.account, temp, name, type, screen.path.last().id)
            } finally {
                temp.delete()
            }
            "Uploaded $name"
        }
    }

    /** Sends files from the phone to the top of an account's My Drive. */
    fun uploadLocal(files: List<File>, account: String) {
        transfer("Uploading") {
            var sent = 0
            var failure: Exception? = null
            files.forEachIndexed { index, file ->
                _state.update { it.copy(transfer = "Uploading ${index + 1} of ${files.size}") }
                try {
                    app.drive.upload(account, file, file.name, mimeForName(file.name), "root")
                    sent++
                } catch (e: Exception) {
                    if (e is CancellationException || e is ConsentRequiredException) throw e
                    failure = e
                }
            }
            failure?.let { "Uploaded $sent of ${files.size}. ${it.message ?: "Something went wrong"}" }
                ?: "Uploaded ${countOf(sent)} to $account"
        }
    }

    private suspend fun displayName(uri: Uri): String = withContext(Dispatchers.IO) {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: "upload"
    }

    // ----- Selection -----

    fun toggleSelected(item: Item) = _state.update {
        it.copy(selected = if (item.key in it.selected) it.selected - item.key else it.selected + item.key)
    }

    fun select(items: List<Item>) = _state.update { it.copy(selected = items.map(Item::key).toSet()) }

    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }

    fun trashAll(items: List<Item>) = bulk("Moving to trash", "Moved to trash:", items) {
        app.drive.trash(it.account, it.file.id)
    }

    fun copyAll(items: List<Item>, destination: String) = bulk("Copying", "Copied to $destination:", items) {
        app.drive.copyBetweenAccounts(it.file, it.account, destination, app.cacheDir)
    }

    /** Moves items of the open folder into one of its folders. */
    fun moveInto(items: List<Item>, folder: Item) =
        bulk("Moving", "Moved into ${folder.file.name}:", items) {
            app.drive.move(it.account, it.file.id, folder.file.id)
        }

    /** Saves each file into the folder the user picked; the system renames any that clash. */
    fun downloadAll(items: List<Item>, folder: Uri) {
        val parent = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        bulk("Downloading", "Saved", items) { item ->
            val target = withContext(Dispatchers.IO) {
                DocumentsContract.createDocument(
                    app.contentResolver, parent, mimeForName(item.file.downloadName()), item.file.downloadName(),
                )
            } ?: throw IOException("Couldn't create ${item.file.downloadName()}")
            var saved = false
            try {
                val out = app.contentResolver.openOutputStream(target, "wt")
                    ?: throw IOException("Couldn't open the destination")
                out.use { app.drive.download(item.account, item.file, it) }
                saved = true
            } finally {
                // Don't leave an empty or half-written file behind.
                if (!saved) runCatching { DocumentsContract.deleteDocument(app.contentResolver, target) }
            }
        }
    }

    /** One item failing doesn't stop the rest; the message says how many got through. */
    private fun bulk(doing: String, done: String, items: List<Item>, each: suspend (Item) -> Unit) {
        if (items.isEmpty()) return
        val started = transfer("$doing ${countOf(items.size)}") {
            var succeeded = 0
            var failure: Exception? = null
            items.forEachIndexed { index, item ->
                _state.update { it.copy(transfer = "$doing ${index + 1} of ${items.size}") }
                try {
                    each(item)
                    succeeded++
                } catch (e: Exception) {
                    if (e is CancellationException || e is ConsentRequiredException) throw e
                    failure = e
                }
            }
            val error = failure
            if (error == null) "$done ${countOf(succeeded)}"
            else "$done $succeeded of ${items.size}. ${error.message ?: "Something went wrong"}"
        }
        if (started) clearSelection()
    }

    // ----- Plumbing -----

    fun messageShown() = _state.update { it.copy(message = null) }

    /** Runs one transfer at a time and refreshes the screen when it succeeds. */
    private fun transfer(label: String, block: suspend () -> String): Boolean {
        if (_state.value.transfer != null) {
            _state.update { it.copy(message = "Wait for the current transfer to finish") }
            return false
        }
        _state.update { it.copy(transfer = label) }
        viewModelScope.launch {
            attempt(block)?.let { done ->
                _state.update { it.copy(message = done) }
                refresh()
            }
            _state.update { it.copy(transfer = null) }
        }
        return true
    }

    private fun action(block: suspend () -> Unit) {
        viewModelScope.launch { attempt(block) }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: Exception) {
        report(e)
        null
    }

    private fun report(e: Exception) {
        if (e is CancellationException) throw e
        if (e is ConsentRequiredException && e.pendingIntent != null) {
            // Only one consent screen at a time.
            if (accountAwaitingConsent != null) return
            accountAwaitingConsent = e.account
            _state.update { it.copy(consent = e.pendingIntent) }
        } else {
            _state.update { it.copy(message = e.message ?: "Something went wrong") }
        }
    }
}
