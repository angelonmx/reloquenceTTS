package com.angelonmx.reloquence

import org.junit.Assert.assertEquals
import org.junit.Test

class NumbersTest {

	@Test
	fun offLeavesTextAlone() {
		assertEquals("12345", Numbers.apply("12345", false, 1))
	}

	@Test
	fun digitByDigitSplitsEveryDigit() {
		assertEquals("1 2 3 4 5", Numbers.apply("12345", true, 1))
	}

	@Test
	fun pairsAndTriosSplitLeftToRightAndLastGroupMayBeShorter() {
		assertEquals("12 34 5", Numbers.apply("12345", true, 2))
		assertEquals("123 456 7", Numbers.apply("1234567", true, 3))
	}

	@Test
	fun joinedGluesSeparatedDigits() {
		assertEquals("1234", Numbers.apply("12 34", true, Numbers.CORRIDO))
		assertEquals("123", Numbers.apply("1 2 3", true, Numbers.CORRIDO))
	}

	@Test
	fun decimalsAndTimesAreProtected() {
		assertEquals("3.14", Numbers.apply("3.14", true, 1))
		assertEquals("2:30", Numbers.apply("2:30", true, 1))
	}

	@Test
	fun numbersNextToLettersStillSplit() {
		assertEquals("5 2 5", Numbers.apply("525", true, 1))
		assertEquals("abc 1 2 3", Numbers.apply("abc 123", true, 1))
	}
}
