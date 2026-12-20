package org.calamares.miga.ui.sync

import org.calamares.miga.data.sync.PERSON_NAME_MAX

import org.calamares.miga.data.sync.deviceModel

import org.calamares.miga.data.sync.ServerIdentityPrefs

import org.calamares.miga.data.sync.DEVICE_NAME_MAX
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import org.calamares.miga.ui.components.SecretField
import org.calamares.miga.ui.components.ButtonContent
import androidx.compose.material3.Button
import org.calamares.miga.ui.components.EmptyState
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.sync.ServerUrlSecurity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import android.text.format.Formatter
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.model.SyncConnection
import org.calamares.miga.data.share.SyncInvite
import org.calamares.miga.data.share.SyncInviteCodec
import org.calamares.miga.ui.shoppinglist.renderQrBitmap
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncConnectionsScreen(viewModel: SyncConnectionsViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val connections by viewModel.connections.collectAsStateWithLifecycle()
    val syncingConnectionIds by viewModel.syncingConnectionIds.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var connectionToRemove by remember { mutableStateOf<SyncConnection?>(null) }
    var pendingInvite by remember { mutableStateOf<SyncInvite?>(null) }
    var inviteFrom by remember { mutableStateOf<SyncConnection?>(null) }
    val ownName by viewModel.ownName.collectAsStateWithLifecycle()
    val deviceName by viewModel.deviceName.collectAsStateWithLifecycle()
    val identityVersion by viewModel.identityVersion.collectAsStateWithLifecycle()
    val inviteState by viewModel.inviteState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val serverBooks by viewModel.serverBooks.collectAsStateWithLifecycle()
    val onlineOffers by viewModel.onlineOffers.collectAsStateWithLifecycle()
    // After every sync (the connection changes) the offers to keep books online are read again.
    LaunchedEffect(connections, serverBooks) { if (serverBooks == null) viewModel.loadOnlineOffers(context, connections) }
    serverBooks?.let { (connectionId, firstTime) ->
        val booksViewModel = viewModel(key = "server-books-$connectionId-$firstTime") {
            ServerBooksViewModel(viewModel.repository, connectionId, firstTime, context)
        }
        ServerBooksScreen(booksViewModel, onBack = viewModel::closeServerBooks)
        return
    }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents != null) {
            val invite = SyncInviteCodec.decode(contents)
            if (invite == null) {
                viewModel.postMessage(L10n.str(R.string.qr_code_isnt_miga_invitation))
            } else {
                pendingInvite = invite
            }
        }
    }

    AdaptiveScaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(L10n.str(R.string.sync_server)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) } },
                actions = {
                    IconButton(onClick = {
                        scanLauncher.launch(
                            ScanOptions().apply {
                                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                setPrompt(L10n.str(R.string.point_miga_invitation_qr_code))
                                setBeepEnabled(false)
                                setOrientationLocked(false)
                            }
                        )
                    }) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = L10n.str(R.string.add_connection_qr))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.resetTestState(); showAddDialog = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(L10n.str(R.string.add_connection)) }
            )
        }
    ) { padding ->
        if (connections.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Sync,
                title = L10n.str(R.string.no_connections_title),
                body = L10n.str(R.string.no_connections_body),
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                Button(onClick = { viewModel.resetTestState(); showAddDialog = true }) { ButtonContent(Icons.Filled.Add, L10n.str(R.string.add_connection)) }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), modifier = Modifier.padding(padding)) {
                items(connections, key = { it.id }) { connection ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(connection.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${connection.serverUrl} · ${connection.namespaceId}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            // Who this phone is there (miga-server 1.12.0): "Connected as Ana · Pixel 8".
                            val identity = remember(connection, identityVersion) {
                                if (!ServerIdentityPrefs.supported(context, connection.id)) null
                                else ServerIdentityPrefs.personName(context, connection.id)
                                    ?.let { L10n.str(R.string.connected_as_x_y, it, deviceModel) }
                                    ?: L10n.str(R.string.connected_from_x, deviceModel)
                            }
                            identity?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Text(
                                text = connection.lastSyncError?.let { "Error: $it" }
                                    ?: if (connection.lastSyncedAt == null) L10n.str(R.string.not_synced_yet) else L10n.str(R.string.synced),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (connection.lastSyncError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                TextButton(onClick = { viewModel.openServerBooks(connection.id) }, contentPadding = PaddingValues(0.dp)) {
                                    Icon(Icons.AutoMirrored.Filled.LibraryBooks, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(L10n.str(R.string.server_books), modifier = Modifier.padding(start = 6.dp))
                                }
                                TextButton(onClick = { viewModel.editDeviceName(connection) }, contentPadding = PaddingValues(0.dp)) {
                                    Icon(Icons.Filled.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(L10n.str(R.string.my_name), modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                            onlineOffers[connection.id]?.let { offer ->
                                val freed = Formatter.formatShortFileSize(context, offer.bytes)
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                ) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(L10n.str(R.string.online_offer_title), style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            L10n.str(R.string.online_offer_body, offer.names.joinToString(", "), freed),
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                            TextButton(onClick = { viewModel.acceptOnlineOffer(context, connection.id, freed) }) {
                                                Text(L10n.str(R.string.online_offer_accept))
                                            }
                                            TextButton(onClick = { viewModel.declineOnlineOffer(context, connection.id) }) {
                                                Text(L10n.str(R.string.not_now))
                                            }
                                        }
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    L10n.str(R.string.share_shopping_list),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = connection.syncShopping,
                                    onCheckedChange = { viewModel.setShoppingSync(connection.id, it) }
                                )
                            }
                        }
                        if (connection.id in syncingConnectionIds) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp).padding(end = 8.dp))
                        } else {
                            IconButton(onClick = { viewModel.syncNow(context, connection.id) }) {
                                Icon(Icons.Filled.Sync, contentDescription = L10n.str(R.string.sync_now))
                            }
                        }
                        IconButton(onClick = { inviteFrom = connection }) {
                            Icon(Icons.Filled.QrCode2, contentDescription = L10n.str(R.string.invite_another_app_qr_code))
                        }
                        IconButton(onClick = { connectionToRemove = connection }) {
                            Icon(Icons.Filled.Delete, contentDescription = L10n.str(R.string.remove_connection))
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    if (showAddDialog) {
        AddConnectionDialog(
            viewModel = viewModel,
            onDismiss = { showAddDialog = false },
            onSave = { label, serverUrl, namespaceId, accessToken ->
                viewModel.addConnection(label, serverUrl, namespaceId, accessToken)
                showAddDialog = false
            }
        )
    }

    pendingInvite?.let { invite ->
        JoinInviteDialog(
            invite = invite,
            ownName = ownName,
            onDismiss = { pendingInvite = null },
            onJoin = { label, memberName, syncShopping ->
                pendingInvite = null
                viewModel.joinFromInvite(context, invite, label, memberName, syncShopping)
            }
        )
    }

    inviteFrom?.let { connection ->
        InviteForDialog(
            onDismiss = { inviteFrom = null },
            onCreate = { forWhom ->
                inviteFrom = null
                viewModel.createInvite(connection, forWhom)
            }
        )
    }

    deviceName?.let { state ->
        DeviceNameDialog(
            state = state,
            ownName = ownName,
            onDismiss = { viewModel.dismissDeviceName() },
            onSave = { viewModel.saveDeviceName(context, it) }
        )
    }

    when (val state = inviteState) {
        InviteState.Idle -> Unit
        InviteState.Loading -> AlertDialog(
            onDismissRequest = { viewModel.dismissInvite() },
            title = { Text(L10n.str(R.string.invite)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text(L10n.str(R.string.creating_invitation), modifier = Modifier.padding(start = 12.dp))
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.dismissInvite() }) { Text(L10n.str(R.string.cancel)) } }
        )
        is InviteState.Error -> AlertDialog(
            onDismissRequest = { viewModel.dismissInvite() },
            title = { Text(L10n.str(R.string.couldnt_create_invitation)) },
            text = { Text(state.reason, color = MaterialTheme.colorScheme.error) },
            confirmButton = { TextButton(onClick = { viewModel.dismissInvite() }) { Text(L10n.str(R.string.close)) } }
        )
        is InviteState.Ready -> {
            val qrBitmap = remember(state.payload) { renderQrBitmap(state.payload, INVITE_QR_SIZE_PX) }
            AlertDialog(
                onDismissRequest = { viewModel.dismissInvite() },
                title = { Text(L10n.str(R.string.invite_x, state.label)) },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = L10n.str(R.string.invitation_qr_code),
                                modifier = Modifier.size(260.dp)
                            )
                        }
                        Text(
                            L10n.str(R.string.other_phone_settings_sync_manage),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                },
                confirmButton = { TextButton(onClick = { viewModel.dismissInvite() }) { Text(L10n.str(R.string.close)) } }
            )
        }
    }

    connectionToRemove?.let { connection ->
        AlertDialog(
            onDismissRequest = { connectionToRemove = null },
            title = { Text(L10n.str(R.string.remove_quoted_x, connection.label)) },
            text = {
                Text(
                    L10n.str(R.string.books_synced_become_local_nothing)
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.removeConnection(connection.id); connectionToRemove = null }) {
                    Text(L10n.str(R.string.remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { connectionToRemove = null }) { Text(L10n.str(R.string.cancel)) } }
        )
    }
}

private const val INVITE_QR_SIZE_PX = 720

/** Before creating an invitation: who it is for, the name the server shows until that phone names itself. */
@Composable
private fun InviteForDialog(onDismiss: () -> Unit, onCreate: (forWhom: String) -> Unit) {
    var forWhom by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.str(R.string.who_is_invitation_for)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    L10n.str(R.string.who_is_invitation_for_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = forWhom,
                    onValueChange = { forWhom = it.take(DEVICE_NAME_MAX) },
                    label = { Text(L10n.str(R.string.name)) },
                    placeholder = { Text(L10n.str(R.string.member_name_example)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(forWhom.trim()) }) { Text(L10n.str(R.string.create_invitation)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.str(R.string.cancel)) } }
    )
}

