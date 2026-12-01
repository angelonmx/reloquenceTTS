package com.angelonmx.reloquence

import org.junit.Assert.assertEquals
import org.junit.Test

class TextFixesSmartReadingTest {

	@Test
	fun mediaDurationsAreReadAsElapsedTime() {
		assertEquals("0 minutos 0 segundos", TextFixes.apply("00:00:00", "spa"))
		assertEquals("4 minutos 14 segundos", TextFixes.apply("00:04:14", "spa"))
		assertEquals("1 hours 2 minutes 3 seconds", TextFixes.apply("01:02:03", "eng"))
	}

	@Test
	fun isoAndLocalizedSlashDatesBecomeNaturalDates() {
		assertEquals(
			"1 de diciembre de 2026",
			TextFixes.apply("2026-12-01", "spa")
		)
		assertEquals(
			"1 de diciembre de 2026",
			TextFixes.apply("01/12/2026", "spa")
		)
		assertEquals(
			"December 1, 2026",
			TextFixes.apply("2026-12-01", "eng")
		)
	}

	@Test
	fun invalidDatesAndOrdinaryClockTimesStayIntact() {
		assertEquals("2026-02-30", TextFixes.apply("2026-02-30", "spa"))
		assertEquals("2:30", TextFixes.apply("2:30", "spa"))
	}

	@Test
	fun decimalsKeepTheirFractionAndSpeakEachDigit() {
		assertEquals("3 punto uno cuatro", TextFixes.apply("3.14", "spa"))
		assertEquals("3 coma uno cuatro", TextFixes.apply("3,14", "spa"))
		assertEquals(
			"27335 coma cuatro dos",
			TextFixes.apply("27.335,42", "spa")
		)
		assertEquals("3 point one four", TextFixes.apply("3.14", "eng"))
	}
}
