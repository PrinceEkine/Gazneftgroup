package com.gazneftgroup.mail.ui.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Attachment
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Drafts
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Outbox
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.gazneftgroup.mail.domain.model.EmailAccount
import com.gazneftgroup.mail.domain.model.EmailMessage
import com.gazneftgroup.mail.domain.model.MailFolder
import com.gazneftgroup.mail.domain.model.QueuedEmail
import com.gazneftgroup.mail.ui.components.EmptyState
import com.gazneftgroup.mail.ui.components.SenderAvatar
import com.gazneftgroup.mail.ui.components.ShimmerInboxRow
import com.gazneftgroup.mail.ui.theme.BrandColors
import com.gazneftgroup.mail.ui.util.MailFormat
import kotlinx.coroutines.launch

/** Gmail-style mail screen: drawer folders, account switcher, avatar list with snippets. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    onOpenMessage: (String) -> Unit,
    onCompose: (accountId: String) -> Unit,
    onManageAccounts: () -> Unit,
    onAddAccount: () -> Unit,
    onSettings: () -> Unit,
    onHelp: () -> Unit,
    onSignOut: () -> Unit,
    viewModel: InboxViewModel = hiltViewModel(),
) {
    val accounts by viewModel.accounts.collectAsState()
    val selection by viewModel.selection.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val messages = viewModel.messages.collectAsLazyPagingItems()
    val moreFolders by viewModel.moreFolders.collectAsState()
    val outbox by viewModel.outbox.collectAsState()
    val outboxCount by viewModel.outboxCount.collectAsState()
    val inboxUnread by viewModel.inboxUnread.collectAsState()
    val snoozedCount by viewModel.snoozedCount.collectAsState()
    val (selectedAccountId, selectedFolder) = selection
    val selectedAccount = accounts.firstOrNull { it.id == selectedAccountId }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val closeDrawer = { scope.launch { drawerState.close() } }

    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var menuOpen by remember { mutableStateOf(false) }
    var accountMenuOpen by remember { mutableStateOf(false) }

    val isRefreshing = messages.loadState.refresh is LoadState.Loading && messages.itemCount > 0
    val isOutbox = selectedFolder is MailFolder.Outbox

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    item {
                        Text(
                            text = "GNmail",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                brush = Brush.horizontalGradient(
                                    listOf(BrandColors.Blue, BrandColors.Cyan)
                                ),
                                fontWeight = FontWeight.Bold,
                            ),
                            modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 12.dp),
                        )
                    }
                    items(MailFolder.main, key = { "main:${it.wireName}" }) { folder ->
                        val badge = when (folder) {
                            is MailFolder.Inbox -> inboxUnread
                            is MailFolder.Outbox -> outboxCount
                            is MailFolder.Snoozed -> snoozedCount
                            else -> 0
                        }
                        GmailDrawerItem(
                            label = folder.label,
                            icon = folderIcon(folder),
                            selected = folder == selectedFolder,
                            badge = when {
                                badge <= 0 -> null
                                folder is MailFolder.Inbox -> "$badge new"
                                badge > 99 -> "99+"
                                else -> badge.toString()
                            },
                            onClick = {
                                viewModel.selectFolder(folder)
                                closeDrawer()
                            },
                        )
                    }
                    item { DrawerSectionHeader("All labels") }
                    items(moreFolders, key = { "more:${it.wireName}" }) { folder ->
                        GmailDrawerItem(
                            label = folder.label,
                            icon = folderIcon(folder),
                            selected = folder == selectedFolder,
                            badge = null,
                            onClick = {
                                viewModel.selectFolder(folder)
                                closeDrawer()
                            },
                        )
                    }
                    item { DrawerSectionHeader("Accounts (${accounts.size}/20)") }
                    items(accounts, key = { "account:${it.id}" }) { account ->
                        GmailDrawerItem(
                            label = account.label.ifBlank { account.email },
                            colorDot = parseAccountColor(account.color),
                            selected = account.id == selectedAccountId,
                            badge = null,
                            onClick = {
                                viewModel.selectAccount(account.id)
                                closeDrawer()
                            },
                        )
                    }
                    item {
                        GmailDrawerItem(
                            label = "Manage accounts",
                            icon = Icons.Outlined.MailOutline,
                            selected = false,
                            badge = null,
                            onClick = {
                                closeDrawer()
                                onManageAccounts()
                            },
                        )
                    }
                    item {
                        GmailDrawerItem(
                            label = "Add account",
                            icon = Icons.Outlined.Add,
                            selected = false,
                            badge = "New",
                            onClick = {
                                closeDrawer()
                                onAddAccount()
                            },
                        )
                    }
                    item {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                    item {
                        GmailDrawerItem(
                            label = "Settings",
                            icon = Icons.Outlined.Settings,
                            selected = false,
                            badge = null,
                            onClick = {
                                closeDrawer()
                                onSettings()
                            },
                        )
                    }
                    item {
                        GmailDrawerItem(
                            label = "Help & feedback",
                            icon = Icons.AutoMirrored.Outlined.HelpOutline,
                            selected = false,
                            badge = null,
                            onClick = {
                                closeDrawer()
                                onHelp()
                            },
                        )
                    }
                }
            }
        },
    ) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                    TopAppBar(
                        title = {
                            Column(
                                modifier = Modifier
                                    .clickable(enabled = accounts.size > 1) { accountMenuOpen = true }
                                    .padding(end = 8.dp),
                            ) {
                                Text(
                                    text = selectedFolder.label,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (selectedAccount != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = selectedAccount.email,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (accounts.size > 1) {
                                            Icon(
                                                Icons.Outlined.ExpandMore,
                                                contentDescription = "Switch mailbox",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                                AccountMenu(
                                    expanded = accountMenuOpen,
                                    accounts = accounts,
                                    selectedId = selectedAccountId,
                                    onDismiss = { accountMenuOpen = false },
                                    onSelect = {
                                        accountMenuOpen = false
                                        viewModel.selectAccount(it)
                                    },
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Outlined.Menu, contentDescription = "Folders")
                            }
                        },
                        actions = {
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Refresh") },
                                        onClick = {
                                            menuOpen = false
                                            messages.refresh()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Sign out") },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
                                        },
                                        onClick = {
                                            menuOpen = false
                                            onSignOut()
                                        },
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            scrolledContainerColor = MaterialTheme.colorScheme.surface,
                        ),
                        scrollBehavior = scrollBehavior,
                    )
                    if (!isOutbox && accounts.isNotEmpty()) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = viewModel::setSearchQuery,
                            placeholder = { Text("Search messages…") },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "Clear search",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            textStyle = MaterialTheme.typography.bodyMedium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            },
            floatingActionButton = {
                selectedAccountId?.let { accountId ->
                    ExtendedFloatingActionButton(
                        onClick = { onCompose(accountId) },
                        expanded = fabExpanded,
                        icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        text = { Text("Compose") },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            },
        ) { padding ->
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                if (accounts.isEmpty()) {
                    EmptyState(
                        icon = Icons.Outlined.MailOutline,
                        title = "No mailbox linked",
                        body = "Link your Gmail, Outlook, Yahoo, iCloud or any IMAP mailbox to start reading mail.",
                        action = {
                            OutlinedButton(onClick = onAddAccount) { Text("Add account") }
                        },
                    )
                    return@Box
                }

                if (isOutbox) {
                    OutboxContent(
                        queued = outbox,
                        onRetry = viewModel::retryQueued,
                        onDelete = viewModel::deleteQueued,
                    )
                    return@Box
                }

                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { messages.refresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 104.dp),
                    ) {
                        items(
                            count = messages.itemCount,
                            key = messages.itemKey { it.id },
                        ) { index ->
                            messages[index]?.let { message ->
                                // animateItem glides rows when the list reorders
                                // (new mail, read-state changes) instead of jumping.
                                Column(modifier = Modifier.animateItem()) {
                                    MessageRow(
                                        message = message,
                                        accountColor = if (accounts.size > 1) selectedAccount?.let { parseAccountColor(it.color) } else null,
                                        onClick = {
                                            viewModel.markRead(message)
                                            onOpenMessage(message.id)
                                        },
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }

                        val refresh = messages.loadState.refresh
                        val append = messages.loadState.append
                        when {
                            refresh is LoadState.Loading && messages.itemCount == 0 ->
                                items(8) { ShimmerInboxRow() }

                            refresh is LoadState.Error && messages.itemCount == 0 -> item {
                                EmptyState(
                                    icon = Icons.Outlined.CloudOff,
                                    title = "Can't reach the mail server",
                                    body = "Check your connection and try again.",
                                    action = {
                                        OutlinedButton(onClick = { messages.retry() }) { Text("Retry") }
                                    },
                                )
                            }

                            refresh is LoadState.NotLoading && messages.itemCount == 0 &&
                                append.endOfPaginationReached -> item {
                                if (searchQuery.isNotBlank()) {
                                    EmptyState(
                                        icon = Icons.Outlined.Search,
                                        title = "No matches",
                                        body = "Nothing in ${selectedFolder.label} matches “$searchQuery”.",
                                    )
                                } else if (selectedFolder is MailFolder.Snoozed) {
                                    EmptyState(
                                        icon = Icons.Outlined.Schedule,
                                        title = "Nothing snoozed",
                                        body = "Snoozed mail waits here until its time comes.",
                                    )
                                } else if (selectedFolder is MailFolder.Inbox) {
                                    EmptyState(
                                        icon = Icons.Outlined.Inbox,
                                        title = "Inbox zero",
                                        body = "Nothing left to do. Enjoy the calm.",
                                    )
                                } else {
                                    EmptyState(
                                        icon = Icons.Outlined.Inbox,
                                        title = "No messages",
                                        body = "New mail will appear here.",
                                    )
                                }
                            }

                            append is LoadState.Loading -> item { LoadingRow() }

                            append is LoadState.Error -> item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    OutlinedButton(onClick = { messages.retry() }) { Text("Load more") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun folderIcon(folder: MailFolder): ImageVector = when (folder) {
    is MailFolder.Inbox -> Icons.Outlined.Inbox
    is MailFolder.Outbox -> Icons.Outlined.Outbox
    is MailFolder.Sent -> Icons.AutoMirrored.Outlined.Send
    is MailFolder.Drafts -> Icons.Outlined.Drafts
    is MailFolder.Snoozed -> Icons.Outlined.Schedule
    is MailFolder.Trash -> Icons.Outlined.Delete
    is MailFolder.Spam -> Icons.Outlined.Report
    is MailFolder.Custom -> Icons.Outlined.Folder
}

@Composable
private fun DrawerSectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp),
    )
}

/** One drawer row: pill background when selected, icon or colour dot, count pill. */
@Composable
private fun GmailDrawerItem(
    label: String,
    icon: ImageVector? = null,
    colorDot: Color? = null,
    selected: Boolean,
    badge: String?,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val selectedBrush = Brush.horizontalGradient(
        listOf(primary.copy(alpha = 0.20f), MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f))
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(24.dp))
            .then(if (selected) Modifier.background(selectedBrush) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            icon != null -> Icon(
                icon,
                contentDescription = null,
                tint = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            colorDot != null -> Box(
                modifier = Modifier.size(22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.size(12.dp).background(colorDot, CircleShape))
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = primary,
                modifier = Modifier
                    .background(primary.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/** Queued unsent mail with per-row retry and delete. Deletion is confirmed. */
@Composable
private fun OutboxContent(
    queued: List<QueuedEmail>,
    onRetry: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<QueuedEmail?>(null) }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete queued message?") },
            text = { Text("This message has not been sent. It cannot be recovered.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(entry.id)
                        pendingDelete = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Keep") }
            },
        )
    }

    if (queued.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.Outbox,
            title = "Outbox is empty",
            body = "Messages that fail to send wait here until they go out.",
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp),
    ) {
        items(queued, key = { it.id }) { entry ->
            QueuedRow(
                entry = entry,
                onRetry = { onRetry(entry.id) },
                onDelete = { pendingDelete = entry },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun QueuedRow(
    entry: QueuedEmail,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.to.ifBlank { "(no recipients)" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = MailFormat.listDate(entry.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = muted,
            )
        }
        Text(
            text = entry.subject.ifBlank { "(no subject)" },
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp),
        )
        Text(
            text = entry.lastError ?: "Waiting to send…",
            style = MaterialTheme.typography.bodySmall,
            color = if (entry.lastError != null) MaterialTheme.colorScheme.error else muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp),
        )
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            TextButton(onClick = onDelete) { Text("Delete") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onRetry) { Text("Send now") }
        }
    }
}

@Composable
private fun AccountMenu(
    expanded: Boolean,
    accounts: List<EmailAccount>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        accounts.forEach { account ->
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            account.label.ifBlank { account.email },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (account.id == selectedId) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (account.label.isNotBlank() && account.label != account.email) {
                            Text(
                                account.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(parseAccountColor(account.color), CircleShape),
                    )
                },
                onClick = { onSelect(account.id) },
            )
        }
    }
}

