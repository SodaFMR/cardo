package io.github.sodafmr.cardo

import io.github.sodafmr.cardo.net.AnswerServices
import io.github.sodafmr.cardo.net.NetChoices
import io.github.sodafmr.cardo.net.OnlineServices

/** Cardo: answers from the public services the user accepted. Cardo Offline has its own version of this file. */
internal fun createOnlineServices(choices: NetChoices, version: String): OnlineServices = AnswerServices(choices, version)
