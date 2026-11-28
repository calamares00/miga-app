package org.calamares.miga.widget

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.calamares.miga.L10n
import org.calamares.miga.MainActivity
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.data.model.ColorTheme
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.ShoppingSections
import org.calamares.miga.data.model.ThemeMode
import org.calamares.miga.data.share.ShoppingIntents
import org.calamares.miga.ui.shoppinglist.QuickAddSheet
import org.calamares.miga.ui.theme.MigaTheme

/**
 * "Add to the shopping list" over the home screen (the widgets' + button): a sheet with the add
 * field, without opening the app. With the app lock on, it opens the app instead, which asks for it.
 */
class QuickAddActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MigaApp
        val settings = app.settingsRepository
        val shopping = app.repository.shopping
        setContent {
            val locked by settings.observeBiometricLockEnabled().collectAsStateWithLifecycle(initialValue = null)
            val themeMode by settings.observeThemeMode().collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val colorTheme by settings.observeColorTheme().collectAsStateWithLifecycle(initialValue = ColorTheme.DEFAULT)
            val listName by remember {
                combine(shopping.observeShoppingLists(), settings.observeShoppingListUid()) { lists, uid ->
                    lists.firstOrNull { it.uid == uid }?.name ?: L10n.str(R.string.shopping)
                }
            }.collectAsStateWithLifecycle(initialValue = L10n.str(R.string.shopping))
            val usualItems by remember {
                combine(shopping.observeShoppingHistory(), shopping.observeShoppingList()) { history, groups -> ShoppingSections.usualItems(history, groups) }
            }.collectAsStateWithLifecycle(initialValue = emptyList())
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            when (locked) {
                null -> Unit
                true -> LaunchedEffect(Unit) {
                    startActivity(
                        Intent(this@QuickAddActivity, MainActivity::class.java)
                            .setAction(ShoppingIntents.ACTION_QUICK_ADD)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                    finish()
                }
                false -> MigaTheme(darkTheme = dark, colorTheme = colorTheme) {
                    QuickAddSheet(
                        listName = listName,
                        usualItems = usualItems,
                        onAdd = { entries ->
                            lifecycleScope.launch {
                                shopping.addShoppingListEntries(entries.map { Ingredient(it.name, it.quantity, it.unit) })
                                val message = if (entries.size == 1) L10n.str(R.string.added_x, entries.single().name) else L10n.str(R.string.added_x_items, entries.size)
                                Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                                finish()
                            }
                        },
                        onDismiss = { finish() }
                    )
                }
            }
        }
    }
}
