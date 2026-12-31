package com.darkmintis.gitstore.core.presentation.utils

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A translation with a broken placeholder, such as `%1 $d`, crashes the app in that language. */
class StringPlaceholdersTest {

    private val res = File("src/main/res")
    private val placeholder = Regex("""%\d+\$[sd]""")

    private fun strings(folder: File): Map<String, List<String>> {
        val nodes = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(File(folder, "strings.xml"))
            .getElementsByTagName("string")
        return (0 until nodes.length).associate { index ->
            val node = nodes.item(index)
            val name = node.attributes.getNamedItem("name").nodeValue
            name to placeholder.findAll(node.textContent).map { it.value }.sorted().toList()
        }
    }

    @Test
    fun `every translation keeps the placeholders of the English string`() {
        val english = strings(File(res, "values"))
        val locales = res.listFiles().orEmpty()
            .filter { it.name.startsWith("values-") && File(it, "strings.xml").exists() }
        assertTrue(locales.isNotEmpty(), "no translations found in ${res.absolutePath}")

        val broken = locales.flatMap { folder ->
            strings(folder)
                .filter { (name, found) -> name in english && found != english.getValue(name) }
                .map { (name, _) -> "${folder.name}/$name" }
        }

        assertEquals(emptyList(), broken)
    }
}
