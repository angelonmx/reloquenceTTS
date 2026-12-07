package com.angelonmx.reloquence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PunctuationTest {

	private fun none(text: String) = Punctuation.silence(text, 300).replace(Regex(" `p\\d+"), "|").replace(Regex(" +"), " ").trim()

	@Test
	fun noneModeDropsUnderscoresWithoutSayingThem() {
		assertEquals("hola te conocí ayer", none("hola_te_conocí_ayer_"))
	}

	@Test
	fun noneModeTurnsDashesIntoPausesNotWords() {
		val out = Punctuation.silence("espero que estés bien — raya te llamo", 300)
		assertFalse(out.contains("—"))
		assertTrue(out.contains("`p300"))
		val en = Punctuation.silence("bien – luego", 300)
		assertFalse(en.contains("–"))
		assertTrue(en.contains("`p300"))
	}

	@Test
	fun noneModeKeepsPausesOnEveryMark() {
		val out = Punctuation.silence("Hola, qué tal. Bien; sí: no! ¿Cómo?", 100)
		assertEquals(6, Regex("`p").findAll(out).count())
		assertFalse(out.any { it in ",.;:!?¿¡" })
	}

	@Test
	fun noneModeRemovesSymbolsEntirely() {
		val out = Punctuation.silence("a@b #tag *x* (hola) \"si\" 5% <ok> ~ ^ | \\ / = +", 300)
		assertTrue(out.none { it in "@#*()\"%<>~^|\\/=+" })
	}

	@Test
	fun noneModeKeepsNumbersAndApostrophesInWords() {
		assertEquals("3.14 a las 2:30 don't", Punctuation.silence("3.14 a las 2:30 don't", 300))
	}

	@Test
	fun allModeSpeaksTheNameAndKeepsThePause() {
		val out = Punctuation.apply("hola, qué tal", true, Punctuation.ALL, "spa")
		assertEquals("hola coma , qué tal", out)
	}

	@Test
	fun allModeDoesNotAddPauseInsideNumbers() {
		val out = Punctuation.apply("3.14", true, Punctuation.ALL, "spa")
		assertFalse(out.contains(" . "))
		assertTrue(out.contains("punto"))
	}
}
