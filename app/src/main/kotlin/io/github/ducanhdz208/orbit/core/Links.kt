package io.github.ducanhdz208.orbit.core

/** What can be tapped in the words of a message: addresses of the web and of e-mail, and telephone numbers. */
object Links {
    data class Hit(val range: IntRange, val target: String)

    private val web = Regex("(?i)(?<![\\p{L}\\p{N}@._-])(?:https?://|www\\.)[^\\s<>\"]+")

    /** Without anything before it, only with an ending that is seldom the end of a sentence. */
    private val bare = Regex("(?i)(?<![\\p{L}\\p{N}@._/-])(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+(?:com|net|org|vn|io|dev|app|edu|gov|info|tv|gg|xyz|shop|site|online|me|co|ly)(?![\\p{L}\\p{N}@_-])(?:/[^\\s<>\"]*)?")
    private val mail = Regex("(?i)(?<![\\p{L}\\p{N}._%+-])[a-z0-9][a-z0-9._%+-]*@(?:[a-z0-9-]+\\.)+[a-z]{2,}(?![\\p{L}\\p{N}])")

    /** Begins with + or 0, in groups with one sign between them. */
    private val phone = Regex("(?<![\\p{L}\\p{N}+/.,:#-])(?:\\+\\d{1,3}(?:[ .-]?\\(?\\d{1,4}\\)?)(?:[ .-]?\\d{2,4}){1,4}|\\(?0\\d{2,}\\)?(?:[ .-]?\\d{2,4}){0,4})(?![\\p{L}\\p{N}/:]|[.,-]\\d)")

    /** Whether a tap may hand this to another app. A card leads where its sender wants, also to a page of an app that nobody meant to open. */
    fun mayOpen(target: String): Boolean = target.substringBefore(':', "").lowercase() in setOf("http", "https", "mailto", "tel")

    private val facebook = Regex("(?i)https://(?:[a-z0-9-]+\\.)*facebook\\.com(?::443)?(?:[/?#].*)?", RegexOption.DOT_MATCHES_ALL)

    /** Whether an address is a page of Facebook's own. */
    fun onFacebook(address: String): Boolean = facebook.matches(address)

    fun find(text: String): List<Hit> {
        val hits = ArrayList<Hit>()
        fun add(range: IntRange, target: String) {
            if (hits.none { it.range.first <= range.last && it.range.last >= range.first }) hits += Hit(range, target)
        }
        val dotted = '.' in text
        if ("://" in text || dotted) for (hit in web.findAll(text)) trimmed(hit.value).let { if (it.length > 8) add(hit.range.first until hit.range.first + it.length, if (it.startsWith("www.", true)) "https://$it" else lower(it)) }
        if ('@' in text && dotted) for (hit in mail.findAll(text)) add(hit.range, "mailto:${hit.value}")
        if (dotted) for (hit in bare.findAll(text)) trimmed(hit.value).let { add(hit.range.first until hit.range.first + it.length, "https://$it") }
        if (text.count { it.isDigit() } >= 9) for (hit in phone.findAll(text)) {
            val digits = hit.value.filter { it.isDigit() || it == '+' }
            if (digits.count { it.isDigit() } in 9..14) add(hit.range, "tel:$digits")
        }
        return hits.sortedBy { it.range.first }
    }

    /** A keyboard likes to begin with a capital letter, and Android finds no browser for "Https". */
    private fun lower(address: String) = address.substringBefore("://").lowercase() + "://" + address.substringAfter("://")

    /** What ends the sentence belongs to it and not to the address, except for a bracket that was opened there. */
    private fun trimmed(address: String): String {
        var end = address.length
        while (end > 0) {
            val last = address[end - 1]
            val whole = address.substring(0, end)
            if (last in ".,;:!?'\"…" || last == ')' && whole.count { it == '(' } < whole.count { it == ')' } || last == ']' && '[' !in whole) end-- else break
        }
        return address.substring(0, end)
    }
}
