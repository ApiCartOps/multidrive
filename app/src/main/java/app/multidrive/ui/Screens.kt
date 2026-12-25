@file:OptIn(ExperimentalMaterial3Api::class)

package app.multidrive.ui

import android.accounts.AccountManager
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.multidrive.drive.FOLDER_MIME
import app.multidrive.drive.NewType
import app.multidrive.drive.Quota
import app.multidrive.drive.Totals
import app.multidrive.drive.downloadName
import app.multidrive.drive.formatBytes
import app.multidrive.drive.isTransferable
import app.multidrive.local.PhoneScreen
import app.multidrive.lock.LockScreen
import app.multidrive.lock.LockViewModel
import app.multidrive.lock.SecurityScreen
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun MultiDriveUi(viewModel: MainViewModel, lock: LockViewModel) {
    // The dashboard's account filter, shared by its header and its list.
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    MultiDriveTheme {
        if (lock.opened) AppContent(viewModel, lock, filter) { filter = it }
        // Composed after the app, so its window is the one on top.
        if (lock.locked) LockScreen(lock, onReset = viewModel::removeAllAccounts)
    }
}

@Composable
private fun AppContent(
    viewModel: MainViewModel,
    lock: LockViewModel,
    filter: String?,
    onFilter: (String?) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    val consent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { viewModel.consentFinished(it.data) }

    val accountPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val email = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (result.resultCode == Activity.RESULT_OK && email != null) viewModel.connect(email)
    }

    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.upload(uri)
    }

    LaunchedEffect(state.consent) {
        state.consent?.let {
            viewModel.consentShown()
            consent.launch(IntentSenderRequest.Builder(it.intentSender).build())
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            // Cleared afterwards: clearing restarts this effect, which would dismiss the message.
            snackbar.showSnackbar(it)
            viewModel.messageShown()
        }
    }
    val context = LocalContext.current
    LaunchedEffect(state.open) {
        state.open?.let {
            viewModel.opened()
            openInDrive(context, it)
        }
    }
    BackHandler(enabled = state.screen != Screen.Recent) { viewModel.back() }
    BackHandler(enabled = state.screen == Screen.Recent && state.kind != null) { viewModel.filterByKind(null) }

    // Registered after the one above, so back clears a selection before it leaves the screen.
    BackHandler(enabled = state.chosen.isNotEmpty()) { viewModel.clearSelection() }

    var creating by remember { mutableStateOf<NewType?>(null) }
    var newSheet by remember { mutableStateOf(false) }

    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    fun then(action: () -> Unit): () -> Unit = {
        scope.launch { drawer.close() }
        action()
    }
    val addAccount = { accountPicker.launch(viewModel.chooseAccountIntent()) }
    val panel: @Composable () -> Unit = {
        SidePanel(
            state,
            onDashboard = then(viewModel::openRecent),
            onPhone = then(viewModel::openPhone),
            onSecurity = then(viewModel::openSecurity),
            onAccounts = then(viewModel::openAccounts),
            onAccount = { email -> then { viewModel.openAccount(email) }() },
            onAddAccount = then(addAccount),
        )
    }
    // Room for the panel beside the content: a tablet, or a phone on its side.
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val docked = width >= 600.dp
    val openMenu: (() -> Unit)? = if (docked) null else {
        { scope.launch { drawer.open() } }
    }

    val body: @Composable () -> Unit = {
    Scaffold(
        floatingActionButton = {
            when (state.screen) {
                Screen.Accounts -> ExtendedFloatingActionButton(
                    onClick = { accountPicker.launch(viewModel.chooseAccountIntent()) },
                    icon = { Icon(Icons.Add, contentDescription = null) },
                    text = { Text("Add account") },
                )
                is Screen.Browse -> if (state.chosen.isEmpty()) ExtendedFloatingActionButton(
                    onClick = { newSheet = true },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    icon = { Icon(Icons.Add, contentDescription = null) },
                    text = { Text("New") },
                )
                Screen.Recent -> if (state.accounts.isEmpty()) {
                    ExtendedFloatingActionButton(
                        onClick = { accountPicker.launch(viewModel.chooseAccountIntent()) },
                        icon = { Icon(Icons.Add, contentDescription = null) },
                        text = { Text("Add account") },
                    )
                }
                is Screen.Search, Screen.Security, Screen.Phone -> Unit
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.screen != Screen.Accounts && state.chosen.isEmpty()) {
                FilesHeader(state, filter, openMenu, viewModel::back, viewModel::refresh)
            }
            state.transfer?.let {
                Text(
                    "$it…",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            if (state.loading || state.transfer != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            when (state.screen) {
                Screen.Accounts -> AccountsScreen(
                    state,
                    onOpen = viewModel::openAccount,
                    onRemove = viewModel::removeAccount,
                    onSearch = viewModel::search,
                    onRefresh = viewModel::refresh,
                    onMenu = openMenu,
                )
                Screen.Security -> SecurityScreen(lock, openMenu)
                Screen.Phone -> PhoneScreen(state.accounts, viewModel::uploadLocal, viewModel::notify, openMenu)
                else -> FilesScreen(state, viewModel, filter, onFilter)
            }
        }
    }
    }

    if (docked) {
        // The row takes the side insets (a camera cutout, say), so neither half adds them again.
        Row(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            // Never more than half the window, however wide it was made on a bigger one.
            val panelWidth = minOf(state.panelWidth.dp, width / 2)
            Box(Modifier.width(panelWidth).fillMaxHeight().statusBarsPadding().navigationBarsPadding()) { panel() }
            PanelDivider(panelWidth.value.toInt(), viewModel::resizePanel, viewModel::savePanelWidth)
            Box(Modifier.weight(1f).fillMaxHeight()) { body() }
        }
    } else {
        // Swiping opens it only on the dashboard, accounts and security, where back has nothing else to do.
        val swipes = state.screen == Screen.Recent || state.screen == Screen.Accounts || state.screen == Screen.Security
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen || (swipes && state.chosen.isEmpty()),
            drawerContent = {
                ModalDrawerSheet(drawer) { panel() }
            },
        ) { body() }
        BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    }

    if (newSheet) {
        ModalBottomSheet(onDismissRequest = { newSheet = false }) {
            SheetAction(Icons.Upload, "Upload") {
                newSheet = false
                upload.launch(arrayOf("*/*"))
            }
            HorizontalDivider()
            NewType.entries.forEach { type ->
                ListItem(
                    headlineContent = { Text(type.label) },
                    leadingContent = { TypeIcon(type.mimeType) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable {
                        newSheet = false
                        creating = type
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    creating?.let { type ->
        val title = if (type == NewType.Folder) "New folder" else "New ${type.label} file"
        NameDialog(title, "", onDismiss = { creating = null }) {
            creating = null
            viewModel.create(type, it)
        }
    }
}

@Composable
private fun AccountsScreen(
    state: UiState,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onSearch: (String) -> Unit,
    onRefresh: () -> Unit,
    onMenu: (() -> Unit)?,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                onMenu?.let { MenuButton(it) }
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search all accounts") },
                    leadingIcon = { Icon(Icons.Search, contentDescription = null) },
                    singleLine = true,
                    enabled = state.accounts.isNotEmpty(),
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRefresh) { Icon(Icons.Refresh, contentDescription = "Refresh") }
            }
        }
        val quotas = state.accounts.mapNotNull { state.quotas[it] }
        if (quotas.size > 1) {
            item { CombinedStorage(quotas) }
        }
        if (state.accounts.isEmpty()) {
            item { Text("Add a Google account to see its Drive here.", Modifier.padding(top = 12.dp)) }
        } else {
            item { Text("Accounts", style = MaterialTheme.typography.titleSmall) }
        }
        items(state.accounts, key = { it }) { email ->
            AccountCard(
                email = email,
                quota = state.quotas[email],
                onOpen = { onOpen(email) },
                onRemove = { removing = email },
            )
        }
    }

    removing?.let { email ->
        ConfirmDialog(
            title = "Remove account?",
            text = "$email will be disconnected from MultiDrive. Its files stay in Drive.",
            confirm = "Remove",
            onDismiss = { removing = null },
        ) {
            removing = null
            onRemove(email)
        }
    }
}

@Composable
private fun CombinedStorage(quotas: List<Quota>) {
    val used = quotas.sumOf { it.used }
    val total = if (quotas.all { it.limit != null }) quotas.sumOf { it.limit!! } else null
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Storage across all accounts", style = MaterialTheme.typography.bodySmall)
            Text(
                formatBytes(used) + (total?.let { " of ${formatBytes(it)} used" } ?: " used"),
                style = MaterialTheme.typography.headlineSmall,
            )
            if (total != null && total > 0) StorageBar(used.toFloat() / total, 8.dp)
        }
    }
}

@Composable
internal fun StorageBar(fraction: Float, height: Dp) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        trackColor = MaterialTheme.colorScheme.secondaryContainer,
        gapSize = 0.dp,
        drawStopIndicator = {},
        modifier = Modifier.fillMaxWidth().height(height),
    )
}

