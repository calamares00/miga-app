package org.calamares.miga.data.ai

import org.calamares.miga.AppLocale
import org.calamares.miga.data.model.RecipeCategories

/** JSON format of every prompt that produces a full recipe; decoded into RecipeVisionResultDto. */
internal const val RECIPE_JSON_FORMAT = """{
  "name": "the dish's name as in a cookbook (Ternera a la jardinera), first letter in capitals; never a sentence or social media caption around it (greetings, 'today I show you', opinions), emojis, hashtags or @mentions",
  "categoryName": "string or null",
  "difficulty": "EASY" | "MEDIUM" | "HARD",
  "prepTimeMinutes": whole number of minutes or null,
  "cookTimeMinutes": whole number of minutes or null,
  "servings": whole number,
  "notes": "string",
  "source": "string",
  "ingredientGroups": [ { "name": "string or null", "ingredients": [ { "name": "string", "quantity": number or null, "unit": "string or null", "optional": true or false } ] } ],
  "stepGroups": [ { "name": "string or null", "instructions": ["string", ...] } ],
  "tags": ["string", ...],
  "origin": "place or cuisine it comes from (a country, region or city such as Mexico, Córdoba or Japan), only when the recipe or its source clearly says so or it is a well-known dish of that place; otherwise null",
  "originCountry": "ISO 3166-1 alpha-2 code of the origin's country (MX, ES, JP...) or null",
  "optionalIngredients": "rule: an ingredient the recipe says can be left out (optional, if you like, for garnish) has optional true, and that note is not written in its name",
  "recipeTips": [ { "category": "TECHNIQUES" | "PRESERVING" | "LEFTOVERS" | "SUBSTITUTIONS" | "SAFETY" | "BAKING" | "TIME_SAVING" | "KITCHEN", "title": "a few words", "body": "the tip in 1 to 3 sentences" } ] - this recipe's own tips and tricks as the source gives them (how to keep, freeze, adapt or serve it, what to watch out for); [] when it gives none,
  "faq": [ { "question": "string", "answer": "short answer" } ] - questions and answers about this recipe that the source gives (often "Frequently asked questions"); [] when it gives none; never invent tips or questions,
  "utensils": ["appliance or special equipment the recipe needs (oven, air fryer, food processor, pressure cooker...), named as the appliance itself in singular: never one of its parts or accessories (Thermomix, not its bowl or blade), its model, size or adjectives; never basics every kitchen has such as knife, scissors, pot, pan, bowl, tray, mould or fridge", ...]
}"""

/**
 * Added to the prompts that TRANSCRIBE a recipe (a page, a post, a video, photos): what importing
 * thousands of recipes showed that goes wrong, namely steps cut short, ingredients that only the
 * steps name, impossible servings, categories copied from the site and unsafe preserves.
 */
internal const val RECIPE_SOURCE_RULES = """
How to write the recipe down:
- Steps: keep all that the cook needs, to the very end of the recipe: every action, time, temperature,
  amount, resting time and warning. When a step has several paragraphs, all of them count: never keep
  only the first one and never summarise. A short heading ("Sealing the chicken") is not a step on its
  own: join it to the text it introduces.
- Ingredients: list every one, with the quantity and unit given. Include those that only the steps
  name (water, salt, oil for frying, butter for the mould), with the amount the steps give or null. For
  a range ("200-300 g") use the middle value. An ingredient used in two parts of the dish (the dough
  and the filling) goes in the group of each part, with its own amount.
- Check the ingredients against the steps. When they disagree (butter in one and oil in the other, 100 ml
  and half a litre), write what the rest of the recipe makes clear; if nothing does, keep the list's and
  say it in "notes" in one sentence. Correct a misprint only when the recipe itself shows the right value
  ("bake at 18 °C" after preheating to 180 °C).
- "servings": how many people it serves, as the source says; for things made by the piece (muffins,
  biscuits, croquettes), the number of pieces when it is given. When the source does not say it, or its
  number is impossible for the amounts (a whole cake for 2), work it out from the total amount of food and
  say in "notes" that the servings are estimated, with the source's number if it had one.
- Times: only those the source gives. When it gives just a total, put in "cookTimeMinutes" the cooking the
  steps state and the rest in "prepTimeMinutes"; if they state none, the whole total goes in "prepTimeMinutes".
- Never make up what is missing. When a part of the dish is explained elsewhere (a dough or a sauce from
  another recipe), say it in "notes". A list of links to several recipes, a menu or a buying guide is
  not a recipe.
- Category: judge by the dish itself, its main ingredient and how it is eaten; never copy the source's
  category or section.
- Safety: leave out advice to keep vegetables, mushrooms, legumes, meat, fish, or garlic or herbs in oil in
  home-made jars or bottles at room temperature; say instead that it keeps in the fridge for a few days
  or in the freezer. Never leave out a safety warning.
- Do not write in the notes, tips or tags that the dish suits people with diabetes, coeliac disease or
  any other illness, nor that it is "gluten-free"; names of ingredients such as "gluten-free flour" stay."""

