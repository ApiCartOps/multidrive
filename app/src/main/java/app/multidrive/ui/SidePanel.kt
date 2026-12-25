package app.multidrive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.multidrive.drive.formatBytes

internal const val PANEL_MIN = 220
internal const val PANEL_MAX = 420

/** Where the app's sections and the accounts are reached from. */
@Composable
internal fun SidePanel(
    state: UiState,
    onDashboard: () -> Unit,
    onPhone: () -> Unit,
    onSecurity: () -> Unit,
    onAccounts: () -> Unit,
    onAccount: (String) -> Unit,
    onAddAccount: () -> Unit,
) {
    val screen = state.screen
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text("MultiDrive", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
        Entry(Icons.Recent, "Dashboard", screen == Screen.Recent, onDashboard)
        Entry(Icons.Phone, "Phone", screen == Screen.Phone, onPhone)
        Entry(Icons.Lock, "Security", screen == Screen.Security, onSecurity)
        HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 12.dp))
        Entry(Icons.Accounts, "Accounts", screen == Screen.Accounts, onAccounts)
        state.accounts.forEach { email ->
            val quota = state.quotas[email]
            val limit = quota?.limit
            val open = screen is Screen.Browse && screen.account == email
            NavigationDrawerItem(
                selected = open,
                onClick = { onAccount(email) },
                icon = {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(32.dp).background(avatarColor(email), CircleShape),
                    ) {
                        Text(email.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleSmall)
                    }
                },
                label = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        Text(email, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (limit != null && limit > 0) StorageBar(quota.used.toFloat() / limit, 4.dp)
                        if (quota != null) {
                            Text(
                                if (limit == null) "${formatBytes(quota.used)} used"
                                else "${formatBytes(quota.used)} of ${formatBytes(limit)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                },
                // Taller than a plain entry, for the storage line.
                modifier = Modifier.height(72.dp),
            )
        }
        Entry(Icons.Add, "Add account", false, onAddAccount)
    }
}

@Composable
private fun Entry(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) = NavigationDrawerItem(
    selected = selected,
    onClick = onClick,
    icon = { Icon(icon, contentDescription = null) },
    label = { Text(label) },
    colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
)

/** The line between a docked panel and the content; dragging it changes the panel's width. */
@Composable
internal fun PanelDivider(width: Int, onResize: (Int) -> Unit, onDone: () -> Unit) {
    val density = LocalDensity.current
    val current by rememberUpdatedState(width)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxHeight()
            .width(24.dp)
            .pointerInput(Unit) {
                // Kept in pixels and unclamped, so the edge stays under the finger.
                var dragged = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragged = with(density) { current.dp.toPx() } },
                    onDragEnd = onDone,
                    onDragCancel = onDone,
                ) { change, amount ->
                    change.consume()
                    dragged += amount
                    onResize(with(density) { dragged.toDp() }.value.toInt())
                }
            }
            .semantics {
                contentDescription = "Resize side panel"
                customActions = listOf(
                    CustomAccessibilityAction("Wider") { onResize(current + 40); onDone(); true },
                    CustomAccessibilityAction("Narrower") { onResize(current - 40); onDone(); true },
                )
            },
    ) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        Box(Modifier.width(6.dp).height(48.dp).background(MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp)))
    }
}
