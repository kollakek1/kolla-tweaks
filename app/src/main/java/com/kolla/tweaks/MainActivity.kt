package com.kolla.tweaks

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kolla.tweaks.ui.AppViewModel
import com.kolla.tweaks.ui.KollaRoot
import com.kolla.tweaks.ui.theme.KollaTheme

/**
 * Single activity host: edge-to-edge, theme mode from [AppViewModel.themeMode], the shell
 * [KollaRoot], and an ON_RESUME hook that asks the ViewModel to reconcile (debounced to 1.5 s).
 */
class MainActivity : ComponentActivity() {
    private val appViewModel: AppViewModel by viewModels { AppViewModel.factory(application) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) appViewModel.onAppResume()
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            KollaTheme(themeMode = themeMode) {
                KollaRoot(vm = appViewModel)
            }
        }
    }
}
