package org.calamares.miga.ui.shoppinglist

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.ParsedShoppingEntry
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The quick add sheet of the widgets and of the "at the shop" view opens and adds what is typed. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "w411dp-h891dp-420dpi")
class QuickAddSheetTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the sheet opens and adds the typed item`() {
        var added = emptyList<ParsedShoppingEntry>()
        compose.setContent {
            MigaTheme(darkTheme = false) {
                QuickAddSheet(listName = "Weekly", usualItems = emptyList(), onAdd = { added = it }, onDismiss = {})
            }
        }
        compose.onNodeWithText(L10n.str(R.string.add_to_x, "Weekly")).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("Milk")
        compose.onNodeWithText(L10n.str(R.string.add)).performClick()
        compose.runOnIdle { assertEquals(listOf("Milk"), added.map { it.name }) }
    }
}
