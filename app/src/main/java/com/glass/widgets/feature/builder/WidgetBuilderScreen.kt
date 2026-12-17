package com.glass.widgets.feature.builder

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/**
 * Widget Builder : constructeur de widgets sans programmation.
 * [layoutId] = null → nouvelle composition (galerie de modèles de départ).
 */
@Composable
fun WidgetBuilderScreen(layoutId: Long?, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val vm: BuilderViewModel = viewModel(
        key = "builder:${layoutId ?: "new"}",
        factory = viewModelFactory { initializer { BuilderViewModel.factory(context, layoutId) } },
    )
    BuilderContent(vm, onBack)
}
