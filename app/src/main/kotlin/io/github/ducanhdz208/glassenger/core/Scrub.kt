package io.github.ducanhdz208.glassenger.core

/** What goes into a log of something that went wrong. A log holds no names, numbers of people or whole addresses. */
object Scrub {
    private val ADDRESS = Regex("[a-zA-Z][a-zA-Z0-9+.-]*://[^\\s\"']*")
    private val MAIL = Regex("[^\\s\"'<>]+@[^\\s\"'<>]+")
    private val PATH = Regex("(?<![\\w<])(/[\\w.%~-]+){2,}/?")
    private val NUMBER = Regex("\\d{5,}")

    /** The words of an error, without what it names. */
    fun words(message: String?): String = message.orEmpty()
        .replace(ADDRESS, "<address>").replace(MAIL, "<name>").replace(PATH, "<path>").replace(NUMBER, "<number>")
        .take(200)

    /** Only the site of an [address]: the rest of it can name a person or a picture, and lets whoever has it see that. */
    fun site(address: String): String =
        if (address.startsWith("https://") || address.startsWith("http://")) address.substringAfter("://").takeWhile { it !in "/?#" }.substringAfterLast('@') else "a file"
}
