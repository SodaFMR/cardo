package io.github.sodafmr.cardo.ui

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.sodafmr.cardo.creations.CreationLibrary
import io.github.sodafmr.cardo.creations.Creations
import io.github.sodafmr.cardo.creations.ui.CreationsPlace

/** The screens of the creations. Cardo Offline has its own version of this file. */
internal fun NavGraphBuilder.creationScreens(library: CreationLibrary, onBack: () -> Unit) {
    composable(Routes.CREATIONS) { CreationsPlace(library as Creations, onBack) }
}
