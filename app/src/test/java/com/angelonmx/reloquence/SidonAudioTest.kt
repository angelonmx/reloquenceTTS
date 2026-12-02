package com.angelonmx.reloquence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SidonAudioTest {
	@Test
	fun extractsFiniteStackedFeaturesFromSixteenKhzAudio() {
		val audio = FloatArray(16_000) { index ->
			(0.2 * sin(2.0 * PI * 440.0 * index / 16_000)).toFloat()
		}

		val (features, frames) = SidonAudio.features(audio)

		assertEquals(49, frames)
		assertEquals(frames * 160, features.size)
		assertTrue(features.all(Float::isFinite))
	}

	@Test
	fun resamplingPreservesDurationAtRequestedRate() {
		val input = FloatArray(16_000) { 0.1f }

		val output = SidonAudio.resample(input, 16_000, 48_000)

		assertEquals(48_000, output.size)
		assertTrue(output.all { it in 0.09f..0.11f })
	}
}
