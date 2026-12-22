package io.github.sodafmr.cardo

import io.github.sodafmr.cardo.ai.CardoAi
import io.github.sodafmr.cardo.ai.YourAi

/** Cardo: the account the user connects, if they do. Cardo Offline has its own version of this file. */
internal fun createYourAi(app: CardoApp): YourAi? = CardoAi(app)
