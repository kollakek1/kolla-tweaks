package com.kolla.tweaks.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kolla.tweaks.feature.KollaCatalog
import com.kolla.tweaks.feature.RestartTarget
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.TweakCardUi
import com.kolla.tweaks.ui.TweakStatus
import com.kolla.tweaks.ui.components.BannerTone
import com.kolla.tweaks.ui.components.CategoryGrid
import com.kolla.tweaks.ui.components.CategoryGridItem
import com.kolla.tweaks.ui.components.FamilyTile
import com.kolla.tweaks.ui.components.HomeTopBar
import com.kolla.tweaks.ui.components.KollaIcons
import com.kolla.tweaks.ui.components.RootToolsTile
import com.kolla.tweaks.ui.components.SectionHeader
import com.kolla.tweaks.ui.components.SourceBadge
import com.kolla.tweaks.ui.components.StatusBanner
import com.kolla.tweaks.ui.components.StatusChip
import com.kolla.tweaks.ui.components.SystemPulseCard
import com.kolla.tweaks.ui.components.SystemPulseCounts
import com.kolla.tweaks.ui.components.SystemPulseUi
import com.kolla.tweaks.ui.formatTime
import com.kolla.tweaks.ui.pendingTweaksPhrase
import com.kolla.tweaks.ui.restartTargetShort
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.Onest

/**
 * Home tab (dock destination 1).
 *
 * Order: Home top bar → System Pulse hero → safe-mode / root-missing / pending-restart banners →
 * categories grid → Root-инструменты tile → «Активные» list. Lists end with 112 dp bottom padding
 * so content scrolls under the floating dock fade.
 */
@Composable
fun HomeScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val engine = state.engine
    val system = engine.system
    val pending = engine.pendingRestarts

    val counts = SystemPulseCounts(
        enabledCount = engine.features.values.count { it.enabled },
        pendingRestarts = pending.size,
        errors = engine.features.values.count { it.error != null || it.rollbackFailed },
        restorePointCount = engine.restorePoints.size,
        lastRestoreAt = engine.restorePoints.maxOfOrNull { it.timestamp },
        safeMode = engine.safeMode,
    )
    // Keeps «Проверено сейчас» honest: after 60 s the pill switches to «Проверено 18:42».
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(20_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    val pulse = SystemPulseUi.from(system, counts, now = nowMs)
    val subtitle = listOf(system.deviceModel, system.osVersion)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
        .takeIf { it.isNotBlank() }

    val categoryItems = KollaCatalog.categories
        .sortedBy { it.order }
        .map { category ->
            val specs = KollaCatalog.featuresIn(category.id)
            val enabled = specs.count { spec ->
                val fs = engine.features[spec.id]
                fs != null && fs.enabled && fs.unavailable == null
            }
            CategoryGridItem(
                categoryId = category.id,
                title = category.title,
                enabledCount = enabled,
                totalCount = specs.size,
            )
        }

    val activeSpecs = KollaCatalog.features.filter { spec ->
        engine.features[spec.id]?.enabled == true
    }

    Column(modifier = modifier.fillMaxSize()) {
        HomeTopBar(
            subtitle = subtitle,
            refreshing = system.checking || system.checkedAt == null,
            onSearch = vm::openTweaksSearch,
            onRefresh = vm::refresh,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 112.dp),
        ) {
            item(key = "pulse") {
                SystemPulseCard(
                    ui = pulse,
                    onRootClick = { vm.openSystem(focusPrereq = true) },
                    onVectorClick = { vm.openSystem() },
                    onRollbackClick = vm::openRollback,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 2.dp),
                )
            }

            item(key = "banners") {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Safe mode strip (the hero also switches to the safe-mode state).
                    if (engine.safeMode) {
                        StatusBanner(
                            tone = BannerTone.WARNING,
                            icon = KollaIcons.Rollback,
                            title = "Безопасный режим включён",
                            body = "Применение твиков заблокировано. Твики остаются выключенными.",
                            actionLabel = "Выйти из безопасного режима",
                            onAction = { vm.setSafeMode(false) },
                        )
                    }
                    // Root missing: guidance banner (only after the first check has completed).
                    if (system.checkedAt != null && !system.rootActive && !engine.safeMode) {
                        StatusBanner(
                            tone = BannerTone.WARNING,
                            icon = KollaIcons.Root,
                            title = "Root не активен",
                            body = "Запустите временный Root и выдайте доступ com.kolla.tweaks в KernelSU Manager.",
                            actionLabel = "Проверить снова",
                            onAction = vm::refresh,
                            secondaryLabel = "Как включить Root",
                            onSecondary = { vm.openSystem(focusPrereq = true) },
                        )
                    }
                    // Pending restarts: one target → restart directly, several → show all in Rollback.
                    if (!engine.safeMode && pending.isNotEmpty()) {
                        val targets = pending.mapNotNull { it.pendingRestart }.distinct()
                        val titles = pending.mapNotNull { KollaCatalog.feature(it.id)?.title }
                        val single = targets.singleOrNull()
                        val bodyText = buildString {
                            if (targets.isNotEmpty()) {
                                append(targets.joinToString(", ") { restartTargetShort(it) })
                            }
                            if (titles.isNotEmpty()) {
                                if (isNotEmpty()) append(" · ")
                                append(titles.take(2).joinToString(", "))
                                if (titles.size > 2) append(" и ещё ${titles.size - 2}")
                            }
                        }
                        StatusBanner(
                            tone = BannerTone.WARNING,
                            icon = KollaIcons.Restart,
                            title = pendingTweaksPhrase(pending.size),
                            body = bodyText,
                            actionLabel = when {
                                single == null -> "Показать все"
                                single == RestartTarget.SOFT_REBOOT -> "Перезагрузить"
                                else -> "Перезапустить"
                            },
                            onAction = {
                                if (single != null) vm.restartTarget(single) else vm.openRollback()
                            },
                            actionProminent = true,
                        )
                    }
                }
            }

            item(key = "categories") {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .padding(top = 14.dp),
                ) {
                    SectionHeader(
                        title = "Категории",
                        linkLabel = "Все твики",
                        onLinkClick = { vm.openTweaks() },
                    )
                    CategoryGrid(
                        items = categoryItems,
                        onCategoryClick = { categoryId -> vm.openTweaks(categoryId = categoryId) },
                    )
                    Spacer(Modifier.height(9.dp))
                    RootToolsTile(onClick = vm::openRootTools)
                }
            }

            if (activeSpecs.isNotEmpty()) {
                item(key = "active_header") {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .padding(top = 12.dp),
                    ) {
                        SectionHeader(
                            title = "Активные",
                            countText = activeSpecs.size.toString(),
                            linkLabel = "Откат",
                            onLinkClick = vm::openRollback,
                        )
                    }
                }
                item(key = "active_list") {
                    ActiveTweaksGroup(
                        cards = activeSpecs.map { state.cardUi(it) },
                        onOpen = vm::openTweaksForFeature,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }
    }
}