/** One tip in the answers of the prompts that import a link (see TIP_INSTEAD_OF_RECIPE). */
private const val TIP_JSON = """{"category": "TECHNIQUES" | "PRESERVING" | "LEFTOVERS" | "SUBSTITUTIONS" | "SAFETY" | "BAKING" | "TIME_SAVING" | "KITCHEN", "title": "short title of the tip", "body": "the tip itself in 1 to 4 clear sentences, with the useful details (times, amounts)", "keywords": ["2 to 5 ingredients, techniques or tools it is about", ...]}"""

/**
 * Added to the prompts that import a link (a page, a post, a video): what was shared may be a
 * cooking tip rather than a recipe, and then the tip is returned instead (see ImportedTip).
 */
internal const val TIP_INSTEAD_OF_RECIPE = """
If the content is not a recipe but a cooking tip or trick (a technique, how to keep, choose or
prepare an ingredient, a kitchen hack, how to fix a mistake, how to improve or adapt a dish in
general), do not make up a recipe: return instead only this JSON object, written in the same
language as the rest of your answer must be. An article that explains how to make a dish better,
healthier or easier without giving its list of ingredients with quantities is a tip, even if it
names some ingredients; a recipe has its ingredients and steps.
{"name": "", "tip": $TIP_JSON}
When there is a recipe and the content also gives cooking tips that are useful beyond this recipe
(how to peel prawns quickly, how to keep garlic from burning, how to store the leftovers), add to
the recipe's JSON object "tips": [$TIP_JSON, ...] with at most 3 of them; advice that only matters
for this recipe goes in its "recipeTips" instead. Leave "tips" out when there are none."""


/** Language the AI must write in: the app's, "es" or "en". */
internal fun appLanguageCode(): String = if (AppLocale.locale().language == "es") "es" else "en"

internal fun appLanguageName(code: String = appLanguageCode()): String = if (code == "es") "Spanish" else "English"

/** Appended to prompts that GENERATE text so the model answers in the app language. */
internal fun outputLanguageInstruction(): String =
    "\n\nWrite every text in the response (names, descriptions, steps, notes...) in ${appLanguageName()}."

/**
 * Appended to prompts that TRANSCRIBE an existing recipe (photo, web page): the recipe is stored
 * in the app language and translated when the original is in another language. Spelled out with
 * care because the rest of the prompt is in English, which some models took as the language to
 * answer in.
 */
internal fun transcriptionLanguageInstruction(): String {
    val language = appLanguageName()
    return "\n\nLANGUAGE (mandatory): the user reads the app in $language. Write every text value of the JSON " +
        "(name, category, ingredients, units, steps, notes, tags and utensils) in $language, even though these " +
        "instructions are in English. If the original is already in $language, transcribe it as is, without " +
        "translating anything; if it is in another language, translate all of it naturally into $language. " +
        "Do not change quantities or the \"difficulty\" values."
}

/** Added when a recipe came back in another language; see completeInAppLanguage. */
internal fun languageCorrectionInstruction(wrong: String): String {
    val language = appLanguageName()
    return "\n\nIMPORTANT: a previous answer to this request was written in ${appLanguageName(wrong)}, which is wrong. " +
        "Write the whole recipe in $language: every name, ingredient, unit, step, note and tag."
}

/** The categories and kitchen equipment the user already has, offered to the model to reuse. */
data class KnownLabels(val categories: List<String>, val equipment: List<String>) {
    companion object {
        val NONE = KnownLabels(emptyList(), emptyList())
    }
}

private const val MAX_KNOWN_LABELS = 80

/**
 * Asks the model to pick the user's existing category and equipment when one fits, so recipes are
 * filed where the user expects and near duplicates ("Postre" next to "Postres") are not created.
 */
internal fun knownLabelsInstruction(known: KnownLabels): String = buildString {
    if (known.categories.isNotEmpty()) {
        append("\n\nThe user already has these recipe categories: ")
        append(known.categories.take(MAX_KNOWN_LABELS).joinToString(", ") { name ->
            val description = RecipeCategories.named(name)?.description("en")
            if (description != null) "\"$name\" ($description)" else "\"$name\""
        })
        append(". A category says only the kind of dish (cuisines, diets and occasions are tags). For \"categoryName\" use the one that best fits the recipe, written exactly as above; only if none fits at all, propose a short new category.")
    }
    if (known.equipment.isNotEmpty()) {
        append("\n\nThe user already has this kitchen equipment: ")
        append(known.equipment.take(MAX_KNOWN_LABELS).joinToString(", ") { "\"$it\"" })
        append(". In \"utensils\" use these names, written exactly as above, for the equipment they cover; add a new name only for equipment none of them covers.")
    }
}
