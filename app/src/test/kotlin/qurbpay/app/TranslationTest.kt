package qurbpay.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Catches translations that lose an amount, a code or a step. It cannot judge the wording. */
class TranslationTest {
    private val english = strings(File("src/main/res/values/strings.xml"))
    private val translations = listOf("src/main/res", "src/debug/res")
        .flatMap { File(it).listFiles { file -> file.name.matches(Regex("values-[a-z]{2}")) }.orEmpty().toList() }
        .map { File(it, "strings.xml") }
        .filter(File::exists)

    private fun strings(file: File): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
        return (0 until nodes.length).map(nodes::item)
            .filter { it.attributes.getNamedItem("translatable")?.nodeValue != "false" }
            .associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
    }

    @Test
    fun everyTextIsTranslatedAndKeepsWhatMatters() {
        assertTrue("no translation found", translations.isNotEmpty())
        val mustKeep = listOf("%1\$s", "%1\$d", "*99#", "UPI ID", "UPI PIN", "PIN", "SIM", "QurbPay", "Send Money", "name@bank", "120.50", "\\n")
        for (file in translations) {
            val translated = strings(file)
            assertEquals("$file", english.keys, translated.keys)
            for ((name, text) in english) {
                val other = translated.getValue(name)
                assertTrue("$name is empty in $file", other.isNotBlank())
                for (part in mustKeep) {
                    assertEquals("$name in $file: $part", text.contains(part), other.contains(part))
                }
                assertEquals(
                    "$name in $file: steps",
                    Regex("[1-9]\\. ").findAll(text).count(),
                    Regex("[1-9]\\. ").findAll(other).count(),
                )
            }
        }
    }
}
