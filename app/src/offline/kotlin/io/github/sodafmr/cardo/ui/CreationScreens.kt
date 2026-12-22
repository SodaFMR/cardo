package io.github.sodafmr.cardo.ui

import androidx.navigation.NavGraphBuilder
import io.github.sodafmr.cardo.creations.CreationLibrary

/** Cardo Offline has no creations, and never gets here. */
@Suppress("UNUSED_PARAMETER", "UnusedReceiverParameter")
internal fun NavGraphBuilder.creationScreens(library: CreationLibrary, onBack: () -> Unit) = Unit
