package com.angelonmx.reloquence

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La parte de señal de LavaSR contra las cifras de la versión de Python. */
class LavaDspTest {

	private val ref: JsonObject by lazy {
		val text = javaClass.classLoader!!.getResourceAsStream("lava_ref.json")!!
			.readBytes().toString(Charsets.UTF_8)
		Json.parseToJsonElement(text).jsonObject
	}

	private fun floats(key: String): FloatArray {
		val arr = ref[key] as JsonArray
		return FloatArray(arr.size) { (arr[it] as JsonPrimitive).content.toFloat() }
	}

	private fun sig(n: Int) = FloatArray(n) { i ->
		(0.3 * sin(2 * PI * 220 * i / 48000) +
			0.2 * sin(2 * PI * 3100 * i / 48000 + 1) +
			0.1 * sin(2 * PI * 7000 * i / 48000 + 2)).toFloat()
	}

	private fun rms(a: FloatArray) = sqrt(a.fold(0.0) { s, v -> s + v * v } / a.size)

	private fun assertClose(expected: FloatArray, got: FloatArray, relRms: Double, label: String) {
		assertEquals("$label: largo", expected.size, got.size)
		val diff = FloatArray(expected.size) { expected[it] - got[it] }
		val rel = rms(diff) / rms(expected)
		assertTrue("$label: error relativo $rel", rel < relRms)
	}

	@Test
	fun bandLimitMatchesScipyResamplePoly() {
		val out = LavaDsp.bandLimit(sig(3000))
		assertClose(floats("resample_out"), out, 1e-3, "remuestreo")
	}

	@Test
	fun melMatchesPython() {
		val (mel, frames) = LavaDsp.mel(sig(4096))
		assertEquals((ref["mel_T"]!!.jsonPrimitive.content).toInt(), frames)
		assertClose(floats("mel"), mel, 2e-3, "mel")
	}

	@Test
	fun istftMatchesPython() {
		val t = 4
		val f = LavaDsp.BINS
		val re = FloatArray(f * t)
		val im = FloatArray(f * t)
		for (k in 0 until f) for (j in 0 until t) {
			re[k * t + j] = (sin(0.37 * k + 1.3 * j) / (1 + k * 0.05)).toFloat()
			im[k * t + j] = (cos(0.21 * k - 0.9 * j) / (1 + k * 0.05)).toFloat()
		}
		assertClose(floats("istft"), LavaDsp.istft(re, im, t), 1e-2, "istft")
	}

	@Test
	fun mergeMatchesPython() {
		val w = LavaDsp.WINDOW
		val a = sig(w)
		val b = FloatArray(w) { (sig(w)[it] * 0.5 + 0.05 * sin(it * 0.9)).toFloat() }
		assertClose(floats("merge"), LavaDsp.merge(a, b), 1e-3, "mezcla")
	}

	/** Una red falsa que no cambia nada (espectro de la señal): la
	 *  etapa en flujo debe devolver lo mismo que entró, retrasado. */
	@Test
	fun streamingStageKeepsLengthAndBassWithPassthroughNet() {
		val net = LavaNet { mel, frames ->
			// Sin red: espectro en cero, así que lo agudo sale vacío y
			// lo grave sale de la señal original.
			arrayOf(FloatArray(LavaDsp.BINS * frames), FloatArray(LavaDsp.BINS * frames))
		}
		val stage = LavaStage(net)
		val total = 48_000 * 2
		val input = FloatArray(total) { (0.3 * sin(2 * PI * 300 * it / 48000)).toFloat() }
		val bytes = ByteArray((total + stage.tailBytes / 2) * 2)
		for (i in 0 until total) {
			val s = (input[i] * 32767).toInt()
			bytes[2 * i] = (s and 0xff).toByte()
			bytes[2 * i + 1] = ((s shr 8) and 0xff).toByte()
		}
		// En trozos de tamaños distintos, como llega del motor.
		var at = 0
		val sizes = intArrayOf(4096, 3000, 8192, 1000, 6000)
		var si = 0
		val endIn = (total + stage.tailBytes / 2) * 2
		while (at < endIn) {
			val n = minOf(sizes[si % sizes.size] and 1.inv(), endIn - at)
			si++
			val chunk = bytes.copyOfRange(at, at + n)
			stage.process(chunk, n)
			System.arraycopy(chunk, 0, bytes, at, n)
			at += n
		}
		val lag = stage.tailBytes / 2
		var err = 0.0
		var energy = 0.0
		for (i in 10_000 until total - 10_000) {
			val o = ((bytes[2 * (i + lag) + 1].toInt() shl 8) or (bytes[2 * (i + lag)].toInt() and 0xff)).toShort() / 32768.0
			err += abs(o - input[i]) * abs(o - input[i])
			energy += input[i] * input[i]
		}
		assertTrue("la parte grave debe salir igual: ${err / energy}", err / energy < 0.01)
	}
}
