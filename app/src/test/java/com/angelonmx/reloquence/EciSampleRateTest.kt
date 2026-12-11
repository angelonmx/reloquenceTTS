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
	fun theListKeepsTheEnginesOwnOrder() {
		// El número que viaja en PARAM_SAMPLE_RATE no es una posición
		// libre: el motor lo interpreta con su tabla `ev_rateByCode` de
		// native/openevv/src/eci/api/eci_env.c, que es 8000, 11025,
		// 22050, 16000, 32000, 44100, 48000. Si esta lista se ordena,
		// el motor sintetiza a una tasa y la reproducción usa otra, y la
		// voz sale aguda: fue el fallo de la 1.3.4.
		assertEquals(8000, Eci.SAMPLE_RATES[0])
		assertEquals(11025, Eci.SAMPLE_RATES[1])
		assertEquals(22050, Eci.SAMPLE_RATES[2])
		assertEquals(16000, Eci.SAMPLE_RATES[3])
		assertEquals(4, Eci.SAMPLE_RATES.size)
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
