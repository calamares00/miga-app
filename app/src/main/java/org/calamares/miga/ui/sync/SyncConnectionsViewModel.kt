package org.calamares.miga.ui.sync

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import org.calamares.miga.data.sync.SyncDeviceResult
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.L10n
import org.calamares.miga.R
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.calamares.miga.data.model.SyncConnection
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.share.SyncInvite
import org.calamares.miga.data.share.SyncInviteCodec
import org.calamares.miga.data.sync.SyncClient
import org.calamares.miga.data.sync.SyncEngine
import org.calamares.miga.data.sync.BookCatalogResult
import org.calamares.miga.data.sync.SyncInvitationResult
import org.calamares.miga.data.sync.SyncPingResult
import org.calamares.miga.data.sync.SyncOutcome
import org.calamares.miga.data.sync.OnlineBookPrefs
import org.calamares.miga.data.sync.ServerIdentityPrefs
import org.calamares.miga.data.sync.SyncMeResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface TestConnectionState {
    data object Idle : TestConnectionState
    data object Testing : TestConnectionState
    data object Success : TestConnectionState
    data class Error(val reason: String) : TestConnectionState
}

sealed interface InviteState {
    data object Idle : InviteState
    data object Loading : InviteState
    /**
     * [payload] is the QR text (see SyncInviteCodec); [label] is the name of the inviting
     * connection.
     */
    data class Ready(val label: String, val payload: String) : InviteState
    data class Error(val reason: String) : InviteState
}

/**
 * Downloaded books of a connection that the server wants browsed online and nobody chose here
 * (see SyncEngine.refreshOnlineBooks): offered once to switch, freeing [bytes].
 */
data class OnlineOffer(val uids: Set<String>, val names: List<String>, val bytes: Long)

/**
 * Editing this device's name on a server: [current] is null until the server answers. With
 * [person] (miga-server 1.12.0) it is the name of the person the phone belongs to; before, the
 * name of the phone itself.
 */
data class DeviceNameState(val connection: SyncConnection, val current: String?, val unsupported: Boolean = false, val person: Boolean = false)

class SyncConnectionsViewModel(internal val repository: RecipeRepository, private val settings: SettingsRepository) : ViewModel() {

    private val syncEngine = SyncEngine(repository)

    val connections: StateFlow<List<SyncConnection>> = repository.sync.observeSyncConnections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _syncingConnectionIds = MutableStateFlow<Set<Long>>(emptySet())
    val syncingConnectionIds: StateFlow<Set<Long>> = _syncingConnectionIds

    /**
     * The result (success or error) is reflected on the connection itself through [connections]
     * (lastSyncedAt/lastSyncError); this only drives the progress indicator.
     */
    fun syncNow(context: Context, connectionId: Long) {
        viewModelScope.launch {
            _syncingConnectionIds.value = _syncingConnectionIds.value + connectionId
            repository.sync.resetSyncCursor(connectionId) // manual repair: download everything again to recover lost photos
            repository.sync.enqueueFullConnectionResync(connectionId)
            syncEngine.syncConnection(context, connectionId)
            _syncingConnectionIds.value = _syncingConnectionIds.value - connectionId
        }
    }

    private val _onlineOffers = MutableStateFlow<Map<Long, OnlineOffer>>(emptyMap())
    val onlineOffers: StateFlow<Map<Long, OnlineOffer>> = _onlineOffers

    /** Reads the pending offers to keep books online (after each sync, see [OnlineBookPrefs]). */
    fun loadOnlineOffers(context: Context, connections: List<SyncConnection>) {
        viewModelScope.launch {
            _onlineOffers.value = connections.mapNotNull { connection ->
                val uids = OnlineBookPrefs.offers(context, connection.id)
                if (uids.isEmpty()) return@mapNotNull null
                val local = repository.sync.syncedBooks(connection.id).filterKeys { it in uids }
                val books = local.values.mapNotNull { repository.books.getRecipeBookOnce(it) }.filter { !it.isOnline }
                if (books.isEmpty()) return@mapNotNull null
                connection.id to OnlineOffer(books.map { it.uid }.toSet(), books.map { it.name }, books.sumOf { repository.online.localBytes(it.id) })
            }.toMap()
        }
    }

