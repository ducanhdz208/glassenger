package io.github.ducanhdz208.glassenger.core

import java.net.URL

/** An installed app, or a file that wants to take its place. [signers] sign it now, [history] has those of before as well. */
data class Stamp(val name: String, val code: Long, val signers: Set<String> = emptySet(), val history: Set<String> = emptySet())

/** What Glassenger takes from outside: where a new version may come from, which file may replace it, and what may be opened as a picture. */
object Trust {

    private val HOST = Regex("[a-z0-9.-]+")

    /**
     * Whether a new version may be fetched from [address], or from where that sends on to. GitHub keeps its downloads on hosts of its
     * own under githubusercontent.com and has moved them before, so any of those will do: a list of today's would leave every
     * installed Glassenger without updates on the day it changes. [server] is where releases are looked for, which the trial build has on
     * the computer.
     */
    fun mayLoad(address: String, server: String): Boolean {
        val to = runCatching { URL(address) }.getOrNull() ?: return false
        val host = to.host.lowercase()
        // Another reader of addresses may see another host in one that is written oddly.
        if (to.userInfo != null || !HOST.matches(host)) return false
        val stand = URL(server)
        if (to.protocol == stand.protocol && host == stand.host.lowercase() && to.port == stand.port) return true
        return to.protocol == "https" && (to.port == -1 || to.port == 443) && (host == "github.com" || host.endsWith(".githubusercontent.com"))
    }

    /**
     * Why [next] must not be installed over [installed], or null when it may. Android checks the key itself when it installs. So
     * where a phone does not tell who has signed a file, that is left to Android: refusing would end updates on that phone for good.
     */
    fun refusal(installed: Stamp, next: Stamp): String? = when {
        next.name != installed.name -> "another app"
        next.code <= installed.code -> "not a newer version"
        installed.signers.isEmpty() || next.signers.isEmpty() -> null
        !(next.signers + next.history).containsAll(installed.signers) -> "signed with another key"
        else -> null
    }

    /**
     * Whether the picture of a message may be fetched from [address], which somebody else has chosen. A file on this phone is none of
     * theirs to name. [madeUp] is for the trial builds, whose people have their pictures in files.
     */
    fun mayShow(address: String, madeUp: Boolean): Boolean = address.startsWith("https://") || madeUp && address.startsWith("file://")
}