/** This device's name on a server, as the other members and the web admin see it. */
@Composable
private fun DeviceNameDialog(state: DeviceNameState, ownName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember(state.connection.id) { mutableStateOf<String?>(null) }
    val shown = name ?: state.current?.takeIf { it.isNotBlank() } ?: if (state.current != null) ownName else ""
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.str(R.string.my_name_on_x, state.connection.label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    L10n.str(
                        when {
                            state.unsupported -> R.string.server_cant_store_names
                            state.person -> R.string.your_name_explanation
                            else -> R.string.my_name_explanation
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.unsupported) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.current == null) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                } else if (!state.unsupported) {
                    OutlinedTextField(
                        value = shown,
                        onValueChange = { name = it.take(if (state.person) PERSON_NAME_MAX else DEVICE_NAME_MAX) },
                        label = { Text(L10n.str(R.string.your_name)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (state.unsupported) {
                TextButton(onClick = onDismiss) { Text(L10n.str(R.string.close)) }
            } else {
                TextButton(onClick = { onSave(shown) }, enabled = state.current != null && shown.isNotBlank()) { Text(L10n.str(R.string.save)) }
            }
        },
        dismissButton = if (state.unsupported) null else ({ TextButton(onClick = onDismiss) { Text(L10n.str(R.string.cancel)) } })
    )
}

@Composable
private fun JoinInviteDialog(
    invite: SyncInvite,
    ownName: String,
    onDismiss: () -> Unit,
    onJoin: (label: String, memberName: String, syncShopping: Boolean) -> Unit
) {
    var label by remember { mutableStateOf(invite.label.ifBlank { invite.namespaceId }) }
    var memberName by remember { mutableStateOf<String?>(null) }
    val shownName = memberName ?: ownName
    var syncShopping by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.str(R.string.join_namespace)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${invite.serverUrl} · ${invite.namespaceId}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (ServerUrlSecurity.isInsecurePublic(invite.serverUrl)) {
                    Text(ServerUrlSecurity.INSECURE_WARNING, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    value = shownName,
                    onValueChange = { memberName = it.take(DEVICE_NAME_MAX) },
                    label = { Text(L10n.str(R.string.your_name)) },
                    supportingText = { Text(L10n.str(R.string.your_name_explanation)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(L10n.str(R.string.connection_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = syncShopping, onCheckedChange = { syncShopping = it })
                    Text(L10n.str(R.string.also_share_shopping_list), modifier = Modifier.padding(start = 4.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onJoin(label.trim(), shownName.trim(), syncShopping) }, enabled = shownName.isNotBlank()) {
                Text(L10n.str(R.string.join))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.str(R.string.cancel)) } }
    )
}

@Composable
private fun AddConnectionDialog(
    viewModel: SyncConnectionsViewModel,
    onDismiss: () -> Unit,
    onSave: (label: String, serverUrl: String, namespaceId: String, accessToken: String) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var namespaceId by remember { mutableStateOf("") }
    var accessToken by remember { mutableStateOf("") }
    val testState by viewModel.testState.collectAsStateWithLifecycle()
    val canSave = label.isNotBlank() && serverUrl.isNotBlank() && namespaceId.isNotBlank() && accessToken.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.str(R.string.add_connection)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(L10n.str(R.string.name)) },
                    placeholder = { Text(L10n.str(R.string.e_g_home)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text(L10n.str(R.string.server_url)) },
                    placeholder = { Text("http://192.168.1.10:8080") },
                    singleLine = true,
                    isError = ServerUrlSecurity.isInsecurePublic(serverUrl),
                    supportingText = if (ServerUrlSecurity.isInsecurePublic(serverUrl)) {
                        { Text(ServerUrlSecurity.INSECURE_WARNING) }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = namespaceId,
                    onValueChange = { namespaceId = it },
                    label = { Text(L10n.str(R.string.namespace)) },
                    placeholder = { Text(L10n.str(R.string.namespace_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SecretField(value = accessToken, onValueChange = { accessToken = it }, label = L10n.str(R.string.access_token))
                OutlinedButton(
                    onClick = { viewModel.testConnection(serverUrl, namespaceId, accessToken) },
                    enabled = serverUrl.isNotBlank() && namespaceId.isNotBlank() && accessToken.isNotBlank() && testState != TestConnectionState.Testing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(L10n.str(R.string.test_connection))
                }
                when (val state = testState) {
                    TestConnectionState.Testing -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp))
                        Text(L10n.str(R.string.checking_connection), modifier = Modifier.padding(start = 8.dp))
                    }
                    TestConnectionState.Success -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(L10n.str(R.string.connection_ok), modifier = Modifier.padding(start = 8.dp))
                    }
                    is TestConnectionState.Error -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(state.reason, modifier = Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.error)
                    }
                    TestConnectionState.Idle -> Unit
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(label, serverUrl, namespaceId, accessToken) }, enabled = canSave) { Text(L10n.str(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.str(R.string.cancel)) } }
    )
}
