// =============================================================================
// SYNWAVE - StringsTest.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class StringsTest {
    private fun strings(folder: String): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("wear/src/main/res/$folder/strings.xml"))
        val nodes = document.getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) }
            .filter { it.attributes.getNamedItem("translatable")?.nodeValue != "false" }
            .associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
    }

    @Test
    fun theEightLanguagesHaveTheSameTextsWithTheSamePlaces() {
        val places = Regex("%\\d\\$[sd]")
        val english = strings("values")
        for (language in listOf("es", "de", "fr", "it", "ja", "zh", "pt-rPT")) {
            val other = strings("values-$language")
            assertEquals(english.keys, other.keys, language)
            for ((name, text) in english) {
                assertEquals(places.findAll(text).map { it.value }.toSet(), places.findAll(other.getValue(name)).map { it.value }.toSet(), "$language $name")
            }
        }
    }
}
