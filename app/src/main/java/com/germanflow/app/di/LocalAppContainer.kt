package com.germanflow.app.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel

/** Provided once at the root (GermanFlowApp) — screens read it for VM factories. */
val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("LocalAppContainer not provided — wrap the tree in GermanFlowApp()")
}

/**
 * ViewModel factory for manual DI: `val vm = remember { HomeViewModel(container) }`
 * wouldn't survive configuration changes; this scopes the VM to the
 * current NavBackStackEntry instead.
 */
@Composable
inline fun <reified VM : ViewModel> rememberVM(noinline create: () -> VM): VM =
    viewModel(factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    })
