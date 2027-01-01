package com.kolla.tweaks.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.ui.AppUiState
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.KollaTab
import com.kolla.tweaks.ui.SystemPane
import com.kolla.tweaks.ui.TweakStatus
import com.kolla.tweaks.ui.TweaksFilter
import com.kolla.tweaks.ui.activeFilterChips
import com.kolla.tweaks.ui.components.BannerTone
import com.kolla.tweaks.ui.components.CategoryChipsRow
import com.kolla.tweaks.ui.components.CategoryGrid
import com.kolla.tweaks.ui.components.CategoryGridItem
import com.kolla.tweaks.ui.components.CategorySectionHeader
import com.kolla.tweaks.ui.components.EmptyState
import com.kolla.tweaks.ui.components.FamilyTile
import com.kolla.tweaks.ui.components.FeatureToggleCard
import com.kolla.tweaks.ui.components.KollaCircleIconButton
import com.kolla.tweaks.ui.components.KollaRemovableChip
import com.kolla.tweaks.ui.components.KollaSearchField
import com.kolla.tweaks.ui.components.KollaTextButton
import com.kolla.tweaks.ui.components.KollaTopBar
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.RootToolsTile
import com.kolla.tweaks.ui.components.SectionHeader
import com.kolla.tweaks.ui.components.StatusBanner
import com.kolla.tweaks.ui.components.TweakCardActions
import com.kolla.tweaks.ui.components.categoryIcon
import com.kolla.tweaks.ui.queryTokens
import com.kolla.tweaks.ui.queryTweaks
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.tweakCount

/**
 * Wires a [FeatureToggleCard] to [AppViewModel]. Public so other screens that reuse the card
 * (Root-инструменты → Fullscreen AOD) behave identically.
 */
fun tweakCardActions(vm: AppViewModel, spec: FeatureSpec): TweakCardActions = TweakCardActions(
    onToggleExpanded = { vm.toggleExpanded(spec.id) },
    onToggleEnabled = { enabled -> vm.setEnabled(spec.id, enabled) },
    onDraftChange = { config -> vm.setDraft(spec.id, config) },
    onResetDraft = { vm.resetDraft(spec.id) },
    onApplyDraft = { vm.applyDraft(spec.id) },
    onRollback = { vm.rollback(spec.id) },
    onRetryApply = { vm.setEnabled(spec.id, true) },
    onOpenJournal = { vm.openSystem(pane = SystemPane.JOURNAL, journalTweakId = spec.id) },
    onUnavailableCta = { vm.onUnavailableAction(spec.id) },
    onRefresh = vm::refresh,
    onOpenSystem = { vm.openSystem(focusPrereq = true) },
    onRestart = { target -> vm.restartTarget(target) },
    onColdReboot = { vm.coldReboot() },
)

/**
 * Tweaks tab (dock destination 2).
 *
 * Fixed chrome: top bar with filter button (+ active-group badge), safe-mode strip, search field
 * and category chips. The list below switches between:
 * - overview (category cards + Root tools + full catalog) when no category and no query/filter;
 * - one category grouped by `spec.group`;
 * - search/filter results grouped by category and group, with removable filter chips and empty
 *   states (search empty / filter empty / prepared category).
 */
