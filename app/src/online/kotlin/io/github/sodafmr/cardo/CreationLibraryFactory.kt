package io.github.sodafmr.cardo

import io.github.sodafmr.cardo.creations.CreationLibrary
import io.github.sodafmr.cardo.creations.Creations

/** Cardo keeps small apps. Cardo Offline has its own version of this file. */
internal fun createCreationLibrary(app: CardoApp): CreationLibrary? = Creations(app)
