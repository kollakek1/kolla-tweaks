package com.kolla.tweaks.ui

import com.kolla.tweaks.feature.Backend
import com.kolla.tweaks.feature.FeatureSpec
import com.kolla.tweaks.feature.Risk

/**
 * Pure search + filter logic of the Tweaks hub (design.md §4.4). No Android dependencies:
 * search normalization and token matching are unit-testable.
 */

/** `trim().lowercase().replace('ё', 'е')`. */
fun normalizeQuery(raw: String): String = raw.trim().lowercase().replace('ё', 'е')

/** Split the normalized query on whitespace; empty when the query is blank. */
fun queryTokens(raw: String): List<String> =
    normalizeQuery(raw).split(Regex("\\s+")).filter { it.isNotEmpty() }

fun riskLabel(risk: Risk): String = when (risk) {
    Risk.LOW -> "Низкий риск"
    Risk.MEDIUM -> "Средний риск"
    Risk.HIGH -> "Высокий риск"
}

fun riskShortLabel(risk: Risk): String = when (risk) {
    Risk.LOW -> "Низкий"
    Risk.MEDIUM -> "Средний"
    Risk.HIGH -> "Высокий"
}

/** «Root», «Vector» or «Root + Vector». */
fun sourceLabel(backends: Set<Backend>): String = when {
    Backend.ROOT in backends && Backend.VECTOR in backends -> "Root + Vector"
    Backend.VECTOR in backends -> "Vector"
    Backend.ROOT in backends -> "Root"
    else -> ""
}

/** One searchable string: title, summary, description, keywords, id, group, category, labels. */
fun FeatureSpec.searchHaystack(categoryTitle: String): String = normalizeQuery(
    listOf(
        title,
        summary,
        description,
        keywords.joinToString(" "),
        id,
        group,
        categoryTitle,
        sourceLabel(backends),
        riskLabel(risk),
    ).joinToString(" "),
)

/** Every token must be contained in the haystack (AND across tokens). */
fun matchesQuery(spec: FeatureSpec, categoryTitle: String, tokens: List<String>): Boolean {
    if (tokens.isEmpty()) return true
    val haystack = spec.searchHaystack(categoryTitle)
    return tokens.all { haystack.contains(it) }
}

/** Status filter maps onto the single visible status chip of a card. */
fun matchesStatus(status: StatusFilter, status2: TweakStatus): Boolean = when (status) {
    StatusFilter.ENABLED -> status2 == TweakStatus.APPLIED
    StatusFilter.PENDING -> status2 == TweakStatus.NEEDS_RESTART
    StatusFilter.DIRTY -> status2 == TweakStatus.DRAFT_DIRTY
    StatusFilter.ERROR -> status2 == TweakStatus.ERROR
    StatusFilter.UNAVAILABLE -> status2 == TweakStatus.UNAVAILABLE
}

/**
 * Applies the filter draft: AND across groups, OR inside the multi-select groups.
 * [card] supplies the derived status chip; pass null for tweaks the engine does not know yet.
 */
fun matchesFilter(spec: FeatureSpec, card: TweakCardUi?, filter: TweaksFilter): Boolean {
    if (!filter.isActive) return true
    filter.status?.let { status ->
        if (card == null || !matchesStatus(status, card.status)) return false
    }
    if (filter.sources.isNotEmpty() && spec.backends.none { it in filter.sources }) return false
    if (filter.risks.isNotEmpty() && spec.risk !in filter.risks) return false
    return true
}

/** A removable active-filter chip above the result list. */
data class ActiveFilterChip(val label: String, val remove: TweaksFilter)

/** Summarizes active filters as removable chips in a stable order: status, sources, risks. */
fun activeFilterChips(filter: TweaksFilter): List<ActiveFilterChip> = buildList {
    filter.status?.let { add(ActiveFilterChip(it.label, filter.copy(status = null))) }
    filter.sources.sortedBy { it.ordinal }.forEach { backend ->
        add(ActiveFilterChip(if (backend == Backend.ROOT) "Root" else "Vector", filter.copy(sources = filter.sources - backend)))
    }
    filter.risks.sortedBy { it.ordinal }.forEach { risk ->
        add(ActiveFilterChip(riskLabel(risk), filter.copy(risks = filter.risks - risk)))
    }
}

/** Full pipeline for one category (or all when [categoryId] is null): category → query → filter. */
fun queryTweaks(
    specs: List<FeatureSpec>,
    categoryTitle: (FeatureSpec) -> String,
    categoryId: String?,
    query: String,
    filter: TweaksFilter,
    cardFor: (FeatureSpec) -> TweakCardUi?,
): List<FeatureSpec> {
    val tokens = queryTokens(query)
    return specs.filter { spec ->
        (categoryId == null || spec.categoryId == categoryId) &&
            matchesQuery(spec, categoryTitle(spec), tokens) &&
            matchesFilter(spec, cardFor(spec), filter)
    }
}
