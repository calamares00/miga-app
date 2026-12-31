package org.calamares.miga.data.ai

import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.calamares.miga.data.support.Lock

/** Which icon a notification about long work carries. */
enum class WorkIcon { ASSISTANT, EXPORT, PDF }

/**
 * One piece of AI work shown in the notification. [title] null means it adds nothing to show (a
 * single request inside a larger, titled task).
 */
class AiTask internal constructor(val title: String?, val icon: WorkIcon) {
    @Volatile var current: Int = 0
        private set
    @Volatile var total: Int = 0
        private set
    @Volatile var status: String? = null
        private set

    /** Shows what is happening now ("Asking Google Gemini…") under the title of the notification. */
    fun status(text: String?) {
        status = text
        AiKeepAlive.refresh()
    }

    /** Shows "[current] of [total]" and a progress bar in the notification. */
    fun progress(current: Int, total: Int) {
        this.current = current
        this.total = total
        AiKeepAlive.refresh()
    }
}

/** What each system does while there is work, and to tell that some has finished. */
interface WorkNotice {
    /** The first piece of work starts. */
    fun started()
    /** Something to show has changed; also when more work joins or part of it ends. */
    fun changed()
    /** The last one ended. */
    fun ended()
    fun announce(message: String, icon: WorkIcon, openRoute: String?)
}

/**
 * Keeps AI requests alive when the user leaves the app or turns the screen off, and shows what is
 * running, through the [WorkNotice] of each system. Work is counted, so nested or parallel tasks
 * share one notice, which goes when the last one finishes.
 */
object AiKeepAlive {
    private val lock = Lock()
    private var notice: WorkNotice? = null
    private val tasks = mutableListOf<AiTask>()

    private val _running = MutableStateFlow(false)

    /** True while any AI work runs; the app uses it to ask for the notification permission. */
    val running: StateFlow<Boolean> = _running

    /** True while the app is not on screen. Kept by each system's app. */
    @Volatile var inBackground: Boolean = true
        set(value) {
            field = value
            refresh()
        }

    /** Before it, and in tests that do not call it, work runs with no notice. */
    fun init(notice: WorkNotice) {
        this.notice = notice
    }

    /**
     * Runs [block] with the notice shown. A [title] (e.g. "Importing recipes") is shown in it;
     * [AiTask.progress] adds a progress bar. Other long work that must survive leaving the app (a
     * PDF export) uses it too, with its own [icon].
     */
    suspend fun <T> hold(title: String? = null, icon: WorkIcon = WorkIcon.ASSISTANT, block: suspend AiTask.() -> T): T {
        val task = AiTask(title, icon)
        acquire(task)
        try {
            return task.block()
        } finally {
            release(task)
        }
    }

    /**
     * Posts [message] as a regular notification when the app is in the background, so the user
     * learns that a task they left running has finished. Does nothing while the app is visible.
     */
    fun announceIfInBackground(message: String, icon: WorkIcon = WorkIcon.ASSISTANT) {
        if (inBackground) announce(message, icon)
    }

    /**
     * Posts [message] as a regular notification, also while the app is visible: the user may be
     * on another screen than the one waiting for the result. With [openRoute] it opens that screen,
     * where the result is shown (see AiJobs).
     */
    fun announce(message: String, icon: WorkIcon = WorkIcon.ASSISTANT, openRoute: String? = null) {
        notice?.announce(message, icon, openRoute)
    }

    /** The work running now, that does not change while [action] looks at it. */
    fun <T> withTasks(action: (List<AiTask>) -> T): T = lock.locked { action(tasks) }

    private fun acquire(task: AiTask) {
        val notice = notice ?: return
        lock.locked {
            tasks += task
            _running.value = true
            if (tasks.size == 1) notice.started() else notice.changed()
        }
    }

    private fun release(task: AiTask) {
        val notice = notice ?: return
        lock.locked {
            tasks -= task
            if (tasks.isEmpty()) {
                _running.value = false
                notice.ended()
            } else {
                notice.changed()
            }
        }
    }

    internal fun refresh() {
        lock.locked { notice?.changed() }
    }
}
