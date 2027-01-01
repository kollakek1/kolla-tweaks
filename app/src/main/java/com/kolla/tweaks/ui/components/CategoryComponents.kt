package com.kolla.tweaks.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kolla.tweaks.feature.CategorySpec
import com.kolla.tweaks.ui.theme.CAT_ROOT_TOOLS
import com.kolla.tweaks.ui.theme.KollaMono
import com.kolla.tweaks.ui.theme.KollaMotion
import com.kolla.tweaks.ui.theme.KollaTheme
import com.kolla.tweaks.ui.theme.LocalMotionEnabled
import com.kolla.tweaks.ui.theme.Onest
import com.kolla.tweaks.ui.theme.kollaPressScale

/**
 * Category components (design.md §4.3): overview card, chips row, section header, the Root tools
 * tile and the shared section header with an optional «Все твики →» link.
 */

/** Section header row: title `titleMedium`, optional mono count, optional trailing link (48 dp touch). */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    countText: String? = null,
    linkLabel: String? = null,
    onLinkClick: (() -> Unit)? = null,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = m.onSurface,
        )
        if (!countText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = countText,
                style = KollaMono.meta,
                color = m.onSurfaceVariant,
            )
        }
        Spacer(Modifier.weight(1f))
        if (linkLabel != null && onLinkClick != null) {
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClickLabel = linkLabel,
                        onClick = onLinkClick,
                    )
                    .padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = linkLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = m.primary,
                )
                Spacer(Modifier.width(3.dp))
                Icon(
                    imageVector = KollaIcons.ArrowForward,
                    contentDescription = null,
                    tint = m.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** 3 dp rounded progress bar of a category card, animated for 240 ms (skipped with reduced motion). */
@Composable
fun CategoryProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val target = fraction.coerceIn(0f, 1f)
    val motion = LocalMotionEnabled.current
    val animated = if (motion) {
        animateFloatAsState(targetValue = target, animationSpec = KollaMotion.standardTween(), label = "categoryProgress").value
    } else {
        target
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(50))
            .background(colors.extended.track),
    ) {
        if (animated > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(m.primary),
            )
        }
    }
}

/**
 * Category card (Home grid and Tweaks overview): 20 dp radius, `surfaceContainerLow`, hairline,
 * 34 dp family tile, chevron, title, «N из M включено» and a 3 dp progress bar pinned at the bottom.
 * When [totalCount] is 0 it shows «Скоро» and no bar.
 */
@Composable
fun CategoryOverviewCard(
    categoryId: String,
    title: String,
    enabledCount: Int,
    totalCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier
            .kollaPressScale(interaction, KollaMotion.PressScale)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, radius = 24.dp),
                role = Role.Button,
                onClick = onClick,
            ),
        shape = shape,
        color = m.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.line),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 93.dp)
                .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                FamilyTile(categoryId = categoryId, size = 34.dp)
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = KollaIcons.ChevronRight,
                    contentDescription = null,
                    tint = m.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .padding(top = 1.dp, end = 2.dp)
                        .size(16.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = Onest,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    letterSpacing = (-0.15).sp,
                ),
                color = m.onSurface,
                maxLines = 2,
            )
            Spacer(Modifier.height(3.dp))
            if (totalCount <= 0) {
                Text(
                    text = "Скоро",
                    style = TextStyle(
                        fontFamily = Onest,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    ),
                    color = m.onSurfaceVariant,
                )
            } else {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = m.onSurface)) {
                            append(enabledCount.coerceAtLeast(0).toString())
                        }
                        append(" из $totalCount включено")
                    },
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
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(8.dp))
                CategoryProgressBar(fraction = enabledCount.toFloat() / totalCount.toFloat())
            }
        }
    }
}

/** One cell of [CategoryGrid]. */
data class CategoryGridItem(
    val categoryId: String,
    val title: String,
    val enabledCount: Int,
    val totalCount: Int,
)

/**
 * Responsive grid of [CategoryOverviewCard]s: 2 columns on compact phones, 4 columns when the
 * content is at least 560 dp wide, 1 column when the font scale is 1.3 or higher. Cards of one row
 * share the height of the tallest card, progress bars align at the bottom.
 */
@Composable
fun CategoryGrid(
    items: List<CategoryGridItem>,
    onCategoryClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = when {
            fontScale >= 1.3f -> 1
            maxWidth >= 560.dp -> 4
            else -> 2
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            items.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    rowItems.forEach { item ->
                        CategoryOverviewCard(
                            categoryId = item.categoryId,
                            title = item.title,
                            enabledCount = item.enabledCount,
                            totalCount = item.totalCount,
                            onClick = { onCategoryClick(item.categoryId) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Horizontal category chips of the Tweaks hub: `Обзор` + registry categories sorted by `order`.
 * Chips keep working while a search query is active so results can be narrowed to one category.
 */
@Composable
fun CategoryChipsRow(
    categories: List<CategorySpec>,
    selectedCategoryId: String?,
    overviewSelected: Boolean,
    onSelectOverview: () -> Unit,
    onSelectCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KollaTheme.colors
    val sorted = remember(categories) { categories.sortedBy { it.order } }
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        item(key = "overview") {
            KollaFilterPill(
                text = "Обзор",
                selected = overviewSelected,
                onClick = onSelectOverview,
                role = Role.Tab,
            )
        }
        items(items = sorted, key = { it.id }) { category ->
            val selected = selectedCategoryId == category.id
            KollaFilterPill(
                text = category.title,
                selected = selected,
                onClick = { onSelectCategory(category.id) },
                leadingDotColor = if (selected) null else colors.family(category.id).accent,
                role = Role.Tab,
            )
        }
    }
}

/** Group / result header inside a list: optional 20 dp glyph, title, trailing mono-like count. */
@Composable
fun CategorySectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    countText: String? = null,
    icon: ImageVector? = null,
    iconTint: androidx.compose.ui.graphics.Color? = null,
) {
    val colors = KollaTheme.colors
    val m = colors.material
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint ?: m.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = m.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (!countText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = countText,
                style = MaterialTheme.typography.labelSmall,
                color = m.onSurfaceVariant,
            )
        }
    }
}

/**
 * Full-width Root-инструменты tile (Home and Tweaks → Обзор): ember family tile, title, subtitle
 * and chevron. Opens the pushed Root tools screen.
 */
@Composable
fun RootToolsTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "Fullscreen AOD · перезапуски · проверка root",
) {
    val colors = KollaTheme.colors
    val m = colors.material
    val ext = colors.extended
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .kollaPressScale(interaction, KollaMotion.PressScale)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, radius = 24.dp),
                role = Role.Button,
                onClick = onClick,
            ),
        shape = shape,
        color = m.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.line),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 11.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FamilyTile(categoryId = CAT_ROOT_TOOLS, size = 34.dp)
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Root-инструменты",
                    style = TextStyle(
                        fontFamily = Onest,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        letterSpacing = (-0.15).sp,
                    ),
                    color = m.onSurface,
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
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = KollaIcons.ChevronRight,
                contentDescription = null,
                tint = m.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
