package com.kolla.tweaks.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kolla.tweaks.ui.components.GlobalOperationOverlay
import com.kolla.tweaks.ui.components.KollaBackdrop
import com.kolla.tweaks.ui.components.KollaConfirmDialog
import com.kolla.tweaks.ui.components.KollaDock
import com.kolla.tweaks.ui.components.KollaSnackbarHost
import com.kolla.tweaks.ui.screens.HomeScreen
import com.kolla.tweaks.ui.screens.RollbackScreen
import com.kolla.tweaks.ui.screens.RootToolsScreen
import com.kolla.tweaks.ui.screens.SettingsScreen
import com.kolla.tweaks.ui.screens.SystemScreen
import com.kolla.tweaks.ui.screens.TweakHubScreen
import com.kolla.tweaks.ui.theme.KollaTheme

private const val ROUTE_ROOT_TOOLS = "root_tools"
private const val TAB_PREFIX = "tab:"

/**
 * Application shell: backdrop, 5 dock tabs + the pushed Root-инструменты route, dock fade,
 * snackbar host above the dock, global confirmation dialog and blocking operation overlay.
 *
 * Navigation is plain state in [AppUiState.nav] (no navigation-compose):
 * - dock tap → `selectTab` (re-tap scrolls the active list to top),
 * - `rootTools = true` → pushed screen with slide-from-end, back pops it,
 * - dialog / sheet / search / category / journal-filter back precedence lives in [AppViewModel.handleBack].
 *
 * Tab content is centered with a max width of 640 dp; the dock is centered with the same max width.
 */
@Composable
fun KollaRoot(vm: AppViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val nav = state.nav
    val rootTools = nav.rootTools
    val routeKey = if (rootTools) ROUTE_ROOT_TOOLS else TAB_PREFIX + nav.tab.name

    // One snackbar at a time; a newer message cancels and replaces the older one.
    val message = state.snackbar
    LaunchedEffect(message?.id) {
        val current = message ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = current.text,
            actionLabel = current.actionLabel,
            withDismissAction = current.actionLabel == null,
            duration = if (current.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        // Action first: onSnackbarAction reads the message from state and clears it itself.
        if (result == SnackbarResult.ActionPerformed) vm.onSnackbarAction(current.id)
        vm.consumeMessage(current.id)
    }

    BackHandler(enabled = state.canHandleBack) { vm.handleBack() }

    val errors = state.engine.features.values.count { it.error != null || it.rollbackFailed }
    val rollbackFailed = state.engine.features.values.any { it.rollbackFailed }
    val colors = KollaTheme.colors

    KollaBackdrop(modifier = modifier.fillMaxSize()) {
        // ---- Content: dock tabs or the pushed Root tools route (fade for tabs, slide for pushed).
        AnimatedContent(
            targetState = routeKey,
            transitionSpec = {
                val base = when {
                    targetState == ROUTE_ROOT_TOOLS ->
                        (slideInHorizontally(animationSpec = tween(280)) { full -> full } + fadeIn(tween(160))) togetherWith
                            fadeOut(tween(160))
                    initialState == ROUTE_ROOT_TOOLS -> {
                        // Pop: the pushed screen slides out to the end while the tab fades back in below it.
                        (fadeIn(tween(160)) togetherWith
                            (slideOutHorizontally(animationSpec = tween(240)) { full -> full } + fadeOut(tween(160)))).apply {
                            targetContentZIndex = -1f
                        }
                    }
                    else -> fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                }
                base.using(SizeTransform(clip = false))
            },
            label = "kollaRoute",
        ) { key ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxSize(),
                ) {
                    if (key == ROUTE_ROOT_TOOLS) {
                        RootToolsScreen(vm)
                    } else {
                        when (key.removePrefix(TAB_PREFIX)) {
                            KollaTab.HOME.name -> HomeScreen(vm)
                            KollaTab.TWEAKS.name -> TweakHubScreen(vm)
                            KollaTab.ROLLBACK.name -> RollbackScreen(vm)
                            KollaTab.SYSTEM.name -> SystemScreen(vm)
                            KollaTab.SETTINGS.name -> SettingsScreen(vm)
                            else -> HomeScreen(vm)
                        }
                    }
                }
            }
        }

        // ---- Fade of list content behind the floating dock (non-interactive overlay).
        if (!rootTools) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(128.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.5f to colors.material.background.copy(alpha = 0.72f),
                            1f to colors.material.background,
                        ),
                    ),
            )
            KollaDock(
                selected = nav.tab,
                onSelect = vm::selectTab,
                rollbackErrorCount = errors,
                rollbackFailed = rollbackFailed,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 640.dp),
            )
        }

        // ---- Snackbar host above the dock (or above the navigation bar on the pushed route).
        KollaSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = if (rootTools) 16.dp else 90.dp)
                .widthIn(max = 560.dp),
        )

        // ---- Blocking overlay for restarts / reboots / global operations.
        GlobalOperationOverlay(op = state.overlay)

        // ---- Confirmation dialog (custom Dialog window; back/outside = cancel).
        state.confirm?.let { request ->
            KollaConfirmDialog(
                request = request,
                onConfirm = vm::confirmPending,
                onDismiss = vm::dismissConfirm,
            )
        }
    }
}
