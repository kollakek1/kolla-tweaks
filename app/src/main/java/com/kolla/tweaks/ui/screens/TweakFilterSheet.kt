package com.kolla.tweaks.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kolla.tweaks.feature.Backend
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.Risk
import com.kolla.tweaks.ui.AppUiState
import com.kolla.tweaks.ui.StatusFilter
import com.kolla.tweaks.ui.TweaksFilter
import com.kolla.tweaks.ui.components.KollaBottomSheet
import com.kolla.tweaks.ui.components.KollaFilterPill
import com.kolla.tweaks.ui.components.KollaPrimaryButtonFullWidth
import com.kolla.tweaks.ui.components.KollaSheetHeader
import com.kolla.tweaks.ui.components.KollaTextButton
import com.kolla.tweaks.ui.matchesFilter
import com.kolla.tweaks.ui.matchesQuery
import com.kolla.tweaks.ui.queryTokens
import com.kolla.tweaks.ui.riskLabel
import com.kolla.tweaks.ui.theme.KollaTheme

/**
 * Filter bottom sheet of the Tweaks hub (design.md §4.4).
 *
 * Edits a temporary draft inside the sheet; the list behind does not change until the sticky
 * «Показать N» button commits it. Status is single-select (tap again to clear), source and risk are
 * multi-select; groups combine with AND. When N = 0 the button is disabled and «Ничего не подходит»
 * appears under it.
 */
@Composable
fun TweakFilterSheet(
    committed: TweaksFilter,
    categoryId: String?,
    query: String,
    state: AppUiState,
    onCommit: (TweaksFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val m = KollaTheme.colors.material
    var draft by remember { mutableStateOf(committed) }

    val tokens = remember(query) { queryTokens(query) }
    val baseSpecs = remember(categoryId, tokens) {
        KollaCatalog.features.filter { spec ->
            (categoryId == null || spec.categoryId == categoryId) &&
                matchesQuery(spec, KollaCatalog.category(spec.categoryId)?.title.orEmpty(), tokens)
        }
    }
    val count = baseSpecs.count { spec -> matchesFilter(spec, state.cardUi(spec), draft) }

    KollaBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            KollaSheetHeader(
                title = "Фильтры",
                trailing = {
                    KollaTextButton(
                        text = "Сбросить",
                        onClick = { draft = TweaksFilter.NONE },
                        enabled = draft.isActive,
                    )
                },
            )
            FilterGroup(title = "Статус") {
                StatusFilter.entries.forEach { status ->
                    KollaFilterPill(
                        text = status.label,
                        selected = draft.status == status,
                        onClick = { draft = draft.toggleStatus(status) },
                        role = Role.Checkbox,
                    )
                }
            }
            FilterGroup(title = "Источник") {
                Backend.entries.forEach { backend ->
                    KollaFilterPill(
                        text = if (backend == Backend.ROOT) "Root" else "Vector",
                        selected = backend in draft.sources,
                        onClick = { draft = draft.toggleSource(backend) },
                        role = Role.Checkbox,
                    )
                }
            }
            FilterGroup(title = "Риск") {
                Risk.entries.forEach { risk ->
                    KollaFilterPill(
                        text = riskLabel(risk),
                        selected = risk in draft.risks,
                        onClick = { draft = draft.toggleRisk(risk) },
                        role = Role.Checkbox,
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp),
        ) {
            KollaPrimaryButtonFullWidth(
                text = "Показать $count",
                onClick = { onCommit(draft) },
                enabled = count > 0,
            )
            if (count == 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Ничего не подходит",
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(title: String, content: @Composable () -> Unit) {
    val m = KollaTheme.colors.material
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 6.dp, bottom = 2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = m.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            content()
        }
    }
}
