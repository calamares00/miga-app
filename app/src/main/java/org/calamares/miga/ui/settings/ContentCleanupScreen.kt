package org.calamares.miga.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.calamares.miga.AppLocale
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.ai.runAi
import org.calamares.miga.data.content.AiCleanupResult
import org.calamares.miga.data.content.CategoryAssignment
import org.calamares.miga.data.content.CleanupAction
import org.calamares.miga.data.content.CleanupProposal
import org.calamares.miga.data.content.ContentCleanup
import org.calamares.miga.data.content.RecipeTitleCleanup
import org.calamares.miga.data.content.TitleFix
import org.calamares.miga.data.content.suggestContentCleanup
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.model.ContentItem
import org.calamares.miga.data.model.ContentKind
import org.calamares.miga.data.model.KitchenEquipment
import org.calamares.miga.data.model.RecipeCategories
import org.calamares.miga.data.repository.ContentSnapshot
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.ui.components.ButtonContent
import org.calamares.miga.ui.components.ErrorMessage
import org.calamares.miga.ui.components.rememberAiReady

/** What the cleanup screen shows. */
data class CleanupUiState(
    val scanning: Boolean = true,
    val proposals: List<CleanupProposal> = emptyList(),
    /** Keys of the ticked proposals. */
    val ticked: Set<String> = emptySet(),
    val askingAi: Boolean = false,
    val aiAsked: Boolean = false,
    val aiError: String? = null,
    /** Set when the assistant answered only part of the request. */
    val aiIncomplete: Boolean = false,
    val applying: Boolean = false,
    /** Set once applied: what was done, and how to undo it. */
    val done: CleanupDone? = null,
    /** Recipes titled with a post's caption (see RecipeTitleCleanup). */
    val titleFixes: List<TitleFix> = emptyList(),
    val tickedTitles: Set<Long> = emptySet(),
    /** Names and categories before the last titles fixed, to undo; null when there is nothing to undo. */
    val titlesUndo: List<RecipeRepository.RecipeRename>? = null
)

data class CleanupDone(val merged: Int, val renamed: Int, val split: Int, val deleted: Int, val snapshot: ContentSnapshot, val undone: Boolean = false)