private val avatarColors = listOf(
    Color(0xFF0B57D0), Color(0xFF146C2E), Color(0xFF8E24AA), Color(0xFFB3261E), Color(0xFF00677D),
)

internal fun avatarColor(email: String) = avatarColors[email.hashCode().mod(avatarColors.size)]

@Composable
private fun MenuButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Menu, contentDescription = "Open side panel") }
}

@Composable
private fun AccountCard(email: String, quota: Quota?, onOpen: () -> Unit, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    OutlinedCard(onClick = onOpen, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .background(avatarColor(email), CircleShape),
            ) {
                Text(email.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).padding(start = 16.dp),
            ) {
                Text(email, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val limit = quota?.limit
                if (limit != null && limit > 0) StorageBar(quota.used.toFloat() / limit, 4.dp)
                Text(
                    text = when {
                        quota == null -> "Storage not loaded"
                        limit == null -> "${formatBytes(quota.used)} used"
                        else -> "${formatBytes(quota.used)} of ${formatBytes(limit)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.More, contentDescription = "Options for $email")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem({ Text("Remove account") }, {
                        menu = false
                        onRemove()
                    })
                }
            }
        }
    }
}

@Composable
private fun FilesHeader(
    state: UiState,
    filter: String?,
    onMenu: (() -> Unit)?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    val (title, subtitle) = when (val screen = state.screen) {
        is Screen.Browse -> screen.path.last().name to screen.account
        is Screen.Search -> "“${screen.query}”" to "All accounts"
        Screen.Recent -> "Dashboard" to (filter?.takeIf { it in state.accounts } ?: "All accounts")
        Screen.Accounts, Screen.Security, Screen.Phone -> return
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
        // Recent is a tab of its own, so it has nothing to go back to.
        if (state.screen != Screen.Recent) {
            IconButton(onClick = onBack) { Icon(Icons.Back, contentDescription = "Back") }
        } else {
            onMenu?.let { MenuButton(it) }
        }
        Column(Modifier.weight(1f).padding(horizontal = if (state.screen == Screen.Recent) 12.dp else 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRefresh) { Icon(Icons.Refresh, contentDescription = "Refresh") }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun TypeIcon(type: String) {
    val dark = isSystemInDarkTheme()
    fun tone(light: Long, night: Long) = Color(if (dark) night else light)
    val folder = type == FOLDER_MIME
    val tint = when {
        folder -> MaterialTheme.colorScheme.onSurfaceVariant
        "spreadsheet" in type -> tone(0xFF146C2E, 0xFF6DD58C)
        "presentation" in type -> tone(0xFFA56300, 0xFFFDD663)
        "document" in type || "wordprocessing" in type -> tone(0xFF0B57D0, 0xFFA8C7FA)
        type == "application/pdf" || type.startsWith("image/") || type.startsWith("video/") ->
            tone(0xFFB3261E, 0xFFF2B8B5)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(if (folder) Icons.Folder else Icons.File, contentDescription = null, tint = tint)
}

/** Drive sends RFC 3339 timestamps; the year is only shown when it isn't the current one. */
private fun shortDate(timestamp: String): String? = runCatching {
    val date = Instant.parse(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
    val pattern = if (date.year == LocalDate.now().year) "d MMM" else "d MMM yyyy"
    date.format(DateTimeFormatter.ofPattern(pattern))
}.getOrNull()

private fun openInDrive(context: Context, item: Item) {
    val link = item.file.webViewLink ?: return
    // authuser makes Drive use the account that owns the file.
    val uri = Uri.parse(link).buildUpon().appendQueryParameter("authuser", item.account).build()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
    }
}

private fun dateGroup(timestamp: String): String {
    val date = runCatching { Instant.parse(timestamp).atZone(ZoneId.systemDefault()).toLocalDate() }
        .getOrNull() ?: return "Older"
    val today = LocalDate.now()
    return when {
        !date.isBefore(today) -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.isAfter(today.minusDays(7)) -> "Last 7 days"
        else -> "Older"
    }
}

/** The system's save dialog, with the file type following the suggested name. */
private class SaveFile : ActivityResultContracts.CreateDocument("application/octet-stream") {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).setType(mimeForName(input))
}

private sealed interface Prompt {
    data class Rename(val item: Item) : Prompt
    data class Trash(val item: Item) : Prompt
    data class CopyTo(val item: Item) : Prompt
    data class TrashMany(val items: List<Item>) : Prompt
    data class CopyMany(val items: List<Item>) : Prompt
}

@Composable
private fun FilesScreen(state: UiState, viewModel: MainViewModel, filter: String?, onFilter: (String?) -> Unit) {
    val context = LocalContext.current
    var prompt by remember { mutableStateOf<Prompt?>(null) }
    var sheet by remember { mutableStateOf<Item?>(null) }
    val recent = state.screen == Screen.Recent
    // A removed account must not leave the list filtered down to nothing.
    val kindAccount = state.kindAccount?.takeIf { it in state.accounts }
    val shown = (kindAccount ?: filter)?.takeIf { recent && it in state.accounts }
        ?.let { account -> state.items.filter { it.account == account } }
        ?: state.items
    val groups = if (recent) shown.groupBy { dateGroup(it.file.modifiedTime) } else mapOf("" to shown)

    val saveAs = rememberLauncherForActivityResult(
        SaveFile(),
    ) { uri ->
        val item = viewModel.pendingDownload
        viewModel.pendingDownload = null
        if (uri != null && item != null) viewModel.download(item, uri)
    }

    val saveAll = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val items = viewModel.pendingDownloads
        viewModel.pendingDownloads = emptyList()
        if (uri != null) viewModel.downloadAll(items, uri)
    }

    val chosen = state.chosen
    val selecting = chosen.isNotEmpty()
    if (selecting) {
        val listed = if (recent && "Recent files" in state.collapsed) emptyList()
        else groups.filterKeys { it !in state.collapsed }.values.flatten()
        val transferable = chosen.filter { it.file.isTransferable() }
        SelectionBar(
            count = chosen.size,
            onClose = viewModel::clearSelection,
            onSelectAll = { viewModel.select(listed) },
            onDownload = {
                viewModel.pendingDownloads = transferable
                saveAll.launch(null)
            }.takeIf { transferable.isNotEmpty() },
            onCopy = { prompt = Prompt.CopyMany(transferable) }
                .takeIf { transferable.isNotEmpty() && state.accounts.size > 1 },
            onTrash = { prompt = Prompt.TrashMany(chosen) },
        )
    }

    val list = rememberLazyListState()
    val drag = remember { DragState() }
    // Only inside a folder can files be put into other folders.
    val draggable = state.screen is Screen.Browse
    fun itemOf(key: String?) = state.items.firstOrNull { it.key == key }
    // Dragging something ticked takes everything ticked with it.
    fun carried(key: String?): List<Item> {
        val item = itemOf(key) ?: return emptyList()
        return if (item.key in state.selected) chosen else listOf(item)
    }
    fun tap(item: Item) {
        when {
            selecting -> viewModel.toggleSelected(item)
            item.file.isFolder -> viewModel.openFolder(item)
            else -> openInDrive(context, item)
        }
    }

    // The dashboard part being dragged, and how far it is from where it now sits.
    var held by remember { mutableStateOf<String?>(null) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val step = with(LocalDensity.current) { 60.dp.toPx() }
    // While one is dragged they all fold to their headings, so a move is a short one.
    fun open(section: String) = held == null && section !in state.collapsed
    fun lifted(card: String) = if (held != card) Modifier else {
        Modifier.zIndex(1f).graphicsLayer {
            translationY = pulled
            scaleX = 1.03f
            scaleY = 1.03f
            alpha = 0.85f
        }
    }
    val handle: @Composable (String) -> Unit = { card ->
        DragHandle(
            card,
            onStart = { held = card; pulled = 0f },
            onDrag = { amount ->
                pulled += amount
                val by = if (pulled > step / 2) 1 else if (pulled < -step / 2) -1 else 0
                val at = state.cards.indexOf(card)
                if (by != 0 && at + by in state.cards.indices) {
                    viewModel.shiftCard(card, by)
                    pulled -= by * step
                }
            },
            onEnd = { held = null; pulled = 0f },
            onShift = { viewModel.shiftCard(card, it) },
        )
    }

    DragList(
        drag,
        list,
        label = { key -> carried(key).let { it.singleOrNull()?.file?.name ?: "${it.size} items" } },
        onLongPress = { key -> itemOf(key)?.let(viewModel::toggleSelected) },
        onDrop = { from, onto ->
            val folder = itemOf(onto)
            val moved = carried(from)
            if (folder != null && folder.file.isFolder && folder !in moved) viewModel.moveInto(moved, folder)
        },
    ) {
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 96.dp)) {
        if (recent && state.accounts.size > 1) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(selected = filter == null, onClick = { viewModel.clearSelection(); viewModel.dropKindAccount(); onFilter(null) }, label = { Text("All") })
                    }
                    items(state.accounts) { email ->
                        FilterChip(selected = filter == email, onClick = { viewModel.clearSelection(); viewModel.dropKindAccount(); onFilter(email) }, label = { Text(email) })
                    }
                }
            }
        }
        // Listed as a function so that the dashboard can place it among its cards.
        fun LazyListScope.fileList() {
        if (shown.isEmpty() && !state.loading && (!recent || held == null)) {
            item {
                val empty = if (state.accounts.isEmpty()) "Add a Google account to see your files here." else "No files"
                Text(empty, Modifier.padding(16.dp))
            }
        }
        if (state.screen is Screen.Browse && state.items.isNotEmpty()) {
            item {
                Text(
                    "Name",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        val listOpen = !recent || open("Recent files")
        groups.filterKeys { listOpen }.forEach { (group, files) ->
        val open = group !in state.collapsed
        if (group.isNotEmpty()) {
            item(key = group) {
                SectionHeader(group, MaterialTheme.typography.titleSmall, open) { viewModel.toggleSection(group) }
            }
        }
        items(if (open) files else emptyList(), key = { it.key }) { item ->
                val file = item.file
                val date = shortDate(file.modifiedTime)
                val details = listOfNotNull(
                    file.size?.takeUnless { file.isFolder }?.let(::formatBytes),
                    date?.let { "Modified $it" },
                    item.account.takeIf { state.screen !is Screen.Browse },
                ).joinToString(" · ")

                val ticked = item.key in state.selected
                val target = draggable && file.isFolder && drag.over == item.key && item !in carried(drag.held)
                ListItem(
                    headlineContent = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(details) },
                    leadingContent = {
                        if (ticked) {
                            Icon(Icons.Checked, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                        } else {
                            TypeIcon(file.mimeType)
                        }
                    },
                    trailingContent = if (selecting) null else {
                        {
                            IconButton(onClick = { sheet = item }) {
                                Icon(Icons.More, contentDescription = "Options for ${file.name}")
                            }
                        }
                    },
                    colors = if (ticked || target) {
                        ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    } else {
                        ListItemDefaults.colors()
                    },
                    modifier = if (draggable) {
                        Modifier
                            .dragRow(drag, item.key)
                            .semantics { onLongClick("Select") { viewModel.toggleSelected(item); true } }
                            .clickable { tap(item) }
                    } else {
                        Modifier.combinedClickable(
                            onLongClickLabel = "Select",
                            onLongClick = { viewModel.toggleSelected(item) },
                        ) { tap(item) }
                    },
                )
            }
        }
        if (state.nextPageToken != null) {
            item {
                TextButton(onClick = viewModel::loadMore, modifier = Modifier.padding(8.dp)) {
                    Text("Load more")
                }
            }
        }
        }
        if (!recent) {
            fileList()
        } else {
            val inScope = filter?.takeIf { it in state.accounts }?.let(::listOf) ?: state.accounts
            state.cards.forEach { card ->
                if (state.accounts.isEmpty()) return@forEach
                when (card) {
                    "Storage" -> {
                    item(key = "storage") {
                        Box(lifted("Storage")) {
                        StorageChart(
                            inScope,
                            state.quotas,
                            state.totals,
                            open("Storage"),
                            onToggle = { viewModel.toggleSection("Storage") },
                            onOpen = viewModel::openAccount,
                            picked = state.kind?.let { kind -> kindAccount?.let { kind to it } },
                            onPick = viewModel::filterByKind,
                            closed = { "breakdown:$it" in state.collapsed },
                            onToggleBreakdown = { viewModel.toggleSection("breakdown:$it") },
                            handle = { handle("Storage") },
                        )
                        }
                    }
                    }
                    "File types" -> {
                    item(key = "types") {
                        Box(lifted("File types")) {
                        val counted = inScope.mapNotNull { state.totals[it] }
                        val sum = counted.flatMap { it.entries }
                            .groupBy({ it.key }, { it.value })
                            .mapValues { (_, values) -> values.reduce(Totals::plus) }
                        FileTypeChart(
                            sum,
                            counted.size,
                            inScope.size,
                            open("File types"),
                            onToggle = { viewModel.toggleSection("File types") },
                            byAccount = inScope.mapNotNull { email -> state.totals[email]?.let { email to it } },
                            picked = state.kind,
                            pickedAccount = kindAccount,
                            onPick = viewModel::filterByKind,
                            closed = { "type:${it.name}" in state.collapsed },
                            onToggleAccounts = { viewModel.toggleSection("type:${it.name}") },
                            handle = { handle("File types") },
                        )
                        }
                    }
                    }
                    "Recent files" -> {
                    item(key = "recent-title") {
                        Box(lifted("Recent files")) {
                        SectionHeader(
                            listOfNotNull(state.kind?.label ?: "Recent files", kindAccount).joinToString(" · "),
                            MaterialTheme.typography.titleMedium,
                            open("Recent files"),
                            handle = { handle("Recent files") },
                        ) { viewModel.toggleSection("Recent files") }
                        }
                    }
                    if (state.kind != null && open("Recent files")) {
                        item(key = "clear-kind") {
                            TextButton(
                                onClick = { viewModel.filterByKind(null) },
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) { Text("Show all recent files") }
                        }
                    }
                    fileList()
                    }
                }
            }
            if (state.accounts.isEmpty()) fileList()
        }
    }
    }

    sheet?.let { item ->
        val file = item.file
        fun choose(action: () -> Unit) {
            sheet = null
            action()
        }
        ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                TypeIcon(file.mimeType)
                Text(
                    file.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
            HorizontalDivider()
            if (file.webViewLink != null) {
                SheetAction(Icons.Open, "Open in Drive") { choose { openInDrive(context, item) } }
            }
            if (file.isTransferable()) {
                SheetAction(Icons.Download, "Download") {
                    choose {
                        viewModel.pendingDownload = item
                        saveAs.launch(file.downloadName())
                    }
                }
                if (state.accounts.size > 1) {
                    SheetAction(Icons.Copy, "Copy to account") { choose { prompt = Prompt.CopyTo(item) } }
                }
            }
            SheetAction(Icons.Rename, "Rename") { choose { prompt = Prompt.Rename(item) } }
            SheetAction(Icons.Trash, "Move to trash") { choose { prompt = Prompt.Trash(item) } }
            Spacer(Modifier.height(16.dp))
        }
    }

    when (val current = prompt) {
        is Prompt.Rename -> NameDialog("Rename", current.item.file.name, { prompt = null }) {
            prompt = null
            viewModel.rename(current.item, it)
        }
        is Prompt.Trash -> ConfirmDialog(
            title = "Move to trash?",
            text = "${current.item.file.name} can be restored from Drive's trash for 30 days.",
            confirm = "Move to trash",
            onDismiss = { prompt = null },
        ) {
            prompt = null
            viewModel.trash(current.item)
        }
        is Prompt.CopyTo -> AlertDialog(
            onDismissRequest = { prompt = null },
            title = { Text("Copy to") },
            text = {
                Column {
                    state.accounts.filter { it != current.item.account }.forEach { email ->
                        TextButton(onClick = {
                            prompt = null
                            viewModel.copyTo(current.item, email)
                        }) { Text(email) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { prompt = null }) { Text("Cancel") } },
        )
        is Prompt.TrashMany -> ConfirmDialog(
            title = "Move to trash?",
            text = (if (current.items.size == 1) "1 item" else "${current.items.size} items") +
                " can be restored from Drive's trash for 30 days." +
                if (current.items.any { it.file.isFolder }) " Folders go with everything in them." else "",
            confirm = "Move to trash",
            onDismiss = { prompt = null },
        ) {
            prompt = null
            viewModel.trashAll(current.items)
        }
        is Prompt.CopyMany -> AlertDialog(
            onDismissRequest = { prompt = null },
            title = { Text("Copy to") },
            text = {
                Column {
                    state.accounts.forEach { email ->
                        // Files already in that account are left out.
                        val others = current.items.filter { it.account != email }
                        if (others.isNotEmpty()) {
                            TextButton(onClick = {
                                prompt = null
                                viewModel.copyAll(others, email)
                            }) { Text("$email (${others.size})") }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { prompt = null }) { Text("Cancel") } },
        )
        null -> Unit
    }
}

/** Takes the header's place while items are ticked. An action that doesn't apply is null and hidden. */
@Composable
private fun SelectionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onDownload: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onTrash: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Close, contentDescription = "Clear selection") }
        Text(
            "$count selected",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        IconButton(onClick = onSelectAll) { Icon(Icons.SelectAll, contentDescription = "Select all") }
        onDownload?.let { IconButton(onClick = it) { Icon(Icons.Download, contentDescription = "Download") } }
        onCopy?.let { IconButton(onClick = it) { Icon(Icons.Copy, contentDescription = "Copy to account") } }
        IconButton(onClick = onTrash) { Icon(Icons.Trash, contentDescription = "Move to trash") }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
        },
        confirmButton = {
            TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
