package io.github.sodafmr.cardo

import io.github.sodafmr.cardo.net.NetChoices
import io.github.sodafmr.cardo.net.NoOnlineServices
import io.github.sodafmr.cardo.net.OnlineServices

/** Cardo Offline: there is no network code in this app. */
@Suppress("UNUSED_PARAMETER")
internal fun createOnlineServices(choices: NetChoices, version: String): OnlineServices = NoOnlineServices
