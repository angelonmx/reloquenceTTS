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

	private fun rules(a: Int, b: Int, c: Int) = intArrayOf(a, b, c)
	private val inherit = Numbers.INHERIT
	private val native = Numbers.NATIVE

	@Test
	fun allInheritBehavesLikeTheGeneralGroup() {
		assertEquals(Numbers.apply("12345", true, 2), Numbers.applyRules("12345", true, 2, rules(inherit, inherit, inherit)))
		assertEquals("1234", Numbers.applyRules("12 34", true, Numbers.CORRIDO, rules(inherit, inherit, inherit)))
	}

	@Test
	fun eachTypeFollowsItsOwnRule() {
		// corto: motor, mediano: de a 2, largo: de a 3
		val r = rules(native, 2, 3)
		assertEquals("25 de 12 34 56 y 341 111 989 0", Numbers.applyRules("25 de 123456 y 3411119890", true, 1, r))
	}

	@Test
	fun inheritedTypeUsesGeneralGroup() {
		assertEquals("1 2 3 y 12 34 56", Numbers.applyRules("123 y 123456", true, 1, rules(inherit, 2, inherit)))
	}

	@Test
	fun disabledIgnoresRules() {
		assertEquals("123456", Numbers.applyRules("123456", false, 1, rules(2, 2, 2)))
	}

	@Test
	fun typesByLength() {
		assertEquals(Numbers.TYPE_SHORT, Numbers.typeOf(3))
		assertEquals(Numbers.TYPE_MID, Numbers.typeOf(4))
		assertEquals(Numbers.TYPE_MID, Numbers.typeOf(6))
		assertEquals(Numbers.TYPE_LONG, Numbers.typeOf(7))
	}
}