    /** "Not now": the offer is not made again. */
    fun declineOnlineOffer(context: Context, connectionId: Long) {
        val offer = _onlineOffers.value[connectionId] ?: return
        OnlineBookPrefs.markOffered(context, connectionId, offer.uids)
        _onlineOffers.update { it - connectionId }
    }

    /**
     * Keeps the offered books on the server: pending changes are uploaded first, the server is
     * told this device stops following them, and their recipes and photos leave this phone.
     */
    fun acceptOnlineOffer(context: Context, connectionId: Long, freed: String) {
        val offer = _onlineOffers.value[connectionId] ?: return
        viewModelScope.launch {
            _syncingConnectionIds.value = _syncingConnectionIds.value + connectionId
            try {
                val pushed = syncEngine.syncConnection(context, connectionId)
                if (pushed is SyncOutcome.Error) {
                    _message.value = L10n.str(R.string.server_books_not_saved, pushed.reason)
                    return@launch
                }
                val connection = repository.sync.getSyncConnectionOnce(connectionId) ?: return@launch
                val catalog = when (val result = SyncClient.fetchBookCatalog(connection)) {
                    is BookCatalogResult.Success -> result.catalog
                    is BookCatalogResult.Error -> { _message.value = L10n.str(R.string.server_books_not_saved, result.reason); return@launch }
                    BookCatalogResult.Unsupported -> { _message.value = L10n.str(R.string.server_books_unsupported); return@launch }
                }
                val followed = catalog.books.filter { it.followed }.map { it.uid }.toSet() - offer.uids
                val selection = SyncClient.putBookSelection(connection, followed, catalog.followNewBooks)
                if (selection !is BookCatalogResult.Success) {
                    _message.value = L10n.str(R.string.server_books_not_saved, (selection as? BookCatalogResult.Error)?.reason.orEmpty())
                    return@launch
                }
                catalog.books.filter { it.uid in offer.uids }.forEach { syncEngine.addOnlineBook(context, connectionId, it) }
                OnlineBookPrefs.markOffered(context, connectionId, offer.uids)
                _onlineOffers.update { it - connectionId }
                _message.value = L10n.str(R.string.online_offer_done, freed)
            } finally {
                _syncingConnectionIds.value = _syncingConnectionIds.value - connectionId
            }
        }
    }

    /** The connection whose books are being chosen, and whether it is right after joining it. */
    private val _serverBooks = MutableStateFlow<Pair<Long, Boolean>?>(null)
    val serverBooks: StateFlow<Pair<Long, Boolean>?> = _serverBooks

    fun openServerBooks(connectionId: Long, firstTime: Boolean = false) {
        _serverBooks.value = connectionId to firstTime
    }

    fun closeServerBooks() {
        _serverBooks.value = null
    }

    /**
     * Right after joining a server that has books and lets each device choose (miga-server
     * 1.3.0): nothing is downloaded until the user picks the books. Returns true when the choice
     * is to be shown.
     */
    private suspend fun chooseBooksFirst(connectionId: Long): Boolean {
        val connection = repository.sync.getSyncConnectionOnce(connectionId) ?: return false
        val catalog = (SyncClient.fetchBookCatalog(connection) as? BookCatalogResult.Success)?.catalog ?: return false
        if (catalog.books.isEmpty() || catalog.selective) return false
        return SyncClient.putBookSelection(connection, emptyList(), followNewBooks = true) is BookCatalogResult.Success
    }

    private val _inviteState = MutableStateFlow<InviteState>(InviteState.Idle)
    val inviteState: StateFlow<InviteState> = _inviteState

    /** One-off message for a snackbar (result of joining by QR, etc.). */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun postMessage(text: String) {
        _message.value = text
    }

    fun consumeMessage() {
        _message.value = null
    }

