package com.angelonmx.reloquence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PunctuationTest {

	@Test
	fun noneModeKeepsMarksSoTheEnginePausesNaturally() {
		// 1.3.2: la marca se queda; el motor no la nombra y la pausa
		// (y la melodía de fin de frase) es la suya. ¿ se va sin pausa.
		assertEquals(
			"Hola, qué tal. Bien; sí: no! Cómo?",
			Punctuation.silence("Hola, qué tal. Bien; sí: no! ¿Cómo?", 140)
		)
	}

	@Test
	fun noneModeLeavesNoHandwrittenPausesOnEngineMarks() {
		val out = Punctuation.silence("Hola, qué tal. Bien; sí: no! ¿Cómo?", 140)
		assertFalse(out.contains("`p"))
	}

	@Test
	fun noneModeKeepsParensAndBrackets() {
		// El motor pausa en un paréntesis como en una coma, y lee
		// corchetes y llaves como paréntesis.
		assertEquals("esto (creo) [sí] {vale} bien", Punctuation.silence("esto (creo) [sí] {vale} bien", 140))
	}

	@Test
	fun noneModeTurnsQuotesIntoACommaPause() {
		// El motor nombra « » y pasa de ": fuera, con pausa de coma.
		val out = Punctuation.silence("dijo \"hola\" y «adiós»", 140)
		assertFalse(out.any { it in "\"«»" })
		assertEquals(4, Regex("`p140").findAll(out).count())
	}

	@Test
	fun noneModeTurnsEllipsisIntoDots() {
		assertEquals("espera... y sigue", Punctuation.silence("espera… y sigue", 140))
	}

	@Test
	fun noneModeDropsUnderscoresWithoutSayingThem() {
		assertEquals("hola te conocí ayer", Punctuation.silence("hola_te_conocí_ayer_", 300).trim())
	}

	@Test
	fun noneModeRemovesSymbolsEntirely() {
		val out = Punctuation.silence("a@b #tag *x* 5% <ok> ~ ^ | \\ / = +", 300)
		assertTrue(out.none { it in "@#*%<>~^|\\/=+" })
	}

	@Test
	fun noneModeKeepsNumbersGluedDashesAndApostrophes() {
		assertEquals(
			"3.14 a las 2:30, ex-alumno don't",
			Punctuation.silence("3.14 a las 2:30, ex-alumno don't", 300)
		)
	}

	@Test
	fun essentialModeDoesNotSpeakTheCommaButKeepsItsPause() {
		// La coma pasa tal cual: sin nombre, con la pausa del motor.
		assertEquals("diccionario, efectos", Punctuation.apply("diccionario, efectos", true, Punctuation.ESSENTIAL, "spa", 140))
	}

	@Test
	fun essentialModeSpeaksThePeriodAndKeepsThePause() {
		assertEquals("bien punto .", Punctuation.apply("bien.", true, Punctuation.ESSENTIAL, "spa", 140))
	}

	@Test
	fun essentialModeSilencesQuotesWithACommaPause() {
		val out = Punctuation.apply("dijo «hola» ayer", true, Punctuation.ESSENTIAL, "spa", 140)
		assertFalse(out.contains('«') || out.contains('»'))
		assertTrue(out.contains("`p140"))
	}

	@Test
	fun allModeSpeaksTheNameAndKeepsThePause() {
		val out = Punctuation.apply("hola, qué tal", true, Punctuation.ALL, "spa", 140)
		assertEquals("hola coma , qué tal", out)
	}

	@Test
	fun allModePausesAfterAParenName() {
		val out = Punctuation.apply("esto (creo) bien", true, Punctuation.ALL, "spa", 140)
		assertEquals("esto abre paréntesis (creo cierra paréntesis ) bien", out)
	}

	@Test
	fun allModePausesAfterAQuoteName() {
		val out = Punctuation.apply("dijo \"sí\" ayer", true, Punctuation.ALL, "spa", 140)
		assertTrue(out.contains("comillas `p140"))
	}

	@Test
	fun allModeDoesNotAddPauseInsideNumbers() {
		val out = Punctuation.apply("3.14", true, Punctuation.ALL, "spa", 140)
		assertFalse(out.contains(" . "))
		assertTrue(out.contains("punto"))
	}
}
