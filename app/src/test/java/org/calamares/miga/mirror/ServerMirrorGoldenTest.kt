package org.calamares.miga.mirror

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.calamares.miga.data.ai.KnownLabels
import org.calamares.miga.data.ai.decodeAiJson
import org.calamares.miga.data.content.AiCleanupDto
import org.calamares.miga.data.content.assignmentsFor
import org.calamares.miga.data.health.RecipeHealthResultDto
import org.calamares.miga.data.model.HealthColorLevel
import org.calamares.miga.data.nutrition.RecipeNutritionResultDto
import org.calamares.miga.data.polish.PolishedRecipeDto
import org.calamares.miga.data.polish.toPolished
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.allergens.AllergenAnalysis
import org.calamares.miga.data.allergens.AllergenLevel
import org.calamares.miga.data.carbs.CarbAnalysis
import org.calamares.miga.data.carbs.FoodGroup
import org.calamares.miga.data.carbs.FoodGroups
import org.calamares.miga.data.content.RecipeTitleCleanup
import org.calamares.miga.data.search.SocialPostRecipe
import org.calamares.miga.data.search.buildUrlImportPrompt
import org.calamares.miga.data.ai.recipeIngredientsText
import org.calamares.miga.data.ai.recipeStepsText
import org.calamares.miga.data.content.CategoryAssignment
import org.calamares.miga.data.content.buildFilingPrompt
import org.calamares.miga.data.health.buildHealthPrompt
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.KitchenEquipment
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeCategories
import org.calamares.miga.data.model.StepGroup
import org.calamares.miga.data.nutrition.buildNutritionPrompt
import org.calamares.miga.data.polish.buildPolishPrompt
import org.calamares.miga.data.repository.IngredientCatalogSeed
import org.calamares.miga.ui.list.TestMigaApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * What miga-server copies from the app (calamares00/miga-server, `content/`): the built-in
 * categories, kitchen equipment and ingredient catalogue, and the prompts that improve a recipe.
 * Their output for the inputs in `server-mirror/input.json` is kept in `server-mirror/<lang>.json`;
 * the server has the same three files and a test that must give the same output.
 *
 * When this test fails after a change on purpose, regenerate the files with
 * `MIGA_GOLDEN_WRITE=1 ./gradlew testPlayDebugUnitTest --tests '*ServerMirrorGoldenTest'`, commit
 * them, and copy them and the changed code to the server (`tools/sync-app-mirror` there).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class ServerMirrorGoldenTest {

    private val dir = File("src/test/resources/server-mirror")
    private val json = Json { prettyPrint = true; prettyPrintIndent = " " }
    private val defaultLocale = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(defaultLocale)

    @Test
    @Config(qualifiers = "es")
    fun spanish() = check("es")

    @Test
    @Config(qualifiers = "en")
    fun english() = check("en")

    private fun check(language: String) {
        Locale.setDefault(Locale.forLanguageTag(language))
        val input = Json.parseToJsonElement(File(dir, "input.json").readText()).jsonObject
        val actual = json.encodeToString(JsonElement.serializer(), output(input, language)) + "\n"
        val golden = File(dir, "$language.json")
        if (System.getenv("MIGA_GOLDEN_WRITE") == "1") golden.writeText(actual)
        assertEquals("The server mirror changed: see this test's documentation", golden.readText(), actual)
    }

    private fun output(input: JsonObject, language: String): JsonObject = buildJsonObject {
        putJsonArray("categories") {
            RecipeCategories.ALL.forEach { category ->
                add(buildJsonObject {
                    put("name", category.name(language))
                    put("description", category.description(language))
                    put("synonyms", strings(category.synonyms))
                    put("keywords", strings(category.keywords))
                })
            }
        }
        put("equipment", strings(KitchenEquipment.defaults(language)))
        putJsonArray("ingredientCatalog") {
            IngredientCatalogSeed.forLanguage(language).forEach { (section, ingredients) ->
                add(buildJsonObject {
                    put("section", section)
                    put("ingredients", strings(ingredients))
                })
            }
        }
        putJsonObject("categoryNamed") {
            input.strings("categoryNames").forEach { put(it, RecipeCategories.named(it)?.name(language)) }
        }
        putJsonObject("categoryForRecipe") {
            input.strings("recipeNames").forEach { put(it, RecipeCategories.forRecipe(it)?.name(language)) }
        }
        putJsonObject("equipmentCanonical") {
            input.strings("equipmentNames").forEach { put(it, KitchenEquipment.canonical(it, language)) }
        }
        val recipe = recipe(input.getValue("recipe").jsonObject)
        val ingredients = recipeIngredientsText(recipe)
        val steps = recipeStepsText(recipe)
        putJsonObject("recipeTexts") {
            put("ingredients", ingredients)
            put("steps", steps)
        }
        putJsonObject("prompts") {
            put("polish", buildPolishPrompt(recipe))
            put("polishWithSource", buildPolishPrompt(recipe, "Bate los huevos."))
            val known = KnownLabels(RecipeCategories.ALL.map { it.name(language) }, KitchenEquipment.defaults(language))
            put("urlImport", buildUrlImportPrompt("https://example.com/bizcocho", "Bizcocho de yogur", known))
            put("health", buildHealthPrompt(ingredients, steps))
            put("nutrition", buildNutritionPrompt(ingredients, steps, recipe.servings))
            val toFile = input.getValue("filing").jsonArray.map {
                val item = it.jsonObject
                CategoryAssignment(item.getValue("id").jsonPrimitive.long, item.string("name")!!, null) to item.string("from")!!
            }
            put("filing", buildFilingPrompt(toFile, language))
        }
        // The analyses without AI: allergens, carbohydrates and diabetes portions, dish titles.
        putJsonObject("labels") {
            put("allergens", JsonArray(Allergen.entries.map { JsonPrimitive(it.name + ": " + it.label) }))
            put("foodGroups", JsonArray(FoodGroup.entries.map { JsonPrimitive(it.name + ": " + it.label) }))
        }
        putJsonArray("analyses") {
            input.getValue("analysisRecipes").jsonArray.forEach { item ->
                val analysed = analysisRecipe(item.jsonObject)
                add(analyses(analysed))
            }
        }
        putJsonObject("dishTitles") {
            input.strings("captions").forEach { put(it, SocialPostRecipe.dishTitle(it)) }
        }
        val cleanup = input.getValue("titleCleanup").jsonObject
        putJsonArray("titleCleanup") {
            RecipeTitleCleanup.propose(
                cleanup.getValue("recipes").jsonArray.map {
                    val r = it.jsonObject
                    RecipeTitleCleanup.Brief(r.getValue("id").jsonPrimitive.long, r.string("name")!!, r.string("categoryName"), r.strings("ingredients"))
                },
                cleanup.strings("categories")
            ).forEach { fix ->
                add(buildJsonObject {
                    put("id", fix.recipeId)
                    put("newName", fix.newName)
                    put("newCategory", fix.newCategory)
                })
            }
        }
        // How the assistant's answers are read: lenient JSON, then the same checks and tidying.
        val answers = input.getValue("answers").jsonObject
        putJsonObject("answers") {
            put("polish", polished(answers.string("polish")!!, recipe))
            put("polishTooShort", polished(answers.string("polishTooShort")!!, recipe))
            listOf("health", "healthOdd").forEach { key ->
                val health = decodeAiJson(RecipeHealthResultDto.serializer(), answers.string(key)!!)
                putJsonObject(key) {
                    put("level", runCatching { HealthColorLevel.valueOf(health.colorLevel.uppercase()) }.getOrDefault(HealthColorLevel.YELLOW).name)
                    put("description", health.description)
                }
            }
            val nutrition = decodeAiJson(RecipeNutritionResultDto.serializer(), answers.string("nutrition")!!)
            putJsonObject("nutrition") {
                put("caloriesPerServing", nutrition.caloriesPerServing)
                put("proteinGrams", nutrition.proteinGrams)
                put("carbsGrams", nutrition.carbsGrams)
                put("fatGrams", nutrition.fatGrams)
            }
            val filing = decodeAiJson(AiCleanupDto.serializer(), answers.string("filing")!!).assignmentsFor(setOf(1L, 2L), language)
            putJsonObject("filing") { filing.toSortedMap().forEach { (id, category) -> put(id.toString(), category) } }
        }
    }

    private fun analysisRecipe(item: JsonObject) = recipe(buildJsonObject {
        put("name", item.string("name"))
        put("servings", item.getValue("servings"))
        put("notes", "")
        putJsonArray("ingredientGroups") { add(buildJsonObject { put("name", JsonNull); put("ingredients", item.getValue("ingredients")) }) }
        putJsonArray("stepGroups") {}
    })

    private fun analyses(recipe: Recipe): JsonObject = buildJsonObject {
        put("name", recipe.name)
        val allergens = AllergenAnalysis.ofRecipe(recipe)
        putJsonObject("allergens") {
            Allergen.entries.filter { allergens.level(it) != AllergenLevel.FREE || allergens.traceCauses[it] != null }.forEach { allergen ->
                putJsonObject(allergen.name) {
                    put("level", allergens.level(allergen).name)
                    put("causes", JsonArray(allergens.causes[allergen].orEmpty().map { JsonPrimitive("${it.ingredient} ${it.level}${if (it.optional) " optional" else ""}") }))
                    put("traces", strings(allergens.traceCauses[allergen].orEmpty()))
                }
            }
            put("present", JsonArray(allergens.present.map { JsonPrimitive(it.name) }))
        }
        val carbs = CarbAnalysis.ofRecipe(recipe)
        putJsonObject("carbs") {
            put("items", JsonArray(carbs.items.map { JsonPrimitive("${it.name}: ${it.status} ${it.grams}${if (it.optional) " optional" else ""}") }))
            put("total", carbs.total)
            put("perServing", carbs.perServing)
            put("complete", carbs.complete)
        }
        val portions = FoodGroups.ofRecipe(recipe)
        putJsonObject("portions") {
            FoodGroup.entries.forEach { put(it.name, portions[it]) }
            put("otherCarbs", portions.otherCarbs)
            put("cookingOil", portions.cookingOil)
            put("kcal", portions.kcal)
        }
    }

    /** The polished recipe as the app would offer it, or the reason it is refused. */
    private fun polished(answer: String, recipe: Recipe): JsonObject = buildJsonObject {
        val result = runCatching { decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(recipe) }
        result.onFailure { put("error", it.message) }
        result.onSuccess { polished ->
            put("name", polished.name)
            put("notes", polished.notes)
            putJsonArray("ingredientGroups") {
                polished.ingredientGroups.forEach { group ->
                    add(buildJsonObject {
                        put("name", group.name)
                        putJsonArray("ingredients") {
                            group.ingredients.forEach {
                                add(buildJsonObject {
                                    put("name", it.name)
                                    put("quantity", it.quantity)
                                    put("unit", it.unit)
                                    put("optional", it.optional)
                                })
                            }
                        }
                    })
                }
            }
            putJsonArray("stepGroups") {
                polished.stepGroups.forEach { group ->
                    add(buildJsonObject {
                        put("name", group.name)
                        put("instructions", strings(group.instructions))
                    })
                }
            }
            put("changes", strings(polished.changes))
        }
    }

    private fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))
    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    private fun JsonObject.strings(key: String): List<String> = getValue(key).jsonArray.map { it.jsonPrimitive.content }

    private fun recipe(item: JsonObject) = Recipe(
        uid = "golden",
        recipeBookId = 1,
        recipeBookName = "",
        name = item.string("name")!!,
        categoryId = null,
        categoryName = null,
        difficulty = Difficulty.EASY,
        prepTimeMinutes = null,
        cookTimeMinutes = null,
        servings = item.getValue("servings").jsonPrimitive.int,
        notes = item.string("notes").orEmpty(),
        source = "",
        isFavorite = false,
        timesCooked = 0,
        createdAt = 0,
        updatedAt = 0,
        photos = emptyList(),
        ingredientGroups = item.getValue("ingredientGroups").jsonArray.map { group ->
            IngredientGroup(group.jsonObject.string("name"), group.jsonObject.getValue("ingredients").jsonArray.map {
                val ingredient = it.jsonObject
                Ingredient(
                    ingredient.string("name")!!,
                    (ingredient["quantity"] as? JsonPrimitive)?.doubleOrNull,
                    ingredient.string("unit"),
                    (ingredient["optional"] as? JsonPrimitive)?.booleanOrNull ?: false
                )
            })
        },
        stepGroups = item.getValue("stepGroups").jsonArray.map { group ->
            StepGroup(group.jsonObject.string("name"), group.jsonObject.strings("instructions"))
        },
        tags = emptyList(),
        utensils = emptyList()
    )
}
