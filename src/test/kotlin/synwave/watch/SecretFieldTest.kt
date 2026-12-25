// SYNWAVE-WATCH-ANDROID - no secret field without its eye.
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>. GPL-3.0-or-later.

package synwave.watch

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SecretFieldTest {
    @Test
    fun onlyTheFieldWithTheEyeCoversWhatIsTyped() {
        val sources = File("wear/src/main/kotlin").walk().filter { it.extension == "kt" }.map { it.readText() }.toList()
        // One field covers text, the one that has the eye: a second place would be a field without it.
        assertEquals(1, sources.sumOf { Regex("PasswordVisualTransformation\\(\\)").findAll(it).count() })
        val field = sources.first { "PasswordVisualTransformation()" in it }.substringAfter("fun Field(")
        assertTrue("R.drawable.ic_eye" in field && "R.string.show_secret" in field)
    }
}