    /** Name used to sign the shared shopping list: the first guess for this device's name on a server. */
    val ownName: StateFlow<String> = settings.observeShoppingAuthor()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    /**
     * Asks the server for a new namespace token for [forWhom] (the server shows it as the member's
     * name until that phone names itself) and gets it ready to show as a QR code.
     */
    fun createInvite(connection: SyncConnection, forWhom: String) {
        viewModelScope.launch {
            _inviteState.value = InviteState.Loading
            val label = forWhom.trim().ifBlank { L10n.str(R.string.invitation_x, LocalDate.now()) }
            _inviteState.value = when (val result = SyncClient.createInvitation(connection, label)) {
                is SyncInvitationResult.Success -> {
                    val invite = SyncInvite(connection.serverUrl, result.invitation.namespaceId, result.invitation.token, connection.label)
                    InviteState.Ready(connection.label, SyncInviteCodec.encode(invite))
                }
                is SyncInvitationResult.Error -> InviteState.Error(result.reason)
            }
        }
    }

    fun dismissInvite() {
        _inviteState.value = InviteState.Idle
    }

    /**
     * Turns shopping list sharing through [connectionId] on or off (at most one connection at a
     * time).
     */
    fun setShoppingSync(connectionId: Long, enabled: Boolean) {
        viewModelScope.launch {
            repository.shopping.setShoppingSyncConnection(if (enabled) connectionId else null)
        }
    }

    /**
     * Joins this device to a namespace from a scanned invite: tests the connection, saves it and
     * syncs (including the shared shopping list when [syncShopping]).
     */
    fun joinFromInvite(context: Context, invite: SyncInvite, label: String, memberName: String, syncShopping: Boolean) {
        viewModelScope.launch {
            val candidate = SyncConnection(
                id = 0L,
                label = label,
                serverUrl = invite.serverUrl.trim().trimEnd('/'),
                namespaceId = invite.namespaceId,
                accessToken = invite.token,
                lastSyncedRevision = 0,
                lastSyncedAt = null,
                lastSyncError = null
            )
            when (val ping = SyncClient.ping(candidate)) {
                is SyncPingResult.Error -> _message.value = L10n.str(R.string.couldnt_join_x, ping.reason)
                is SyncPingResult.Success -> {
                    val id = repository.sync.addSyncConnection(label.ifBlank { invite.namespaceId }, invite.serverUrl, invite.namespaceId, invite.token)
                    nameThisDevice(context, id, candidate, memberName)
                    if (syncShopping) repository.shopping.setShoppingSyncConnection(id)
                    val choose = chooseBooksFirst(id)
                    _syncingConnectionIds.value = _syncingConnectionIds.value + id
                    syncEngine.syncConnection(context, id)
                    _syncingConnectionIds.value = _syncingConnectionIds.value - id
                    _message.value = L10n.str(R.string.connection_x_added, label.ifBlank { invite.namespaceId })
                    if (choose) openServerBooks(id, firstTime = true)
                }
            }
        }
    }

    /**
     * Gives this device's token the member's name, so the others and the web admin know whose
     * phone it is, and keeps it as the shopping list signature if there was none. Servers before
     * 1.4.0 cannot store it: the invitation's name stays.
     */
    private suspend fun nameThisDevice(context: Context, connectionId: Long, connection: SyncConnection, memberName: String) {
        val name = memberName.trim()
        if (name.isEmpty()) return
        if (settings.observeShoppingAuthor().first().isBlank()) settings.setShoppingAuthor(name)
        SyncClient.setDeviceName(connection, name)
        // A server with people (miga-server 1.12.0) takes it as this person's name: not asked again.
        when (val me = SyncClient.setPersonName(connection, name)) {
            is SyncMeResult.Success -> {
                ServerIdentityPrefs.store(context, connectionId, me.me)
                ServerIdentityPrefs.markAsked(context, connectionId)
            }
            SyncMeResult.Unsupported -> ServerIdentityPrefs.store(context, connectionId, null)
            is SyncMeResult.Error -> Unit
        }
    }

    /** Goes up when this phone's name on a server changes, so "Connected as" is read again. */
    private val _identityVersion = MutableStateFlow(0)
    val identityVersion: StateFlow<Int> = _identityVersion

