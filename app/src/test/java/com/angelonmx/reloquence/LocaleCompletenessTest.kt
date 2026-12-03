package com.angelonmx.reloquence

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.1.11: cada idioma de la app tiene todas las cadenas del español, y la
 * última entrada del registro de cambios trae notas en todos los idiomas.
 * El directorio de trabajo de las pruebas es `app/`.
 */
class LocaleCompletenessTest {

	private val locales = listOf("en", "pt", "fr", "it", "de", "pl", "ru", "tr", "ja")

	private fun keys(file: File): Set<String> =
		Regex("<string name=\"([^\"]+)\"").findAll(file.readText()).map { it.groupValues[1] }.toSet()

	@Test
	fun everyLocaleHasEveryString() {
		val base = keys(File("src/main/res/values/strings.xml"))
		assertTrue("la base no debería estar vacía", base.size > 100)
		for (locale in locales) {
			val file = File("src/main/res/values-$locale/strings.xml")
			assertTrue("falta $file", file.exists())
			val missing = base - keys(file)
			assertTrue("$locale no tiene: $missing", missing.isEmpty())
		}
	}

	@Test
	fun latestChangelogEntryCoversEveryLanguage() {
		val text = File("src/main/assets/changelog.json").readText()
		for (edition in listOf("full", "lite")) {
			val start = text.indexOf("\"$edition\": [")
			assertTrue("falta la edición $edition", start >= 0)
			val notes = text.indexOf("\"notes\": {", start)
			val end = text.indexOf("\n        }\n      }", notes)
			val entry = text.substring(notes, end)
			for (lang in listOf("es") + locales) {
				assertTrue("la última entrada de $edition no tiene notas en $lang", entry.contains("\"$lang\": ["))
			}
		}
	}

	@Test
	fun versionPropertiesMatchChangelogTopEntry() {
		val props = File("../version.properties").readText()
		val changelog = File("src/main/assets/changelog.json").readText()
		for (edition in listOf("full", "lite")) {
			val wanted = Regex("$edition\\.versionName=([0-9.]+)").find(props)!!.groupValues[1]
			val start = changelog.indexOf("\"$edition\": [")
			val top = Regex("\"versionName\": \"([0-9.]+)\"").find(changelog, start)!!.groupValues[1]
			assertTrue("$edition: version.properties=$wanted pero el registro empieza en $top", wanted == top)
		}
	}
}
