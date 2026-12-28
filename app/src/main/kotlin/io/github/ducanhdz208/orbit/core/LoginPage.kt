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

    /** The address without anything personal, for the technical log. */
    fun plain(url: String): String {
        val uri = parse(url) ?: return "?"
        val path = uri.path.orEmpty().split('/').take(3).joinToString("/") { part -> if (part.any(Char::isDigit) || part.length > 24) "#" else part }
        return "${uri.host}$path"
    }

    /** What follows the path may hold characters that a strict reader refuses. */
    private fun parse(url: String): URI? = runCatching { URI(url.substringBefore('?').substringBefore('#')) }.getOrNull()
}