    private val _deviceName = MutableStateFlow<DeviceNameState?>(null)
    val deviceName: StateFlow<DeviceNameState?> = _deviceName

    /** Opens the "Your name on this server" dialog and asks the server for the current name. */
    fun editDeviceName(connection: SyncConnection) {
        _deviceName.value = DeviceNameState(connection, current = null)
        viewModelScope.launch {
            // Servers with people (1.12.0) name the person; older ones, the phone.
            val me = SyncClient.fetchMe(connection)
            if (me is SyncMeResult.Success) {
                _deviceName.update { state ->
                    if (state?.connection?.id != connection.id) state else state.copy(current = me.me.person?.name.orEmpty(), person = true)
                }
                return@launch
            }
            val result = SyncClient.fetchDeviceName(connection)
            _deviceName.update { state ->
                if (state?.connection?.id != connection.id) state
                else when (result) {
                    is SyncDeviceResult.Success -> state.copy(current = result.name)
                    SyncDeviceResult.Unsupported -> state.copy(current = "", unsupported = true)
                    is SyncDeviceResult.Error -> state.copy(current = "")
                }
            }
        }
    }

    fun dismissDeviceName() {
        _deviceName.value = null
    }

    fun saveDeviceName(context: Context, name: String) {
        val state = _deviceName.value ?: return
        val connection = state.connection
        _deviceName.value = null
        val appContext = context.applicationContext
        if (state.person) {
            viewModelScope.launch {
                _message.value = when (val result = SyncClient.setPersonName(connection, name.trim())) {
                    is SyncMeResult.Success -> {
                        ServerIdentityPrefs.store(appContext, connection.id, result.me)
                        ServerIdentityPrefs.markAsked(appContext, connection.id)
                        _identityVersion.update { it + 1 }
                        L10n.str(R.string.server_name_saved_x, result.me.person?.name ?: name.trim())
                    }
                    SyncMeResult.Unsupported -> L10n.str(R.string.server_cant_store_names)
                    is SyncMeResult.Error -> L10n.str(R.string.couldnt_save_name_x, result.reason)
                }
            }
            return
        }
        viewModelScope.launch {
            _message.value = when (val result = SyncClient.setDeviceName(connection, name.trim())) {
                is SyncDeviceResult.Success -> L10n.str(R.string.server_name_saved_x, result.name)
                SyncDeviceResult.Unsupported -> L10n.str(R.string.server_cant_store_names)
                is SyncDeviceResult.Error -> L10n.str(R.string.couldnt_save_name_x, result.reason)
            }
        }
    }

    private val _testState = MutableStateFlow<TestConnectionState>(TestConnectionState.Idle)
    val testState: StateFlow<TestConnectionState> = _testState

    fun resetTestState() {
        _testState.value = TestConnectionState.Idle
    }

    /** Tests a connection without saving it yet; used by the "Add connection" dialog. */
    fun testConnection(serverUrl: String, namespaceId: String, accessToken: String) {
        viewModelScope.launch {
            _testState.value = TestConnectionState.Testing
            val candidate = SyncConnection(
                id = 0L,
                label = "",
                serverUrl = serverUrl.trim().trimEnd('/'),
                namespaceId = namespaceId.trim(),
                accessToken = accessToken.trim(),
                lastSyncedRevision = 0,
                lastSyncedAt = null,
                lastSyncError = null
            )
            _testState.value = when (val result = SyncClient.ping(candidate)) {
                is SyncPingResult.Success -> TestConnectionState.Success
                is SyncPingResult.Error -> TestConnectionState.Error(result.reason)
            }
        }
    }

    fun addConnection(label: String, serverUrl: String, namespaceId: String, accessToken: String) {
        viewModelScope.launch {
            val id = repository.sync.addSyncConnection(label, serverUrl, namespaceId, accessToken)
            if (chooseBooksFirst(id)) openServerBooks(id, firstTime = true)
        }
    }

    fun removeConnection(id: Long) {
        viewModelScope.launch {
            repository.sync.removeSyncConnection(id)
        }
    }
}
