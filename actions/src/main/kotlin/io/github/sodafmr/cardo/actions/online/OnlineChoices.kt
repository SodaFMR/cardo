package io.github.sodafmr.cardo.actions.online

import android.content.Context
import android.content.SharedPreferences
import io.github.sodafmr.cardo.net.NetChoices
import io.github.sodafmr.cardo.net.NetMode

/**
 * What the user decided about the internet. Undecided until they say so, and anything that cannot be read is OFFLINE.
 * The hosts are the ones the user was told about: a version of Cardo that adds one has to ask again.
 */
class OnlineChoices(context: Context) : NetChoices {
    private val saved: SharedPreferences = context.getSharedPreferences("online", Context.MODE_PRIVATE)

    override val mode: NetMode?
        get() = when (val name = saved.all[MODE]) {
            null -> null
            else -> NetMode.entries.firstOrNull { it.name == name } ?: NetMode.OFFLINE
        }

    override fun accepts(host: String): Boolean = host in (saved.all[HOSTS] as? Set<*>).orEmpty()

    /** From the settings, or the answer to Cardo's question. [hosts] are the ones shown next to it. Saved before it returns. */
    fun decide(mode: NetMode, hosts: Set<String>) {
        saved.edit().putString(MODE, mode.name).putStringSet(HOSTS, if (mode == NetMode.OFFLINE) emptySet() else hosts).commit()
    }

    private companion object {
        const val MODE = "mode"
        const val HOSTS = "hosts"
    }
}
