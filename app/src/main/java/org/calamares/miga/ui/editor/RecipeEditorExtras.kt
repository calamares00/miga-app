package org.calamares.miga.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.RecipeFaq
import org.calamares.miga.data.model.RecipeTip

/** The recipe's own tips: a title and a text each. */
@Composable
internal fun TipsEditor(tips: List<RecipeTip>, onChange: (Int, RecipeTip) -> Unit, onRemove: (Int) -> Unit, onAdd: () -> Unit) {
    Section(title = L10n.str(R.string.editor_recipe_tips)) {
        Text(L10n.str(R.string.editor_recipe_tips_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        tips.forEachIndexed { index, tip ->
            ExtraCard(onRemove = { onRemove(index) }, removeLabel = L10n.str(R.string.editor_remove_tip)) {
                OutlinedTextField(
                    value = tip.title,
                    onValueChange = { onChange(index, tip.copy(title = it)) },
                    label = { Text(L10n.str(R.string.editor_tip_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tip.body,
                    onValueChange = { onChange(index, tip.copy(body = it)) },
                    label = { Text(L10n.str(R.string.editor_tip_body)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        AddButton(L10n.str(R.string.editor_add_tip), onAdd)
    }
}

/** The recipe's frequently asked questions: a question and its answer each. */
@Composable
internal fun FaqEditor(faq: List<RecipeFaq>, onChange: (Int, RecipeFaq) -> Unit, onRemove: (Int) -> Unit, onAdd: () -> Unit) {
    Section(title = L10n.str(R.string.recipe_faq_title)) {
        faq.forEachIndexed { index, item ->
            ExtraCard(onRemove = { onRemove(index) }, removeLabel = L10n.str(R.string.editor_remove_question)) {
                OutlinedTextField(
                    value = item.question,
                    onValueChange = { onChange(index, item.copy(question = it)) },
                    label = { Text(L10n.str(R.string.editor_faq_question)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = item.answer,
                    onValueChange = { onChange(index, item.copy(answer = it)) },
                    label = { Text(L10n.str(R.string.editor_faq_answer)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        AddButton(L10n.str(R.string.editor_add_question), onAdd)
    }
}

@Composable
private fun ExtraCard(onRemove: () -> Unit, removeLabel: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = removeLabel) }
        }
    }
}

@Composable
private fun AddButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(label, modifier = Modifier.padding(start = 6.dp))
    }
}
