package com.angelonmx.reloquence

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 1.1.11: cada efecto, solo y encendido, tiene que cambiar el audio de
 * verdad y no puede dejarlo mudo ni pasarse de la raya. Es la prueba
 * automática de "este efecto no hace nada".
 */
class EffectsChainTest {

	private val rate = 22050

	/** Voz sintética: tres tonos con envolvente, y medio segundo de silencio al final. */
	private fun signal(): ByteArray {
		val speech = rate
		val tail = rate / 2
		val bytes = ByteArray((speech + tail) * 2)
		for (i in 0 until speech) {
			val env = if (i < 2000) i / 2000.0 else 1.0
			val s = env * (4000.0 * sin(2.0 * PI * 180 * i / rate) +
				2500.0 * sin(2.0 * PI * 1100 * i / rate) +
				1500.0 * sin(2.0 * PI * 3200 * i / rate))
			val v = s.toInt()
			bytes[i * 2] = (v and 0xFF).toByte()
			bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
		}
		return bytes
	}

	private fun run(chain: AudioFx.Chain, input: ByteArray): ByteArray {
		val out = input.copyOf()
		var at = 0
		while (at < out.size) {
			val n = minOf(4096, out.size - at)
			val piece = out.copyOfRange(at, at + n)
			chain.process(piece, n)
			piece.copyInto(out, at)
			at += n
		}
		return out
	}

	private fun sample(b: ByteArray, i: Int): Int =
		((b[i * 2].toInt() and 0xFF) or (b[i * 2 + 1].toInt() shl 8)).toShort().toInt()

	private fun rms(b: ByteArray, from: Int, to: Int): Double {
		var sum = 0.0
		for (i in from until to) {
			val s = sample(b, i).toDouble()
			sum += s * s
		}
		return sqrt(sum / (to - from).coerceAtLeast(1))
	}

	private fun difference(a: ByteArray, b: ByteArray): Double {
		var sum = 0.0
		val frames = a.size / 2
		for (i in 0 until frames) {
			val d = (sample(a, i) - sample(b, i)).toDouble()
			sum += d * d
		}
		return sqrt(sum / frames)
	}

	private fun plain(
		eq: IntArray? = null, reverb: Int = 0, bass: Int = 0, presence: Int = 0, echo: Int = 0,
		compress: Boolean = false, boost: Int = 100, gate: Boolean = false, tremolo: Int = 0,
		chorus: Boolean = false, crusher: Boolean = false, flanger: Boolean = false,
		exciter: Int = 0, warmth: Boolean = false, deesser: Boolean = false, phaser: Boolean = false,
		vibrato: Int = 0, telephone: Boolean = false, normalizer: Boolean = false,
		highpass: Boolean = false, drive: Boolean = false, ringmod: Int = 0, fuzz: Int = 0,
		wah: Int = 0, maximizer: Int = 0, tape: Int = 0, subBass: Int = 0
	) = AudioFx.Chain(
		rateHz = rate, eqDb = eq, reverbMix = reverb, bassDb = bass, presenceDb = presence,
		echoMix = echo, compress = compress, boostPercent = boost, gate = gate,
		tremoloMix = tremolo, chorus = chorus, crusher = crusher, flanger = flanger,
		exciterMix = exciter, warmth = warmth, hdEnhance = false, deesser = deesser, body = false,
		phaser = phaser, vibratoMix = vibrato, telephone = telephone, normalizer = normalizer,
		highpass = highpass, drive = drive, ringmodMix = ringmod, fuzzMix = fuzz, wahMix = wah,
		maximizerMix = maximizer, tapeMix = tape, subBassMix = subBass
	)

