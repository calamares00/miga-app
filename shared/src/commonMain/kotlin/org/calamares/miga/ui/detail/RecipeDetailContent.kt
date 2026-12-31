package org.calamares.miga.ui.detail

import org.calamares.miga.ui.components.ReadOnlyNotice
import androidx.compose.ui.graphics.vector.ImageVector
import org.calamares.miga.data.carbs.FoodGroups
import org.calamares.miga.data.health.PortionPlan
import org.calamares.miga.data.health.HealthPrefs
import org.calamares.miga.data.health.AllergenDisplay
import androidx.compose.runtime.saveable.rememberSaveable
import org.calamares.miga.data.allergens.AllergenAnalysis
import org.calamares.miga.data.carbs.CarbAnalysis
import org.calamares.miga.ui.components.FormattedText
import org.calamares.miga.ui.components.ButtonContent
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.ui.tips.RecipeTipsRow
import org.calamares.miga.ui.components.AiContentNotice
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.calamares.miga.data.model.formatDuration
import org.calamares.miga.data.model.Recipe
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.text.font.FontWeight
import org.calamares.miga.data.model.RecipeOrigin
import org.calamares.miga.data.model.displayCategoryName

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailContent(
    recipe: Recipe,
    /** Why the recipe is read only here, shown above its title; null for none. */
    notice: ReadOnlyInfo? = null,
    scrollState: ScrollState,
    healthState: HealthState,
    onRetryHealth: () -> Unit,
    nutritionState: NutritionState,
    onRetryNutrition: () -> Unit,
    /** Grams in a carbohydrate portion when the user counts them; null hides them. */
    carbPortionGrams: Int?,
    /** Which allergens to show (Settings > Health). */
    health: HealthPrefs = HealthPrefs(),
    /** The user's portion plan, to fit the recipe to a meal; null hides it. */
    portionPlan: PortionPlan? = null,
    onRecalculateAnalysis: (() -> Unit)?,
    onSubstituteIngredient: ((String) -> Unit)?,
    onRatingChange: (Int) -> Unit,
    onAddToShoppingList: () -> Unit,
    onPhotoClick: (Int) -> Unit,
    tipCount: Int,
    /** They are the recipe's own tips, not general ones that fit it. */
    ownTips: Boolean,
    onShowTips: () -> Unit,
    /** Null hides the journal (an online recipe). */
    journalActions: JournalActions?
) {
    var servings by remember(recipe.id) { mutableIntStateOf(recipe.servings) }
    val checkedIngredients = remember(recipe.id) { mutableStateMapOf<String, Boolean>() }
    val scale = if (recipe.servings > 0) servings.toDouble() / recipe.servings else 1.0
    val hasPhoto = recipe.coverPhotoUri != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .navigationBarsPadding()
            .padding(bottom = 96.dp)
    ) {
        if (hasPhoto) {
            PhotoHeader(recipe, onPhotoClick)
        } else {
            Spacer(modifier = Modifier.statusBarsPadding().height(64.dp))
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            notice?.let { ReadOnlyNotice(it.text, icon = it.icon, actions = it.actions) }
            // Title: category, origin and rating in one line, then the name.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val originLabel = RecipeOrigin.label(recipe.origin, recipe.originCountry)
                FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                    recipe.categoryName?.let {
                        Text(displayCategoryName(it).uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Dot()
                    }
                    originLabel?.let {
                        Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Dot()
                    }
                    StarRatingRow(rating = recipe.rating, onRatingChange = onRatingChange, small = true)
                    if (recipe.timesCooked > 0) {
                        Dot()
                        Text(
                            L10n.str(R.string.cooked_x_x, recipe.timesCooked),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(recipe.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                recipe.sharedBy?.let {
                    Text(L10n.str(R.string.shared_by_x, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Key facts in one strip: total time, servings and difficulty.
            val totalMinutes = listOfNotNull(recipe.prepTimeMinutes, recipe.cookTimeMinutes).sum().takeIf { it > 0 }
            FactsStrip(
                listOfNotNull(
                    totalMinutes?.let { minutes ->
                        Fact(
                            Icons.Outlined.Timer,
                            formatDuration(minutes),
                            // Prep and cooking times stay available to screen readers.
                            listOfNotNull(
                                recipe.prepTimeMinutes?.let { "${L10n.str(R.string.prep_short)} ${formatDuration(it)}" },
                                recipe.cookTimeMinutes?.let { "${L10n.str(R.string.cook_short)} ${formatDuration(it)}" }
                            ).joinToString(", ")
                        )
                    },
                    Fact(Icons.Outlined.People, L10n.plural(R.plurals.servings_count_x, servings), null),
                    Fact(Icons.Outlined.BarChart, recipe.difficulty.label, L10n.str(R.string.difficulty) + ": " + recipe.difficulty.label)
                )
            )

            // Allergens in one row, with what coeliacs need to know under them; the details
            // open in a sheet.
            val allergens = remember(recipe.ingredientGroups) { AllergenAnalysis.ofRecipe(recipe) }
            var showAllergens by rememberSaveable { mutableStateOf(false) }
            if (recipe.ingredientGroups.any { group -> group.ingredients.any { it.name.isNotBlank() } }) {
                when (health.allergenDisplay) {
                    AllergenDisplay.ALL -> AllergenLine(allergens) { showAllergens = true }
                    AllergenDisplay.MINE -> MyAllergenLine(allergens, health.myAllergens, health.coeliac) { showAllergens = true }
                    AllergenDisplay.NONE -> MyAllergenLine(allergens, null, health.coeliac) { showAllergens = true }
                }
            }
            if (showAllergens) AllergenSheet(allergens) { showAllergens = false }

            // Carbohydrates per serving, for those who count them.
            if (carbPortionGrams != null && recipe.ingredientGroups.any { group -> group.ingredients.any { it.name.isNotBlank() } }) {
                val carbs = remember(recipe.ingredientGroups, recipe.servings) { CarbAnalysis.ofRecipe(recipe) }
                var showCarbs by rememberSaveable { mutableStateOf(false) }
                CarbLine(carbs, carbPortionGrams) { showCarbs = true }
                if (showCarbs) CarbSheet(carbs, carbPortionGrams) { showCarbs = false }
                if (portionPlan != null) {
                    val perServing = remember(recipe.ingredientGroups, recipe.servings) { FoodGroups.ofRecipe(recipe) }
                    var showPlan by rememberSaveable { mutableStateOf(false) }
                    PlanLine(perServing) { showPlan = true }
                    if (showPlan) PlanSheet(perServing, portionPlan, recipe.servings) { showPlan = false }
                }
            }

            // Ingredients
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(L10n.str(R.string.ingredients), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    // The new value is computed from the state when the tap happens, not from the
                    // last composition, so quick taps are never lost.
                    ServingsStepper(servings = servings, onStep = { delta -> servings = (servings + delta).coerceIn(MIN_SERVINGS, MAX_SERVINGS) })
                }
                // Each ingredient as written ("50 g de panceta"), the amount in the theme colour;
                // compact rows without per-row buttons.
                recipe.ingredientGroups.filter { it.ingredients.isNotEmpty() }.forEach { group ->
                    group.name?.let { GroupTitle(it) }
                    RoundedGroup(contentPadding = 6.dp) {
                        Column {
                            group.ingredients.forEachIndexed { index, ingredient ->
                                val key = "${group.name}_$index"
                                IngredientLine(
                                    ingredient = ingredient,
                                    scale = scale,
                                    checked = checkedIngredients[key] ?: false,
                                    onCheckedChange = { checkedIngredients[key] = it },
                                    onSubstitute = onSubstituteIngredient?.let { substitute -> { substitute(ingredient.name) } },
                                    watchedAllergens = health.ingredientWarnings
                                )
                            }
                        }
                    }
                }
                if (onSubstituteIngredient != null) {
                    Text(
                        L10n.str(R.string.long_press_to_substitute),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = onAddToShoppingList, modifier = Modifier.fillMaxWidth()) {
                    ButtonContent(Icons.Filled.ShoppingCart, L10n.str(R.string.add_shopping_list))
                }
            }

            // The recipe's own tips, or bundled ones that help with it (its ingredients, equipment, steps).
            if (tipCount > 0) RecipeTipsRow(count = tipCount, own = ownTips, onClick = onShowTips)

            // Steps
            if (recipe.stepGroups.any { it.instructions.isNotEmpty() }) {
                val stepIngredients = remember(recipe.ingredientGroups) { recipe.ingredientGroups.flatMap { it.ingredients } }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(L10n.str(R.string.method), style = MaterialTheme.typography.titleLarge)
                    recipe.stepGroups.filter { it.instructions.isNotEmpty() }.forEach { group ->
                        group.name?.let { GroupTitle(it) }
                        group.instructions.forEachIndexed { index, instruction ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                                Box(
                                    modifier = Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "${index + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                FormattedText(
                                    instruction,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f).padding(top = 2.dp),
                                    highlightTimes = true,
                                    ingredients = stepIngredients
                                )
                            }
                        }
                    }
                }
            }

            // Health and nutrition: saved values always show; the assistant only creates them.
            if (healthState != HealthState.Idle || nutritionState != NutritionState.Idle) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(L10n.str(R.string.health_and_nutrition), style = MaterialTheme.typography.titleLarge)
                    RoundedGroup(contentPadding = 16.dp) {
                        val sameNotice = when {
                            healthState == HealthState.NotConfigured && nutritionState == NutritionState.NotConfigured -> R.string.health_needs_assistant
                            healthState == HealthState.PackPending && nutritionState == NutritionState.PackPending -> R.string.health_pack_pending
                            else -> null
                        }
                        if (sameNotice != null) {
                            NoticeText(L10n.str(sameNotice))
                        } else {
                            HealthBlock(recipe, healthState, onRetryHealth)
                            if (healthState != HealthState.Idle && nutritionState != NutritionState.Idle) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                            }
                            NutritionBlock(recipe, nutritionState, onRetryNutrition)
                        }
                        val analysing = healthState == HealthState.Loading || nutritionState == NutritionState.Loading
                        val hasValues = recipe.healthRating != null || recipe.nutritionInfo != null
                        // One notice for both: what they are, that they are not medical advice, and a way to report them.
                        val shownHealth = recipe.healthRating.takeIf { healthState == HealthState.Loaded }
                        val shownNutrition = recipe.nutritionInfo.takeIf { nutritionState == NutritionState.Loaded }
                        if (shownHealth != null || shownNutrition != null) {
                            AiContentNotice(
                                feature = L10n.str(R.string.health_and_nutrition),
                                text = L10n.str(R.string.ai_health_disclaimer),
                                content = {
                                    listOfNotNull(
                                        shownHealth?.let { "${recipe.name}: ${it.description}" },
                                        shownNutrition?.let {
                                            L10n.str(R.string.x_x_kcal_x_g, recipe.name, it.caloriesPerServing, it.proteinGrams, it.carbsGrams, it.fatGrams)
                                        }
                                    ).joinToString("\n")
                                },
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                        if (onRecalculateAnalysis != null && hasValues && !analysing) {
                            TextButton(onClick = onRecalculateAnalysis, modifier = Modifier.padding(top = 4.dp)) {
                                ButtonContent(Icons.Filled.Refresh, L10n.str(R.string.recalculate_with_assistant))
                            }
                        }
                    }
                }
            }

            journalActions?.let { RecipeJournalSection(notes = recipe.journal, actions = it) }

            // More information
            if (recipe.utensils.isNotEmpty() || recipe.tags.isNotEmpty() || recipe.notes.isNotBlank() || recipe.source.isNotBlank() || recipe.faq.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (recipe.utensils.isNotEmpty()) {
                        Section(title = L10n.str(R.string.utensils)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                recipe.utensils.forEach { SuggestionChip(onClick = {}, label = { Text(it) }) }
                            }
                        }
                    }
                    if (recipe.notes.isNotBlank()) {
                        Section(title = L10n.str(R.string.notes)) { FormattedText(recipe.notes, style = MaterialTheme.typography.bodyLarge) }
                    }
                    if (recipe.faq.isNotEmpty()) {
                        Section(title = L10n.str(R.string.recipe_faq_title)) { RecipeFaqList(recipe.faq) }
                    }
                    if (recipe.source.isNotBlank()) {
                        Section(title = L10n.str(R.string.source)) { SourceLine(recipe.source) }
                    }
                    if (recipe.tags.isNotEmpty()) {
                        Section(title = L10n.str(R.string.tags)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                recipe.tags.forEach { SuggestionChip(onClick = {}, label = { Text("#$it") }) }
                            }
                        }
                    }
                }
            }

            recipeDatesText(recipe)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A read-only notice of the recipe page (see ReadOnlyNotice). */
class ReadOnlyInfo(val text: String, val icon: ImageVector, val actions: List<Pair<String, () -> Unit>>)