class ContentCleanupViewModel(
    private val repository: RecipeRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {
    private val _state = MutableStateFlow(CleanupUiState())
    val state: StateFlow<CleanupUiState> = _state

    private var content: Map<ContentKind, List<ContentItem>> = emptyMap()
    private val language: String get() = AppLocale.locale().language

    init {
        scan()
    }

    private fun scan() {
        viewModelScope.launch {
            val (lists, shoppingNames) = repository.contentForCleanup()
            content = lists
            val proposals = ContentCleanup.propose(lists, language, shoppingNames, repository.recipesForCleanup())
            val titles = RecipeTitleCleanup.propose(repository.recipesForTitleCleanup(), lists[ContentKind.CATEGORY].orEmpty().map { it.name })
            _state.value = CleanupUiState(
                scanning = false,
                proposals = proposals,
                ticked = proposals.filter { it.recommended }.map { it.key }.toSet(),
                titleFixes = titles,
                tickedTitles = titles.map { it.recipeId }.toSet()
            )
        }
    }

    fun toggle(proposal: CleanupProposal) = _state.update { state ->
        state.copy(ticked = if (proposal.key in state.ticked) state.ticked - proposal.key else state.ticked + proposal.key)
    }

    fun toggleTitle(fix: TitleFix) = _state.update { state ->
        state.copy(tickedTitles = if (fix.recipeId in state.tickedTitles) state.tickedTitles - fix.recipeId else state.tickedTitles + fix.recipeId)
    }

    fun toggleAllTitles() = _state.update { state ->
        val all = state.titleFixes.map { it.recipeId }.toSet()
        state.copy(tickedTitles = if (state.tickedTitles.containsAll(all)) emptySet() else all)
    }

    /** Renames the ticked recipes (and moves them to their new category), keeping how to undo it. */
    fun fixTitles() {
        val state = _state.value
        val chosen = state.titleFixes.filter { it.recipeId in state.tickedTitles }
        if (chosen.isEmpty() || state.applying) return
        _state.update { it.copy(applying = true) }
        viewModelScope.launch {
            repository.renameRecipes(chosen.map { RecipeRepository.RecipeRename(it.recipeId, it.newName, it.newCategory ?: it.oldCategory) })
            _state.update { current ->
                current.copy(
                    applying = false,
                    titleFixes = current.titleFixes - chosen.toSet(),
                    tickedTitles = current.tickedTitles - chosen.map { it.recipeId }.toSet(),
                    titlesUndo = chosen.map { RecipeRepository.RecipeRename(it.recipeId, it.oldName, it.oldCategory) }
                )
            }
            undoneTitles = chosen
        }
    }

    /** The titles fixed last, offered again if they are undone. */
    private var undoneTitles: List<TitleFix> = emptyList()

    fun undoTitles() {
        val undo = _state.value.titlesUndo ?: return
        viewModelScope.launch {
            repository.renameRecipes(undo)
            _state.update { it.copy(titlesUndo = null, titleFixes = it.titleFixes + undoneTitles) }
            undoneTitles = emptyList()
        }
    }

    /** Ticks every proposal of [action], or unticks them all when they already are. */
    fun toggleAll(action: CleanupAction) = _state.update { state ->
        val keys = state.proposals.filter { it.action == action }.map { it.key }.toSet()
        state.copy(ticked = if (state.ticked.containsAll(keys)) state.ticked - keys else state.ticked + keys)
    }

    /** Sends the recipe [recipeId] of the split [proposal] to [target] (null: it stays); a split that now moves something is ticked. */
    fun reassign(proposal: CleanupProposal, recipeId: Long, target: String?) = _state.update { state ->
        val proposals = state.proposals.map { current ->
            if (current.key != proposal.key) current
            else current.copy(assignments = current.assignments.map { if (it.recipeId == recipeId) it.copy(target = target, fromAi = false) else it })
        }
        val moves = proposals.first { it.key == proposal.key }.assignments.any { it.target != null }
        state.copy(proposals = proposals, ticked = if (moves) state.ticked + proposal.key else state.ticked - proposal.key)
    }

    fun refineWithAi() {
        if (_state.value.askingAi) return
        _state.update { it.copy(askingAi = true, aiError = null, aiIncomplete = false) }
        viewModelScope.launch {
            val current = _state.value.proposals
            val result = settingsRepository.runAi<AiCleanupResult>(
                errorOf = { (it as? AiCleanupResult.Error)?.reason },
                error = { AiCleanupResult.Error(it) }
            ) { ai -> ai.suggestContentCleanup(content, language, current) }
            _state.update { state ->
                when (result) {
                    null -> state.copy(askingAi = false, aiError = L10n.str(R.string.ai_no_provider))
                    is AiCleanupResult.Error -> state.copy(askingAi = false, aiError = result.reason)
                    is AiCleanupResult.Success -> {
                        val proposals = state.proposals.map { proposal ->
                            if (proposal.action != CleanupAction.SPLIT) proposal
                            else proposal.copy(assignments = proposal.assignments.map { assignment ->
                                val filed = result.assignments[assignment.recipeId]
                                if (assignment.target == null && filed != null) assignment.copy(target = filed, fromAi = true) else assignment
                            })
                        } + result.proposals.filter { new -> state.proposals.none { it.key == new.key } }
                        // Splits the assistant has given something to move are ticked.
                        val nowMoving = proposals.filter { proposal ->
                            proposal.action == CleanupAction.SPLIT && proposal.assignments.any { it.fromAi && it.target != null }
                        }.map { it.key }
                        state.copy(
                            askingAi = false,
                            aiAsked = true,
                            aiIncomplete = result.incomplete,
                            proposals = proposals,
                            ticked = state.ticked + nowMoving
                        )
                    }
                }
            }
        }
    }

    fun apply() {
        val state = _state.value
        val chosen = state.proposals.filter { it.key in state.ticked }
        if (chosen.isEmpty() || state.applying) return
        _state.update { it.copy(applying = true) }
        viewModelScope.launch {
            val snapshot = repository.applyCleanup(chosen)
            _state.update {
                it.copy(
                    applying = false,
                    done = CleanupDone(
                        merged = chosen.count { p -> p.action == CleanupAction.MERGE },
                        renamed = chosen.count { p -> p.action == CleanupAction.RENAME },
                        split = chosen.count { p -> p.action == CleanupAction.SPLIT },
                        deleted = chosen.count { p -> p.action == CleanupAction.DELETE },
                        snapshot = snapshot
                    )
                )
            }
        }
    }

    fun undo() {
        val done = _state.value.done ?: return
        if (done.undone) return
        viewModelScope.launch {
            repository.undoCleanup(done.snapshot)
            _state.update { it.copy(done = done.copy(undone = true)) }
        }
    }
}

/**
 * Settings > Manage content > Clean up: duplicates to merge, names to write the Miga way and the
 * user's own unused entries, found by rules (and on request by AI), to review and apply at once,
 * with an undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentCleanupScreen(viewModel: ContentCleanupViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val aiEnabled = rememberAiReady()
    val chosen = state.proposals.count { it.key in state.ticked }

    AdaptiveScaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(L10n.str(R.string.cleanup_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) } }
            )
        },
        bottomBar = {
            if (state.done == null && state.proposals.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Button(
                        onClick = { viewModel.apply() },
                        enabled = chosen > 0 && !state.applying,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)
                    ) {
                        if (state.applying) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            ButtonContent(Icons.Filled.CleaningServices, L10n.plural(R.plurals.cleanup_apply_n, chosen))
                        }
                    }
                }
            }
        }
    ) { padding ->
        val done = state.done
        when {
            state.scanning -> Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            done != null -> CleanupDoneView(done, onUndo = { viewModel.undo() }, onClose = onBack, modifier = Modifier.padding(padding))
            else -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                item(key = "intro") {
                    Text(
                        L10n.str(R.string.cleanup_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (aiEnabled) {
                    item(key = "ai") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { viewModel.refineWithAi() }, enabled = !state.askingAi && (!state.aiAsked || state.aiIncomplete)) {
                                if (state.askingAi) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(L10n.str(R.string.cleanup_ai_working))
                                } else {
                                    ButtonContent(Icons.Filled.AutoAwesome, L10n.str(if (state.aiAsked && !state.aiIncomplete) R.string.cleanup_ai_done else R.string.cleanup_ai))
                                }
                            }
                            state.aiError?.let { ErrorMessage(it, onRetry = { viewModel.refineWithAi() }) }
                            if (state.aiIncomplete) {
                                Text(
                                    L10n.str(R.string.cleanup_ai_incomplete),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (state.titleFixes.isNotEmpty() || state.titlesUndo != null) {
                    item(key = "titles") {
                        TitleFixes(
                            state = state,
                            onToggle = viewModel::toggleTitle,
                            onToggleAll = viewModel::toggleAllTitles,
                            onFix = viewModel::fixTitles,
                            onUndo = viewModel::undoTitles
                        )
                    }
                }
                if (state.proposals.isEmpty() && state.titleFixes.isEmpty()) {
                    item(key = "clean") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                            Text(L10n.str(R.string.cleanup_nothing), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                listOf(CleanupAction.MERGE, CleanupAction.RENAME, CleanupAction.SPLIT, CleanupAction.DELETE).forEach { action ->
                    val group = state.proposals.filter { it.action == action }
                    if (group.isEmpty()) return@forEach
                    item(key = "header-$action") {
                        CleanupSectionHeader(
                            action = action,
                            count = group.size,
                            allTicked = group.all { it.key in state.ticked },
                            onToggleAll = { viewModel.toggleAll(action) }
                        )
                    }
                    items(group, key = { it.key }) { proposal ->
                        if (proposal.action == CleanupAction.SPLIT) {
                            SplitProposalRow(
                                proposal,
                                ticked = proposal.key in state.ticked,
                                onToggle = { viewModel.toggle(proposal) },
                                onReassign = { recipeId, target -> viewModel.reassign(proposal, recipeId, target) }
                            )
                        } else {
                            ProposalRow(proposal, ticked = proposal.key in state.ticked, onToggle = { viewModel.toggle(proposal) })
                        }
                    }
                }
            }
        }
    }
}

/**
 * Recipes titled with a post's caption: each with its new name (and category), ticked, fixed with
 * their own button and undone the same way. Apart from the labels below, which are applied together.
 */
@Composable
private fun TitleFixes(
    state: CleanupUiState,
    onToggle: (TitleFix) -> Unit,
    onToggleAll: () -> Unit,
    onFix: () -> Unit,
    onUndo: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(L10n.str(R.string.cleanup_titles), style = MaterialTheme.typography.titleMedium)
                Text(L10n.str(R.string.cleanup_titles_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.titleFixes.size > 1) {
                TextButton(onClick = onToggleAll) {
                    Text(L10n.str(if (state.tickedTitles.size == state.titleFixes.size) R.string.cleanup_untick_all else R.string.cleanup_tick_all))
                }
            }
        }
        state.titleFixes.forEach { fix ->
            val ticked = fix.recipeId in state.tickedTitles
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onToggle(fix) })
            ) {
                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = ticked, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("«${fix.newName}»", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            fix.oldName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textDecoration = TextDecoration.LineThrough
                        )
                        fix.newCategory?.let {
                            Text(L10n.str(R.string.cleanup_titles_category_x, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.titleFixes.isNotEmpty()) {
                FilledTonalButton(onClick = onFix, enabled = state.tickedTitles.isNotEmpty() && !state.applying) {
                    ButtonContent(Icons.Filled.DriveFileRenameOutline, L10n.plural(R.plurals.cleanup_titles_fix_n, state.tickedTitles.size))
                }
            }
            state.titlesUndo?.let { undo ->
                OutlinedButton(onClick = onUndo) { ButtonContent(Icons.AutoMirrored.Filled.Undo, L10n.str(R.string.undo)) }
                Text(
                    L10n.plural(R.plurals.cleanup_titles_fixed_n, undo.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }
        }
    }
}

@Composable
private fun CleanupSectionHeader(action: CleanupAction, count: Int, allTicked: Boolean, onToggleAll: () -> Unit) {
    val (icon, title) = when (action) {
        CleanupAction.MERGE -> Icons.AutoMirrored.Filled.CallMerge to L10n.str(R.string.cleanup_section_merge, count)
        CleanupAction.RENAME -> Icons.Filled.DriveFileRenameOutline to L10n.str(R.string.cleanup_section_rename, count)
        CleanupAction.SPLIT -> Icons.AutoMirrored.Filled.CallSplit to L10n.str(R.string.cleanup_section_split, count)
        CleanupAction.DELETE -> Icons.Filled.DeleteSweep to L10n.str(R.string.cleanup_section_delete, count)
    }
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
        TextButton(onClick = onToggleAll) { Text(L10n.str(if (allTicked) R.string.cleanup_untick_all else R.string.cleanup_tick_all)) }
    }
}

@Composable
private fun ProposalRow(proposal: CleanupProposal, ticked: Boolean, onToggle: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onToggle() })
    ) {
        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = ticked, onCheckedChange = null)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(proposalText(proposal), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                val details = buildList {
                    add(proposal.kind.title)
                    if (proposal.affected > 0) add(proposal.kind.usageLabel(proposal.affected))
                    deleteReason(proposal)?.let { add(it) }
                }.joinToString(" · ")
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (proposal.fromAi) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = L10n.str(R.string.cleanup_from_ai),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp).size(18.dp)
                )
            }
        }
    }
}

