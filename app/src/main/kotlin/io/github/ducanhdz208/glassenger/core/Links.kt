package io.github.ducanhdz208.glassenger.core

/** What can be tapped in the words of a message: addresses of the web and of e-mail, and telephone numbers. */
object Links {
    data class Hit(val range: IntRange, val target: String)

    private val web = Regex("(?i)(?<![\\p{L}\\p{N}@.-])(?<![\\p{L}\\p{N}]_)(?:https?://|www\\.)[^\\s<>\"]+")

    /**
     * Endings after which an address is one without anything before it. Those that are a common file name as well (.go, .py, .sh, .md,
     * .so, .pl, .rs, .zip) are left out.
     */
    private const val ENDINGS = "com|net|org|vn|io|dev|app|edu|gov|info|tv|gg|xyz|shop|site|online|me|co|ly|ai|cc|uk|jp|de|fr|es|ru|br|au|ca|eu|kr|cn|tw|hk|" +
        "th|ph|nl|ch|se|fi|dk|pl|nz|ie|za|mx|cz|gr|hu|ro|ua|ar|cl|ae|il|tr|sg|biz|wiki|asia|mobi|cloud|tech|fm|st|im"

    /** Endings that are a word too, so that "ok.so" or "go.to" would be taken for an address. These only count with a path behind them. */
    private const val WORDS = "in|it|is|at|be|no|to|so|am|my|id|us|la|pt|sh|one|top|fun|art|news|link|live|blog|pro|club|page|name|store|space|world|zone"

    private val bare = Regex(
        "(?i)(?<![\\p{L}\\p{N}@./-])(?<![\\p{L}\\p{N}]_)(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+" +
            "(?:(?:$ENDINGS)(?![\\p{L}\\p{N}@-])(?!_[\\p{L}\\p{N}])(?:/[^\\s<>\"]*)?|(?:$WORDS)/[^\\s<>\"]+)",
    )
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
        if ("://" in text || dotted) for (hit in web.findAll(text)) trimmed(text, hit.range.first, hit.value).let {
            val www = it.startsWith("www.", true)
            val rest = if (www) it.substring(4) else it.substringAfter("://", "")
            // Something has to be there behind what every address begins with: a name and its ending after "www.".
            if (if (www) named.containsMatchIn(rest) else rest.firstOrNull()?.let { first -> first.isLetterOrDigit() || first == '[' } == true) {
                add(hit.range.first until hit.range.first + it.length, if (www) "https://$it" else lower(it))
            }
        }
        if ('@' in text && dotted) for (hit in mail.findAll(text)) add(hit.range, "mailto:${hit.value}")
        if (dotted) for (hit in bare.findAll(text)) trimmed(text, hit.range.first, hit.value).let {
            // "done.Me too" is a full stop with its space forgotten. An address is not written with a capital only there.
            val ending = it.substringBefore('/').substringAfterLast('.')
            val sentence = '/' !in it && ending.first().isUpperCase() && ending.drop(1).all(Char::isLowerCase)
            if (!sentence) add(hit.range.first until hit.range.first + it.length, "https://$it")
        }
        if (text.count { it.isDigit() } >= 9) for (hit in phone.findAll(text)) {
            val digits = hit.value.filter { it.isDigit() || it == '+' }
            if (digits.count { it.isDigit() } in 9..14) add(hit.range, "tel:$digits")
        }
        return hits.sortedBy { it.range.first }
    }

    /** A keyboard likes to begin with a capital letter, and Android finds no browser for "Https". */
    private fun lower(address: String) = address.substringBefore("://").lowercase() + "://" + address.substringAfter("://")

    private val named = Regex("^[\\p{L}\\p{N}-]+\\.[\\p{L}\\p{N}]")

    /**
     * What ends the sentence belongs to it and not to the address, except for a bracket that was opened there. So do the signs that
     * dress words, see [Format], where the same stand right before the address.
     */
    private fun trimmed(text: String, at: Int, address: String): String {
        var before = at
        while (before > 0 && text[before - 1] in DRESS) before--
        val signs = text.substring(before, at)
        var end = address.length
        while (end > 0) {
            val last = address[end - 1]
            val whole = address.substring(0, end)
            if (last in ".,;:!?'\"…" || last in signs || last == ')' && whole.count { it == '(' } < whole.count { it == ')' } || last == ']' && '[' !in whole) end-- else break
        }
        return address.substring(0, end)
    }

    private const val DRESS = "*_~`"
}
