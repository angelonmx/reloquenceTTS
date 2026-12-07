package com.angelonmx.reloquence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AiStageTest {

	/** Modelo de pega: sube la señal tres veces con interpolación lineal, como la rama residual del real. */
	private val linear = AiModel { x ->
		FloatArray(x.size * 3) { i ->
			val pos = (i + 0.5f) / 3f - 0.5f
			val a = pos.toInt().coerceIn(0, x.size - 1)
			val b = (a + 1).coerceAtMost(x.size - 1)
			val f = (pos - a).coerceIn(0f, 1f)
			x[a] * (1 - f) + x[b] * f
		}
	}

	private fun pcm(n: Int, hz: Double): ByteArray {
		val out = ByteArray(n * 2)
		for (i in 0 until n) {
			val v = (sin(2 * PI * hz * i / 48000) * 12000).toInt()
			out[2 * i] = (v and 0xff).toByte()
			out[2 * i + 1] = ((v shr 8) and 0xff).toByte()
		}
		return out
	}

	private fun sample(b: ByteArray, i: Int) = ((b[2 * i + 1].toInt() shl 8) or (b[2 * i].toInt() and 0xff)).toShort().toInt()

	@Test
	fun keepsLengthAndDelaysByAFixedAmount() {
		val stage = AiStage(linear)
		val total = 48000
		val input = pcm(total + stage.tailBytes / 2, 300.0)
		for (i in total until input.size / 2) { input[2 * i] = 0; input[2 * i + 1] = 0 }
		val output = input.copyOf()
		var at = 0
		while (at < output.size) {
			val n = minOf(960 * 2, output.size - at)
			val chunk = output.copyOfRange(at, at + n)
			stage.process(chunk, n)
			System.arraycopy(chunk, 0, output, at, n)
			at += n
		}
		assertEquals(input.size, output.size)
		// Pasado el retraso, la salida sigue al original (senoide de 300 Hz).
		val delay = AiStage.DELAY_16K * 3 + 33
		var worst = 0
		for (i in 20000 until 40000) worst = maxOf(worst, abs(sample(output, i + delay) - sample(input, i)))
		assertTrue("desvío $worst", worst < 1500)
	}
}
