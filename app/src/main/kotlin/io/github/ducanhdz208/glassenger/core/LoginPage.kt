package io.github.ducanhdz208.glassenger.core

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.util.Locale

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

    private val curlCookieFlag = Regex("""(?:-b|--cookie)\s+\$?(['"])(.*?)\1""", RegexOption.DOT_MATCHES_ALL)
    private val curlCookieHeader = Regex("""(?:-H|--header)\s+\$?(['"])\s*cookie\s*:\s*(.*?)\1""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val cookieHeaderLine = Regex("""^\s*cookie\s*:\s*(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

    /** Viewport meta content that forces desktop layout width (1024px) scaled cleanly to a phone of [widthDp] dp. */
    fun desktopViewport(widthDp: Int): String {
        val scale = if (widthDp <= 0) 0.35f else (widthDp / 1024f).coerceIn(0.25f, 1f)
        return String.format(Locale.US, "width=1024, initial-scale=%.2f, minimum-scale=0.25, maximum-scale=3.0, user-scalable=yes", scale)
    }

    /** Parses cookies pasted as JSON, cURL, HTTP headers, DevTools table TSV, Netscape cookies.txt, or `k=v` lines. */
    fun parseCookiesInput(raw: String): Map<String, String> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyMap()
        if (text.startsWith("{")) {
            val decoded = runCatching { Json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), text) }.getOrNull()
            if (decoded != null) return decoded.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
        }
        if (text.startsWith("[")) {
            val items = runCatching { Json.parseToJsonElement(text) as? JsonArray }.getOrNull()
            if (items != null) {
                val parsed = LinkedHashMap<String, String>()
                for (item in items) {
                    val obj = item as? JsonObject ?: continue
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val value = obj["value"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (name.isNotEmpty() && value.isNotEmpty()) parsed[name] = value
                }
                if (parsed.isNotEmpty()) return parsed
            }
        }
        curlCookieFlag.find(text)?.groupValues?.get(2)?.let { return cookies(it) }
        curlCookieHeader.find(text)?.groupValues?.get(2)?.let { return cookies(it) }
        cookieHeaderLine.find(text)?.groupValues?.get(1)?.let { return cookies(it) }
        if ('\t' in text) {
            val parsed = LinkedHashMap<String, String>()
            for (line in text.lineSequence()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val cols = trimmed.split('\t')
                val (name, value) = when {
                    cols.size >= 7 && (cols[1].equals("TRUE", true) || cols[1].equals("FALSE", true)) -> cols[5].trim() to cols[6].trim()
                    cols.size >= 2 -> cols[0].trim() to cols[1].trim()
                    else -> continue
                }
                if (name.isNotEmpty() && value.isNotEmpty()) parsed[name] = value
            }
            if (parsed.isNotEmpty()) return parsed
        }
        return cookies(*text.lines().toTypedArray())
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