@Composable
private fun MessageRow(message: EmailMessage, accountColor: Color?, onClick: () -> Unit) {
    val unread = !message.isRead
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val blue = MaterialTheme.colorScheme.primary
    // web: `!isRead && "bg-blue-50/50 dark:bg-slate-800/20"`
    val rowBg = if (unread) blue.copy(alpha = 0.05f) else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            SenderAvatar(from = message.from, size = 44.dp)
            if (unread) {
                // Unread badge pinned to the avatar: the text column never
                // shifts when read state changes, unlike an in-flow dot.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(12.dp)
                        .background(blue, CircleShape)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = MailFormat.displayName(message.from),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium,
                    color = if (unread) ink else muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = MailFormat.listDate(message.date),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    color = if (unread) blue else muted,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                Text(
                    text = message.subject.ifBlank { "(no subject)" },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (unread) ink else muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (message.hasAttachments) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Outlined.Attachment, contentDescription = "Has attachments", tint = muted, modifier = Modifier.size(12.dp))
                }
                if (accountColor != null) {
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.size(6.dp).background(accountColor, CircleShape))
                }
            }
            if (message.snippet.isNotBlank()) {
                Text(
                    text = message.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            if (message.snoozedUntil > System.currentTimeMillis()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    Icon(
                        Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = blue,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Snoozed until ${MailFormat.listDate(message.snoozedUntil)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = blue,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingRow() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun parseAccountColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex.trim()))
}.getOrDefault(BrandColors.Sky)
