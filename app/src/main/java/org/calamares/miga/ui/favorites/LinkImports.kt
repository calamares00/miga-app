package org.calamares.miga.ui.favorites

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import org.calamares.miga.L10n
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.data.ai.AiJobState
import org.calamares.miga.data.ai.AiJobs
import org.calamares.miga.data.ai.AiKeepAlive
import org.calamares.miga.data.ai.AiProgress
import org.calamares.miga.data.ai.AiProgressReporter
import org.calamares.miga.data.ai.KnownLabels
import org.calamares.miga.data.search.UrlImportOutcome
import org.calamares.miga.data.search.UrlRecipeImport

/**
 * Importing a recipe from Favourites (a video, a reel, a saved post): the link is read while the
 * user stays where they were, with its progress shown over the screen ([LinkImportHost]); the
 * editor opens only when a recipe (or a tip) was found, and a failure is just a message. Runs as
 * an [AiJobs] job, so leaving the screen or the app does not lose it. One at a time.
 */
object LinkImports {

    private const val KEY = "link-import"

    /** The link being imported and the book it goes to. */
    data class Request(val url: String, val bookId: Long)

    private val _request = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = _request.asStateFlow()

    private val _progress = MutableStateFlow<AiProgress?>(null)
    val progress: StateFlow<AiProgress?> = _progress.asStateFlow()

    fun observe(): Flow<AiJobState<UrlImportOutcome>?> = AiJobs.observe(KEY)

    fun isRunning(): Boolean = AiJobs.isRunning(KEY)

    fun start(app: MigaApp, url: String, bookId: Long) {
        if (isRunning()) return
        _request.value = Request(url, bookId)
        AiJobs.start(
            key = KEY,
            // The editor is not reachable from a notification: the app opens, and the host takes it on.
            openRoute = null,
            doneMessage = { outcome: UrlImportOutcome ->
                when (outcome) {
                    is UrlImportOutcome.Found -> L10n.str(R.string.ai_recipe_ready_x, outcome.recipe.name.ifBlank { L10n.str(R.string.untitled) })
                    is UrlImportOutcome.Tip -> L10n.str(R.string.link_import_tip_found)
                    is UrlImportOutcome.Error -> L10n.str(R.string.ai_recipe_failed)
                }
            }
        ) {
            val known = KnownLabels(
                categories = app.repository.observeCategories().first().map { it.name },
                equipment = app.repository.observeUtensils().first().map { it.name }
            )
            try {
                AiKeepAlive.hold(L10n.str(R.string.ai_task_importing_web)) {
                    val reporter = AiProgressReporter { progress ->
                        _progress.value = progress
                        status(progress.detail ?: progress.step)
                    }
                    UrlRecipeImport(app, app.settingsRepository, known, reporter).run(url)
                }
            } finally {
                _progress.value = null
            }
        }
    }

    fun cancel() {
        AiJobs.cancel(KEY)
        _progress.value = null
        _request.value = null
    }

    /** The result was taken (the editor opened, or the message was shown). */
    fun finish() {
        AiJobs.clear(KEY)
        _request.value = null
    }

    /** While the host is on screen, the end needs no notification. */
    fun watch(watching: Boolean) = AiJobs.watch(KEY, watching)

    // --- Handing a found recipe to the editor ---

    private val handoffs = ConcurrentHashMap<String, UrlImportOutcome>()

    /** Keeps [outcome] for the editor that is about to open; the id goes in its route. */
    fun handOff(outcome: UrlImportOutcome): String = UUID.randomUUID().toString().also { handoffs[it] = outcome }

    /** The outcome kept under [id], once; null when there is none (the app was restarted meanwhile). */
    fun take(id: String?): UrlImportOutcome? = id?.let { handoffs.remove(it) }
}