/** Grouped «Активные» list: compact rows with family tile, title, subtitle, source + status chips. */
@Composable
private fun ActiveTweaksGroup(
    cards: List<TweakCardUi>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = m.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.line),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            cards.forEachIndexed { index, card ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 62.dp),
                        thickness = 1.dp,
                        color = ext.line,
                    )
                }
                ActiveTweakRow(card = card, onClick = { onOpen(card.spec.id) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveTweakRow(card: TweakCardUi, onClick: () -> Unit) {
    val colors = KollaTheme.colors
    val m = colors.material
    val interaction = remember { MutableInteractionSource() }
    val categoryTitle = KollaCatalog.category(card.spec.categoryId)?.title.orEmpty()
    val detail = when {
        card.status == TweakStatus.ERROR -> "ошибка применения"
        card.pendingRestart == RestartTarget.SOFT_REBOOT -> "ждёт мягкой перезагрузки"
        card.pendingRestart != null -> "ждёт ${restartTargetShort(card.pendingRestart)}"
        card.status == TweakStatus.UNAVAILABLE -> "конфигурация сохранена"
        card.status == TweakStatus.APPLYING -> "применяется…"
        card.status == TweakStatus.ROLLING_BACK -> "откат…"
        card.verifiedAt != null -> "включён в ${formatTime(card.verifiedAt)}"
        else -> "включён"
    }
    val subtitle = if (categoryTitle.isNotBlank()) "$categoryTitle · $detail" else detail
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, radius = 20.dp),
                role = Role.Button,
                onClickLabel = "Открыть твик ${card.spec.title}",
                onClick = onClick,
            )
            .padding(start = 11.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FamilyTile(categoryId = card.spec.categoryId, size = 34.dp)
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = card.spec.title,
                style = TextStyle(
                    fontFamily = Onest,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    lineHeight = 17.sp,
                    letterSpacing = (-0.1).sp,
                ),
                color = m.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                style = TextStyle(
                    fontFamily = Onest,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                ),
                color = m.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SourceBadge(card.spec.backends)
                StatusChip(card.status)
            }
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = KollaIcons.ChevronRight,
            contentDescription = null,
            tint = m.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp),
        )
    }
}