/**
 * A category split recipe by recipe: how many go to each category and, unfolded, every recipe
 * with where it goes; tapping one picks another category (or leaves it where it is).
 */
@Composable
private fun SplitProposalRow(proposal: CleanupProposal, ticked: Boolean, onToggle: () -> Unit, onReassign: (Long, String?) -> Unit) {
    var expanded by rememberSaveable(proposal.key) { mutableStateOf(false) }
    var choosing by remember { mutableStateOf<CategoryAssignment?>(null) }
    val source = proposal.items.single()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Row(modifier = Modifier.fillMaxWidth().toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onToggle() }), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = ticked, onCheckedChange = null)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(proposalText(proposal), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    val summary = if (proposal.assignments.none { it.target != null }) L10n.str(R.string.cleanup_split_none) else buildList {
                        proposal.assignments.mapNotNull { it.target }.groupingBy { it }.eachCount().entries
                            .sortedByDescending { it.value }.forEach { (name, count) -> add("$name $count") }
                        val stays = proposal.assignments.count { it.target == null }
                        if (stays > 0) add(L10n.plural(R.plurals.cleanup_split_stays, stays))
                        proposal.tag?.let { add(L10n.str(R.string.cleanup_split_tag, it)) }
                    }.joinToString(" · ")
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(start = 40.dp)) {
                Text(L10n.str(if (expanded) R.string.cleanup_split_hide else R.string.cleanup_split_show))
            }
            if (expanded) {
                proposal.assignments.forEach { assignment ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { choosing = assignment }
                            .padding(start = 48.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(assignment.recipeName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        if (assignment.fromAi) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = L10n.str(R.string.cleanup_from_ai),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp).size(14.dp)
                            )
                        }
                        Text(
                            assignment.target?.let { "→ $it" } ?: L10n.str(R.string.cleanup_split_pick),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
    choosing?.let { assignment ->
        val language = AppLocale.locale().language
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text(L10n.str(R.string.cleanup_split_choose, assignment.recipeName), style = MaterialTheme.typography.titleMedium) },
            text = {
                LazyColumn {
                    item(key = "keep") {
                        CategoryChoice(L10n.str(R.string.cleanup_split_keep, source.name), null, assignment.target == null) {
                            onReassign(assignment.recipeId, null); choosing = null
                        }
                    }
                    items(RecipeCategories.ALL, key = { it.es }) { category ->
                        val name = category.name(language)
                        CategoryChoice(name, category.description(language), assignment.target == name) {
                            onReassign(assignment.recipeId, name); choosing = null
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = null }) { Text(L10n.str(R.string.cancel)) } }
        )
    }
}

