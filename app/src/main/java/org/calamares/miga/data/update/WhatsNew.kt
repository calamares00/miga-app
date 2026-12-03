package org.calamares.miga.data.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.model.ChangelogParser

/** The release notes of the versions installed since the last one the user saw. */
data class ChangelogAnnouncement(val versionName: String, val entries: List<String>)

/**
 * "What's new" after an update, for the whole app: whichever screen it opens on (the books tab, or
 * the shopping list from a widget), the notes show over it, and the version only counts as seen
 * once the user closes them. Before, the books tab marked it seen as soon as it was created, so
 * opening Miga from the list widget lost the notes.
 */
object WhatsNew {

    private val mutex = Mutex()
    private var loaded = false
    private var currentCode = 0

    private val _pending = MutableStateFlow<ChangelogAnnouncement?>(null)
    val pending: StateFlow<ChangelogAnnouncement?> = _pending.asStateFlow()

    /**
     * Once per process: works out what to announce and whether this install is a beta tester
     * (decided once, from whether Miga had run before; see TesterThanks). Later calls wait for the
     * first one and return.
     */
    suspend fun load(settings: SettingsRepository, versionCode: Int, versionName: String) = mutex.withLock {
        if (loaded) return@withLock
        loaded = true
        currentCode = versionCode
        val lastSeen = settings.observeLastSeenVersionCode().first()
        if (settings.isBetaTester() == null) {
            settings.setBetaTester(lastSeen != 0 || TesterThanks.isTester(versionName))
        }
        when (val entries = entriesSince(lastSeen, versionCode, settings::readChangelog)) {
            null -> if (lastSeen != versionCode) settings.setLastSeenVersionCode(versionCode)
            else -> _pending.value = ChangelogAnnouncement(versionName, entries)
        }
    }

    /** Tests run many "processes" in one: forget what this one worked out. */
    internal fun resetForTests() {
        loaded = false
        currentCode = 0
        _pending.value = null
    }

    /** The user closed the notes: this version is seen. */
    suspend fun dismiss(settings: SettingsRepository) {
        _pending.value = null
        settings.setLastSeenVersionCode(currentCode)
    }

    /**
     * Pure: the items of every version after [lastSeen] up to [current], without their "What's
     * new in x.y.z" line (the dialog title names the version). Null when there is nothing to show:
     * a fresh install or an update from a version without in-app notes ([lastSeen] 0), the same
     * version, or versions without notes.
     */
    fun entriesSince(lastSeen: Int, current: Int, read: (Int) -> String?): List<String>? {
        if (lastSeen == 0 || lastSeen >= current) return null
        return (lastSeen + 1..current)
            .flatMap { code -> read(code)?.let { ChangelogParser.parse(code, it).items }.orEmpty() }
            .ifEmpty { null }
    }
}
