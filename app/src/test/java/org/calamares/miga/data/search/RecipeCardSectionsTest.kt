package org.calamares.miga.data.search

import org.calamares.miga.data.export.IngredientDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ingredient sections read from the recipe card of the page, as recipe blogs write them. */
class RecipeCardSectionsTest {

    private fun jsonLd(vararg lines: String) =
        """<script type="application/ld+json">{"@context":"https://schema.org","@type":"Recipe","name":"Pollo tikka masala",
        "recipeIngredient":[${lines.joinToString(",") { "\"$it\"" }}],"recipeInstructions":["Marina el pollo.","Haz la salsa."]}</script>"""

    @Test
    fun `WPZOOM sections become ingredient groups`() {
        // As cocinaconcoqui.com writes them: the section titles are list items too.
        val html = jsonLd("600g de pollo", "1cp de sal", "1 cebolla", "1cp de sal") + """
            <div class="recipe-card-ingredients"><h3 class="ingredients-title">Ingredientes</h3><ul class="ingredients-list">
            <li class="ingredient-item ingredient-item-group"><strong class="ingredient-item-group-title"></strong><strong>Para marinar el pollo:</strong></li>
            <li class="ingredient-item"><p><span class="wpzoom-rcb-ingredient-name">600g de pollo</span></p></li>
            <li class="ingredient-item"><p><span class="wpzoom-rcb-ingredient-name">1cp de sal</span></p></li>
            <li class="ingredient-item ingredient-item-group"><strong>Para la salsa:</strong></li>
            <li class="ingredient-item"><p><span class="wpzoom-rcb-ingredient-name">1 cebolla</span></p></li>
            <li class="ingredient-item"><p><span class="wpzoom-rcb-ingredient-name">1cp de sal</span></p></li>
            </ul></div><div class="recipe-card-directions"><ul><li>Marina el pollo.</li></ul></div>
        """
        val groups = SchemaOrgRecipe.parse(html, "https://example.com/tikka")!!.recipe.ingredientGroups
        assertEquals(listOf("Para marinar el pollo", "Para la salsa"), groups.map { it.name })
        assertEquals(listOf(listOf("pollo", "sal"), listOf("cebolla", "sal")), groups.map { group -> group.ingredients.map { it.name } })
    }

    @Test
    fun `WP Recipe Maker sections after a main list`() {
        val html = jsonLd("2 huevos", "100 g de azúcar", "200 ml de nata") + """
            <div class="wprm-recipe-ingredients-container"><h3 class="wprm-recipe-header">Ingredientes</h3>
            <div class="wprm-recipe-ingredient-group"><ul><li class="wprm-recipe-ingredient">2 huevos</li><li class="wprm-recipe-ingredient">100 g de azúcar</li></ul></div>
            <div class="wprm-recipe-ingredient-group"><h4 class="wprm-recipe-group-name">Para la cobertura</h4><ul><li class="wprm-recipe-ingredient">200 ml de nata</li></ul></div>
            </div><div class="wprm-recipe-instructions-container"></div>
        """
        val groups = SchemaOrgRecipe.parse(html, "https://example.com/tarta")!!.recipe.ingredientGroups
        assertEquals(listOf(null, "Para la cobertura"), groups.map { it.name })
        assertEquals(listOf(2, 1), groups.map { it.ingredients.size })
    }

    @Test
    fun `a card that does not match the list, or has no sections, changes nothing`() {
        val ingredients = listOf(IngredientDto("pollo", 600.0, "g"), IngredientDto("sal", null, null))
        val other = """<div class="recipe-card-ingredients"><ul><li class="ingredient-item ingredient-item-group"><strong>Salsa:</strong></li>
            <li class="ingredient-item">600 g de pollo</li><li class="ingredient-item">sal</li><li class="ingredient-item">agua</li></ul></div>"""
        assertNull(RecipeCardSections.ingredientGroups(other, ingredients))
        val titleOnly = """<div class="recipe-card-ingredients"><h3>Para 4 personas:</h3><ul><li>600 g de pollo</li><li>sal</li></ul></div>"""
        assertNull(RecipeCardSections.ingredientGroups(titleOnly, ingredients))
        assertNull(RecipeCardSections.ingredientGroups("<p>Sin tarjeta</p>", ingredients))
    }
}