@Composable
fun TweakHubScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val engine = state.engine
    val nav = state.nav
    val tweaksNav = nav.tweaks
    val categoryId = tweaksNav.categoryId
    val query = tweaksNav.query
    val filter = tweaksNav.filter
    val tokens = remember(query) { queryTokens(query) }
    val showingResults = tokens.isNotEmpty() || filter.isActive
    val colors = KollaTheme.colors
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val categories = remember { KollaCatalog.categories.sortedBy { it.order } }

    // Home search shortcut: focus the field and show the keyboard once per tick.
    LaunchedEffect(nav.focusSearchTick) {
        if (nav.focusSearchTick > 0 && nav.tab == KollaTab.TWEAKS) {
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }
    // Re-tapping the active «Твики» dock tab scrolls the list to top.
    LaunchedEffect(nav.tabReselectTick) {
        if (nav.tabReselectTick > 0 && nav.tab == KollaTab.TWEAKS) {
            runCatching { listState.animateScrollToItem(0) }
        }
    }

    val results: List<FeatureSpec> = if (showingResults) {
        queryTweaks(
            specs = KollaCatalog.features,
            categoryTitle = { spec -> KollaCatalog.category(spec.categoryId)?.title.orEmpty() },
            categoryId = categoryId,
            query = query,
            filter = filter,
            cardFor = { spec -> state.cardUi(spec) },
        )
    } else {
        emptyList()
    }

    // «Включено» в счётчиках категорий: переключатель включён и твик доступен прямо сейчас
    // (совпадает с прогрессом карточек категорий и подзаголовком экрана).
    fun enabledOf(specs: List<FeatureSpec>): Int = specs.count { spec ->
        val fs = engine.features[spec.id]
        fs != null && fs.enabled && fs.unavailable == null
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            KollaTopBar(
                title = "Твики",
                subtitle = tweaksSubtitle(state),
                actions = {
                    KollaCircleIconButton(
                        icon = KollaIcons.Filter,
                        contentDescription = "Фильтры",
                        onClick = { vm.setFilterSheetOpen(true) },
                        badgeCount = filter.activeGroupCount,
                    )
                },
            )
            if (engine.safeMode) {
                StatusBanner(
                    tone = BannerTone.WARNING,
                    icon = KollaIcons.Rollback,
                    title = "Безопасный режим включён",
                    body = "Применение твиков заблокировано. Твики остаются выключенными.",
                    actionLabel = "Выйти из безопасного режима",
                    onAction = { vm.setSafeMode(false) },
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 6.dp),
                )
            }
            KollaSearchField(
                value = query,
                onValueChange = vm::setTweaksQuery,
                focusRequester = focusRequester,
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .padding(top = 2.dp, bottom = 4.dp),
            )
            CategoryChipsRow(
                categories = categories,
                selectedCategoryId = categoryId,
                overviewSelected = categoryId == null && query.isBlank(),
                onSelectOverview = {
                    vm.setTweaksCategory(null)
                    vm.setTweaksQuery("")
                    vm.clearTweaksFilters()
                },
                onSelectCategory = { id -> vm.setTweaksCategory(id) },
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp),
            ) {
                when {
                    showingResults -> {
                        if (results.isEmpty()) {
                            item(key = "results_empty") {
                                ResultsEmptyState(
                                    query = query,
                                    filter = filter,
                                    onClearFilters = vm::clearTweaksFilters,
                                    onClearSearch = { vm.setTweaksQuery("") },
                                )
                            }
                        } else {
                            item(key = "results_header") {
                                ResultsHeader(
                                    count = results.size,
                                    categoryTitle = categoryId?.let { KollaCatalog.category(it)?.title },
                                    filter = filter,
                                    onRemoveFilter = vm::setTweaksFilter,
                                    onClearFilters = vm::clearTweaksFilters,
                                )
                            }
                            val globalSearch = categoryId == null
                            val grouped = results.groupBy { it.categoryId }
                            categories.filter { it.id in grouped }.forEach { category ->
                                val specsInCategory = grouped.getValue(category.id)
                                val showGroupHeaders = !globalSearch ||
                                    specsInCategory.map { it.group }.distinct().size > 1
                                if (globalSearch) {
                                    item(key = "res_cat_${category.id}") {
                                        CategorySectionHeader(
                                            title = category.title,
                                            icon = categoryIcon(category.id),
                                            iconTint = colors.family(category.id).accent,
                                            modifier = Modifier
                                                .padding(horizontal = 20.dp)
                                                .padding(top = 8.dp),
                                        )
                                    }
                                }
                                specsInCategory.groupBy { it.group }.forEach { (group, groupSpecs) ->
                                    if (showGroupHeaders) {
                                        item(key = "res_grp_${category.id}_$group") {
                                            CategorySectionHeader(
                                                title = group,
                                                countText = "${enabledOf(groupSpecs)} из ${groupSpecs.size}",
                                                modifier = Modifier
                                                    .padding(horizontal = 20.dp)
                                                    .padding(top = if (globalSearch) 0.dp else 6.dp),
                                            )
                                        }
                                    }
                                    items(groupSpecs, key = { "res_item_${it.id}" }) { spec ->
                                        FeatureToggleCard(
                                            ui = state.cardUi(spec),
                                            actions = tweakCardActions(vm, spec),
                                            modifier = Modifier
                                                .padding(horizontal = 20.dp)
                                                .padding(bottom = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    categoryId != null -> {
                        val specs = KollaCatalog.featuresIn(categoryId)
                        if (specs.isEmpty()) {
                            // Prepared category: registered, but no tweak is connected and verified yet.
                            item(key = "prepared_$categoryId") {
                                EmptyState(
                                    leading = { FamilyTile(categoryId = categoryId, size = 64.dp) },
                                    title = "Раздел готов",
                                    body = "Твики этого раздела появятся, когда будут подключены и проверены.",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 24.dp),
                                )
                            }
                        } else {
                            specs.groupBy { it.group }.forEach { (group, groupSpecs) ->
                                item(key = "cat_grp_${categoryId}_$group") {
                                    CategorySectionHeader(
                                        title = group,
                                        countText = "${enabledOf(groupSpecs)} из ${groupSpecs.size}",
                                        modifier = Modifier
                                            .padding(horizontal = 20.dp)
                                            .padding(top = 4.dp),
                                    )
                                }
                                items(groupSpecs, key = { "cat_item_${it.id}" }) { spec ->
                                    FeatureToggleCard(
                                        ui = state.cardUi(spec),
                                        actions = tweakCardActions(vm, spec),
                                        modifier = Modifier
                                            .padding(horizontal = 20.dp)
                                            .padding(bottom = 8.dp),
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        // Overview: category cards, Root tools tile and the whole catalog by category.
                        item(key = "overview_grid") {
                            val items = categories.map { category ->
                                val specs = KollaCatalog.featuresIn(category.id)
                                CategoryGridItem(
                                    categoryId = category.id,
                                    title = category.title,
                                    enabledCount = enabledOf(specs),
                                    totalCount = specs.size,
                                )
                            }
                            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                                CategoryGrid(
                                    items = items,
                                    onCategoryClick = { id -> vm.setTweaksCategory(id) },
                                )
                                Spacer(Modifier.height(9.dp))
                                RootToolsTile(onClick = vm::openRootTools)
                            }
                        }
                        item(key = "overview_all_header") {
                            Column(
                                modifier = Modifier
                                    .padding(horizontal = 20.dp)
                                    .padding(top = 12.dp),
                            ) {
                                SectionHeader(
                                    title = "Все твики",
                                    countText = tweakCount(KollaCatalog.features.size),
                                )
                            }
                        }
                        categories.forEach { category ->
                            val specs = KollaCatalog.featuresIn(category.id)
                            if (specs.isNotEmpty()) {
                                item(key = "ov_cat_${category.id}") {
                                    CategorySectionHeader(
                                        title = category.title,
                                        icon = categoryIcon(category.id),
                                        iconTint = colors.family(category.id).accent,
                                        countText = "${enabledOf(specs)} из ${specs.size}",
                                        modifier = Modifier
                                            .padding(horizontal = 20.dp)
                                            .padding(top = 8.dp),
                                    )
                                }
                                items(specs, key = { "ov_item_${it.id}" }) { spec ->
                                    FeatureToggleCard(
                                        ui = state.cardUi(spec),
                                        actions = tweakCardActions(vm, spec),
                                        modifier = Modifier
                                            .padding(horizontal = 20.dp)
                                            .padding(bottom = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.filterSheetOpen) {
            TweakFilterSheet(
                committed = filter,
                categoryId = categoryId,
                query = query,
                state = state,
                onCommit = { committed ->
                    vm.setTweaksFilter(committed)
                    vm.setFilterSheetOpen(false)
                },
                onDismiss = { vm.setFilterSheetOpen(false) },
            )
        }
    }
}

private fun tweaksSubtitle(state: AppUiState): String {
    val engine = state.engine
    val total = KollaCatalog.features.size
    val enabled = KollaCatalog.features.count { spec ->
        val fs = engine.features[spec.id]
        fs != null && fs.enabled && fs.unavailable == null
    }
    return "$enabled из $total включено"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultsHeader(
    count: Int,
    categoryTitle: String?,
    filter: TweaksFilter,
    onRemoveFilter: (TweaksFilter) -> Unit,
    onClearFilters: () -> Unit,
) {
    val m = KollaTheme.colors.material
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "НАЙДЕНО: $count",
                style = KollaMono.eyebrow.copy(fontSize = 9.5.sp, letterSpacing = 1.0.sp),
                color = m.onSurfaceVariant,
            )
            if (categoryTitle != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "· в разделе «$categoryTitle»",
                    style = MaterialTheme.typography.bodySmall,
                    color = m.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (filter.isActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Фильтры: ${filter.activeGroupCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = m.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                KollaTextButton(text = "Сбросить фильтры", onClick = onClearFilters)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                activeFilterChips(filter).forEach { chip ->
                    KollaRemovableChip(
                        text = chip.label,
                        onRemove = { onRemoveFilter(chip.remove) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultsEmptyState(
    query: String,
    filter: TweaksFilter,
    onClearFilters: () -> Unit,
    onClearSearch: () -> Unit,
) {
    val filtersActive = filter.isActive
    val body = if (filtersActive && query.isBlank()) {
        "Ни один твик не подходит под выбранные фильтры. Сбросьте фильтры или измените запрос."
    } else {
        "Попробуйте „AOD“, „остров“ или „стекло“ — или сбросьте фильтры."
    }
    EmptyState(
        icon = KollaIcons.Search,
        title = "Ничего не найдено",
        body = body,
        actionLabel = if (filtersActive) "Сбросить фильтры" else null,
        onAction = if (filtersActive) onClearFilters else null,
        secondaryLabel = if (query.isNotBlank()) "Очистить поиск" else null,
        onSecondary = if (query.isNotBlank()) onClearSearch else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
    )
}
