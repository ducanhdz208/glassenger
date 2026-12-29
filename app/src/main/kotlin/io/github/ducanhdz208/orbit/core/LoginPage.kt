package io.github.ducanhdz208.orbit.core

import java.net.URI

/** Reads addresses of Facebook's login page. */
object LoginPage {

    /** Where Facebook still asks something. The login may look complete there, but is not. */
    private val questions = setOf(
        "login", "login.php", "checkpoint", "two_step_verification", "two_factor", "auth_platform", "recover", "reg", "r.php",
        "consent", "privacy", "cookie", "confirmemail.php", "c", "x", "help", "policies", "legal", "ajax", "dialog", "device-based",
    )

    /** Whether a page of Facebook is one that only somebody who is logged in gets to see. */
    fun hasArrived(url: String): Boolean {
        val uri = parse(url) ?: return false
        // In some countries and networks Facebook moves people to web.facebook.com, or to the page for phones.
        val host = uri.host ?: return false
        if (uri.scheme != "https" || host != "facebook.com" && !host.endsWith(".facebook.com")) return false
        val first = uri.path.orEmpty().trim('/').substringBefore('/').lowercase()
        return first !in questions
    }

    /** Hosts that belong to Facebook / Meta's own login and verification flow. */
    private val allowedHosts = listOf("facebook.com", "meta.com", "messenger.com")

    /** Whether [url] should stay inside the login WebView instead of opening an external browser. */
    fun mayStay(url: String): Boolean {
        val uri = parse(url) ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme == "https" && allowedHosts.any { host == it || host.endsWith(".$it") }
    }

    /** Parses and merges `Cookie` header strings from Facebook subdomains without dropping valid values. */
    fun cookies(vararg headers: String?): Map<String, String> {
        val merged = LinkedHashMap<String, String>()
        for (header in headers) {
            if (header.isNullOrBlank()) continue
            for (entry in header.split(';')) {
                val pair = entry.trim().split('=', limit = 2)
                if (pair.size != 2) continue
                val name = pair[0].trim()
                val value = pair[1].trim()
                if (name.isNotEmpty() && value.isNotEmpty()) merged[name] = value
            }
        }
        return merged
    }

    /** The address without anything personal, for the technical log. */
    fun plain(url: String): String {
        val uri = parse(url) ?: return "?"
        val path = uri.path.orEmpty().split('/').take(3).joinToString("/") { part -> if (part.any(Char::isDigit) || part.length > 24) "#" else part }
        return "${uri.host}$path"
    }

    /** What follows the path may hold characters that a strict reader refuses. */
    private fun parse(url: String): URI? = runCatching { URI(url.substringBefore('?').substringBefore('#')) }.getOrNull()
}
