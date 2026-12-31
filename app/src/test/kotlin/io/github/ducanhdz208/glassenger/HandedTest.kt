package io.github.ducanhdz208.glassenger

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** What Glassenger can hand to other apps: these folders of its cache, and never the whole of it. A new one has to be named here as well. */
class HandedTest {
    @Test
    fun `only folders of their own are handed out`() {
        val named = Regex("<([a-z-]+) name=\"[^\"]*\" path=\"([^\"]*)\"").findAll(File("src/main/res/xml/file_paths.xml").readText()).map { it.groupValues[1] + " " + it.groupValues[2] }
        assertEquals(setOf("cache-path camera/", "cache-path shared/", "cache-path told/"), named.toSet())
    }
}