@Composable
private fun CategoryChoice(name: String, description: String?, selected: Boolean, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Why an entry is offered for deletion: nothing uses it, or it is a kitchen basic listed as equipment. */
private fun deleteReason(proposal: CleanupProposal): String? {
    if (proposal.action != CleanupAction.DELETE) return null
    val item = proposal.items.single()
    val basic = proposal.kind == ContentKind.EQUIPMENT && KitchenEquipment.isObvious(item.name)
    return L10n.str(if (basic) R.string.cleanup_reason_basic else R.string.cleanup_reason_unused)
}

private fun proposalText(proposal: CleanupProposal): String = when (proposal.action) {
    CleanupAction.MERGE -> proposal.items.joinToString(", ") { "«${it.name}»" } + " → «${proposal.newName ?: proposal.target?.name}»"
    CleanupAction.RENAME -> "«${proposal.items.single().name}» → «${proposal.newName}»"
    CleanupAction.SPLIT -> L10n.str(R.string.cleanup_split_title, proposal.items.single().name)
    CleanupAction.DELETE -> "«${proposal.items.single().name}»"
}

@Composable
private fun CleanupDoneView(done: CleanupDone, onUndo: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Icon(
            if (done.undone) Icons.AutoMirrored.Filled.Undo else Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Text(
            L10n.str(if (done.undone) R.string.cleanup_undone else R.string.cleanup_done),
            style = MaterialTheme.typography.titleLarge
        )
        if (!done.undone) {
            DoneLine(Icons.AutoMirrored.Filled.CallMerge, L10n.plural(R.plurals.cleanup_done_merged, done.merged))
            DoneLine(Icons.Filled.DriveFileRenameOutline, L10n.plural(R.plurals.cleanup_done_renamed, done.renamed))
            if (done.split > 0) DoneLine(Icons.AutoMirrored.Filled.CallSplit, L10n.plural(R.plurals.cleanup_done_split, done.split))
            DoneLine(Icons.Filled.DeleteSweep, L10n.plural(R.plurals.cleanup_done_deleted, done.deleted))
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!done.undone) {
                OutlinedButton(onClick = onUndo) { ButtonContent(Icons.AutoMirrored.Filled.Undo, L10n.str(R.string.undo)) }
            }
            Button(onClick = onClose) { Text(L10n.str(R.string.close)) }
        }
    }
}

@Composable
private fun DoneLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
    }
}
