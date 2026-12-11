package com.angelonmx.reloquence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EciSampleRateTest {

	@Test
	fun everySelectableRateRoundTripsThroughNativeIndex() {
		for (index in Eci.SAMPLE_RATES.indices) {
			val rate = Eci.sampleRateHz(index)
			assertEquals(rate, Eci.SAMPLE_RATES[index])
			assertEquals(index, Eci.sampleRateIndex(rate))
		}
	}

	@Test
	fun unsupportedRateFallsBackToWidebandDefault() {
		assertEquals(Eci.DEFAULT_SAMPLE_RATE, Eci.sampleRateHz(Eci.sampleRateIndex(12345)))
	}

	@Test
	fun retiredRatesAreGoneAndLandOnTheDefault() {
		// 1.3.4: 32.000, 44.100 y 48.000 ya no se ofrecen. Una
		// preferencia guardada con una de ellas tiene que caer en
		// 22.050, no quedarse en un valor que la lista no conoce.
		for (rate in intArrayOf(32000, 44100, 48000)) {
			assertTrue("$rate sigue en la lista", rate !in Eci.SAMPLE_RATES)
			assertEquals(
				Eci.DEFAULT_SAMPLE_RATE,
				Eci.sampleRateHz(Eci.sampleRateIndex(rate))
			)
		}
		assertEquals(22050, Eci.DEFAULT_SAMPLE_RATE)
	}
}
