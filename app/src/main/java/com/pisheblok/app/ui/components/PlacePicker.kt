package com.pisheblok.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pisheblok.app.R
import com.pisheblok.app.data.model.Section

/** Место хранения в плоском виде: id + полный путь «Кухня › Холодильник › Полка». */
data class PlaceOption(
    val id: String,
    val path: String,
    val section: Section,
)

/**
 * Выбор места: сначала секция (еда / химия), потом путь.
 * Нужен, когда покупка возвращается на склад, а прежнее место неизвестно
 * или удалено.
 */
@Composable
fun PlacePickerDialog(
    title: String,
    subtitle: String?,
    places: List<PlaceOption>,
    initialSection: Section,
    onDismiss: () -> Unit,
    onPick: (PlaceOption) -> Unit,
) {
    val sections = remember(places) { places.map { it.section }.distinct() }
    var picked by remember { mutableStateOf(if (initialSection in sections) initialSection else sections.firstOrNull() ?: initialSection) }
    val visible = places.filter { it.section == picked }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (sections.size > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        sections.forEach { s ->
                            FilterChip(
                                selected = picked == s,
                                onClick = { picked = s },
                                label = {
                                    Text(
                                        stringResource(
                                            if (s == Section.FOOD) R.string.tab_food else R.string.tab_chem
                                        )
                                    )
                                },
                            )
                        }
                    }
                }
                if (visible.isEmpty()) {
                    Text(
                        stringResource(R.string.pick_place_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .padding(top = 8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(visible, key = { it.id }) { place ->
                            Text(
                                place.path,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(place) }
                                    .padding(vertical = 12.dp),
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
