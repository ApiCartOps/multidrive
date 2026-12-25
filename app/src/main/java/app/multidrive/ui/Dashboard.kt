package app.multidrive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.multidrive.drive.FileKind
import app.multidrive.drive.Quota
import app.multidrive.drive.Totals
import app.multidrive.drive.formatBytes

/** A heading that opens and closes what is under it. */
@Composable
internal fun SectionHeader(
    title: String,
    style: TextStyle,
    expanded: Boolean,
    handle: (@Composable () -> Unit)? = null,
    onToggle: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = if (expanded) "Collapse" else "Expand", onClick = onToggle)
            .heightIn(min = 48.dp)
            .padding(start = if (handle == null) 16.dp else 2.dp, end = 16.dp),
    ) {
        handle?.invoke()
        Text(title, style = style, modifier = Modifier.weight(1f))
        Icon(
            if (expanded) Icons.Minus else Icons.Add,
            contentDescription = if (expanded) "Expanded" else "Collapsed",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DashboardCard(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    handle: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        SectionHeader(title, MaterialTheme.typography.titleSmall, expanded, handle, onToggle)
        if (expanded) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content()
            }
        }
    }
}

/** For each account, how full it is, and then what the used space is made of. */
@Composable
internal fun StorageChart(
    accounts: List<String>,
    quotas: Map<String, Quota>,
    totals: Map<String, Map<FileKind, Totals>>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: (String) -> Unit,
    picked: Pair<FileKind, String>?,
    onPick: (FileKind, String) -> Unit,
    closed: (String) -> Boolean,
    onToggleBreakdown: (String) -> Unit,
    handle: @Composable () -> Unit,
) = DashboardCard("Storage", expanded, onToggle, handle) {
    accounts.forEach { email ->
        val quota = quotas[email]
        val limit = quota?.limit
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClickLabel = "Open Drive") { onOpen(email) }
                    .padding(vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        email,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (limit != null && limit > 0) StorageBar(quota.used.toFloat() / limit, 8.dp)
                Text(
                    when {
                        quota == null -> "Not loaded"
                        limit == null -> "${formatBytes(quota.used)} used"
                        else -> "${formatBytes(quota.used)} of ${formatBytes(limit)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            totals[email]?.let { breakdown ->
                val open = !closed(email)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = if (open) "Collapse" else "Expand") { onToggleBreakdown(email) }
                        .heightIn(min = 40.dp),
                ) {
                    Text("By file type", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Icon(
                        if (open) Icons.Minus else Icons.Add,
                        contentDescription = if (open) "Expanded" else "Collapsed",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (open) {
                    TypeBreakdown(breakdown, quota?.used, picked?.takeIf { it.second == email }?.first) { onPick(it, email) }
                }
            }
        }
    }
}

/**
 * The size of each file type in one account. Google's figure for used space also covers Gmail,
 * Photos and the trash, so what the files don't explain is shown as its own part.
 */
@Composable
private fun TypeBreakdown(
    totals: Map<FileKind, Totals>,
    used: Long?,
    picked: FileKind?,
    onPick: (FileKind) -> Unit,
) {
    val parts = FileKind.entries.mapNotNull { kind ->
        totals[kind]?.let { Triple<FileKind?, Long, Color>(kind, it.bytes, kindColor(kind)) }
    }.toMutableList()
    val rest = (used ?: 0) - parts.sumOf { it.second }
    // No kind: this part isn't files that could be listed.
    if (rest > 0) parts += Triple(null, rest, MaterialTheme.colorScheme.outline)
    val sized = parts.filter { it.second > 0 }
    if (sized.isNotEmpty()) SplitBar(sized.map { it.second to it.third })
    parts.forEach { (kind, bytes, color) ->
        val pick = if (kind == null) Modifier else {
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (kind == picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .selectable(selected = kind == picked) { onPick(kind) }
                .heightIn(min = 40.dp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = pick.padding(horizontal = 8.dp)) {
            Box(Modifier.size(8.dp).background(color, RoundedCornerShape(2.dp)))
            Text(
                kind?.label ?: "Gmail, Photos, trash and other",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            Text(formatBytes(bytes), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** A bar divided in proportion to the sizes. */
@Composable
private fun SplitBar(parts: List<Pair<Long, Color>>) {
    val total = parts.sumOf { it.first }.toFloat()
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)),
    ) {
        parts.forEach { (bytes, color) ->
            // A floor on the weight keeps very small parts visible.
            Box(Modifier.weight((bytes / total).coerceAtLeast(0.01f)).fillMaxHeight().background(color))
        }
    }
}

@Composable
private fun kindColor(kind: FileKind): Color {
    val dark = isSystemInDarkTheme()
    fun tone(light: Long, night: Long) = Color(if (dark) night else light)
    return when (kind) {
        FileKind.Documents -> tone(0xFF257DE0, 0xFF338CED)
        FileKind.Presentations -> tone(0xFFF47230, 0xFFE76624)
        FileKind.Spreadsheets -> tone(0xFF00B894, 0xFF00A888)
        FileKind.Images -> tone(0xFFF2A600, 0xFFD28E05)
        FileKind.Videos -> tone(0xFFEE7FAC, 0xFFE24D8B)
        FileKind.Pdfs -> tone(0xFF008A17, 0xFF0AAC23)
        FileKind.Other -> MaterialTheme.colorScheme.outlineVariant
    }
}

/** A bar split by the space each type takes, over a table that also gives the file counts. */
@Composable
internal fun FileTypeChart(
    totals: Map<FileKind, Totals>,
    counted: Int,
    accounts: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    byAccount: List<Pair<String, Map<FileKind, Totals>>>,
    picked: FileKind?,
    pickedAccount: String?,
    onPick: (FileKind, String?) -> Unit,
    closed: (FileKind) -> Boolean,
    onToggleAccounts: (FileKind) -> Unit,
    handle: @Composable () -> Unit,
) = DashboardCard("File types", expanded, onToggle, handle) {
        val present = FileKind.entries.mapNotNull { kind -> totals[kind]?.let { kind to it } }
        if (counted < accounts) {
            Text(
                "Counted $counted of $accounts accounts",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (present.isEmpty()) {
            if (counted == accounts) Text("No files", style = MaterialTheme.typography.bodyMedium)
            return@DashboardCard
        }
        val sized = present.filter { it.second.bytes > 0 }
        if (sized.isNotEmpty()) SplitBar(sized.map { it.second.bytes to kindColor(it.first) })
        present.forEach { (kind, value) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (kind == picked && pickedAccount == null) MaterialTheme.colorScheme.secondaryContainer
                        else Color.Transparent,
                    )
                    .selectable(selected = kind == picked && pickedAccount == null) { onPick(kind, null) }
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 8.dp),
            ) {
                Box(Modifier.size(10.dp).background(kindColor(kind), RoundedCornerShape(3.dp)))
                Text(
                    kind.label,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
                Text(
                    if (value.count == 1) "1 file" else "${value.count} files",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatBytes(value.bytes),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(80.dp),
                )
                // Its own target, so that opening the accounts doesn't also filter the list.
                if (byAccount.size > 1) {
                    IconButton(onClick = { onToggleAccounts(kind) }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            if (closed(kind)) Icons.Add else Icons.Minus,
                            contentDescription = (if (closed(kind)) "Show" else "Hide") + " accounts for ${kind.label}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            // With one account the line above already says it all.
            if (byAccount.size > 1 && !closed(kind)) {
                byAccount.forEach { (email, own) ->
                    own[kind]?.let { share ->
                        AccountShare(email, share, kind == picked && email == pickedAccount) { onPick(kind, email) }
                    }
                }
            }
        }
    }

/** One account's part of a file type. */
@Composable
private fun AccountShare(email: String, share: Totals, selected: Boolean, onPick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .selectable(selected = selected, onClick = onPick)
            .heightIn(min = 40.dp)
            .padding(start = 28.dp, end = 48.dp),
    ) {
        Text(
            email,
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            if (share.count == 1) "1 file" else "${share.count} files",
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            modifier = Modifier.padding(start = 8.dp),
        )
        Text(
            formatBytes(share.bytes),
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            textAlign = TextAlign.End,
            modifier = Modifier.width(80.dp),
        )
    }
}

/**
 * The grip on a dashboard card's heading. Dragging it calls [onShift] each time the finger has
 * travelled past a neighbouring heading; -1 is up.
 */
@Composable
internal fun DragHandle(card: String, onStart: () -> Unit, onDrag: (Float) -> Unit, onEnd: () -> Unit, onShift: (Int) -> Unit) {
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .pointerInput(card) {
                detectDragGestures(
                    onDragStart = { start() },
                    onDragEnd = { end() },
                    onDragCancel = { end() },
                ) { change, amount ->
                    change.consume()
                    drag(amount.y)
                }
            }
            .semantics {
                contentDescription = "Drag $card to reorder"
                customActions = listOf(
                    CustomAccessibilityAction("Move up") { onShift(-1); true },
                    CustomAccessibilityAction("Move down") { onShift(1); true },
                )
            },
    ) {
        Icon(Icons.Grip, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