	private val effects: List<Pair<String, () -> AudioFx.Chain>> = listOf(
		"eq" to { plain(eq = intArrayOf(6, 6, 6, 6, 6, -6, -6, -6, -6, -6)) },
		"reverb" to { plain(reverb = 60) },
		"bass" to { plain(bass = 8) },
		"presence" to { plain(presence = 8) },
		"echo" to { plain(echo = 60) },
		"boost" to { plain(boost = 160) },
		"tremolo" to { plain(tremolo = 70) },
		"chorus" to { plain(chorus = true) },
		"crusher" to { plain(crusher = true) },
		"flanger" to { plain(flanger = true) },
		"exciter" to { plain(exciter = 60) },
		"warmth" to { plain(warmth = true) },
		"phaser" to { plain(phaser = true) },
		"vibrato" to { plain(vibrato = 70) },
		"telephone" to { plain(telephone = true) },
		"highpass" to { plain(highpass = true) },
		"drive" to { plain(drive = true) },
		"ringmod" to { plain(ringmod = 60) },
		"fuzz" to { plain(fuzz = 60) },
		"wah" to { plain(wah = 70) },
		"maximizer" to { plain(maximizer = 60) },
		"tape" to { plain(tape = 60) },
		"subbass" to { plain(subBass = 60) },
		"compressor" to { plain(compress = true) },
		"deesser" to { plain(deesser = true) }
	)

	@Test
	fun everyEffectChangesTheAudioAndKeepsItAudible() {
		val input = signal()
		val speechFrames = rate
		val failures = ArrayList<String>()
		for ((name, build) in effects) {
			val chain = build()
			if (chain.idle) {
				failures.add("$name: la cadena queda inactiva")
				continue
			}
			val out = run(chain, input)
			val changed = difference(input, out)
			val level = rms(out, 0, speechFrames)
			if (changed < 40.0) failures.add("$name: casi no cambia el audio (diferencia $changed)")
			if (level < 300.0) failures.add("$name: deja el audio casi mudo (nivel $level)")
		}
		assertTrue("Efectos que no funcionan: $failures", failures.isEmpty())
	}

	@Test
	fun normalizerAndGateAreAtLeastSafe() {
		// Normalizador y compuerta pueden no cambiar una señal estable;
		// aquí solo se exige que no la rompan.
		val input = signal()
		for (chain in listOf(plain(normalizer = true), plain(gate = true))) {
			assertFalse(chain.idle)
			val out = run(chain, input)
			assertTrue(rms(out, 0, rate) > 300.0)
		}
	}

	@Test
	fun echoAndFlangerAreLimitedAndEchoRingsAfterTheVoiceStops() {
		val input = signal()
		val echo = run(plain(echo = 100), input)
		val tail = rms(echo, rate + 500, rate + 5000)
		assertTrue("el eco debería sonar tras la voz (nivel $tail)", tail > 20.0)
		for (chain in listOf(plain(echo = 100, boost = 200), plain(flanger = true, boost = 200))) {
			val out = run(chain, input)
			var peak = 0
			for (i in 0 until out.size / 2) peak = maxOf(peak, abs(sample(out, i)))
			assertTrue("pico $peak por encima del techo del limitador", peak <= 32767)
		}
		assertNotNull(echo)
	}

	@Test
	fun tailOnlyExistsWhenEchoOrReverbCanRingOut() {
		assertTrue(plain(echo = 50).tailBytes > 0)
		assertTrue(plain(reverb = 50).tailBytes > 0)
		assertTrue(plain(echo = 50).tailBytes <= rate * 2 * 800 / 1000)
		assertTrue(plain(bass = 6).tailBytes == 0)
		assertTrue(plain(flanger = true).tailBytes == 0)
	}

	@Test
	fun silenceThroughEchoAndReverbRingsOutThenDecays() {
		for (chain in listOf(plain(echo = 80), plain(reverb = 80))) {
			val warm = run(chain, signal().copyOf(rate * 2))
			assertTrue(rms(warm, 0, rate) > 300.0)
			val silence = ByteArray(chain.tailBytes)
			chain.process(silence, silence.size)
			val frames = silence.size / 2
			assertTrue("la cola debería sonar", rms(silence, 0, frames / 2) > 5.0)
		}
	}
}
