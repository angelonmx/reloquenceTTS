package com.angelonmx.reloquence

import kotlin.math.PI
import kotlin.math.sin

/**
 * 1.3.0: la mejora de voz en flujo, a 48 kHz.
 *
 * 48 kHz baja a 16 kHz (filtro y una de cada tres), el modelo devuelve
 * 48 kHz (3 muestras por cada una), y el resultado sustituye al audio
 * original con un retraso fijo de [DELAY_16K] muestras a 16 kHz (150 ms).
 *
 * El modelo se corre por bloques: [BLOCK] muestras nuevas, [CONTEXT]
 * de contexto ya pasado a la izquierda y [LOOKAHEAD] por delante, para
 * que el borde del bloque no suene. Solo se queda la parte del bloque.
 * La salida tiene el mismo largo que la entrada: se vacía pasando
 * [tailBytes] de silencio al final.
 *
 * Los pasos de tamaño son los del reproductor del que se tomó la idea
 * (ventana de contexto y bloques cortos), ajustados para que el retraso
 * sea pequeño; no se copió código.
 */
/** El modelo: 16 kHz entra, 48 kHz sale (tres veces más muestras). */
internal fun interface AiModel {
	fun run(x: FloatArray): FloatArray
}

internal class AiStage(private val model: AiModel) : PcmStage {
	companion object {
		const val BLOCK = 1600
		const val CONTEXT = 3200
		const val LOOKAHEAD = 800
		const val DELAY_16K = BLOCK + LOOKAHEAD
		private const val TAPS = 63
		private const val CUTOFF = 7200.0 / 48000.0

		private val FIR: FloatArray = run {
			val m = TAPS - 1
			val h = DoubleArray(TAPS) { n ->
				val x = n - m / 2.0
				val sinc = if (x == 0.0) 2 * CUTOFF else sin(2 * PI * CUTOFF * x) / (PI * x)
				val w = 0.54 - 0.46 * kotlin.math.cos(2 * PI * n / m)
				sinc * w
			}
			val sum = h.sum()
			FloatArray(TAPS) { (h[it] / sum).toFloat() }
		}
	}

	override val tailBytes: Int get() = DELAY_16K * 3 * 2 + TAPS * 2

	// Entrada a 48 kHz, con la historia que pide el filtro.
	private var hist = FloatArray(TAPS)
	private var phase = 0

	// Entrada a 16 kHz, desde el índice absoluto [base16].
	private var in16 = FloatArray(CONTEXT + BLOCK + LOOKAHEAD + 4096)
	private var base16 = 0L
	private var len16 = 0
	private var emitted = 0L

	// Salida a 48 kHz, con un retraso inicial de silencio.
	private var out = FloatArray(DELAY_16K * 3 * 4)
	private var outHead = 0
	private var outLen = DELAY_16K * 3

	override fun process(buffer: ByteArray, n: Int) {
		val samples = n / 2
		if (samples <= 0) return
		decimate(buffer, samples)
		while (base16 + len16 >= emitted + BLOCK + LOOKAHEAD) runBlock()
		for (i in 0 until samples) {
			val v = if (outLen > 0) {
				val x = out[outHead]
				outHead++
				outLen--
				x
			} else 0f
			val s = (v.coerceIn(-1f, 1f) * 32767f).toInt()
			buffer[2 * i] = (s and 0xff).toByte()
			buffer[2 * i + 1] = ((s shr 8) and 0xff).toByte()
		}
	}

	private fun decimate(buffer: ByteArray, samples: Int) {
		for (i in 0 until samples) {
			val lo = buffer[2 * i].toInt() and 0xff
			val hi = buffer[2 * i + 1].toInt()
			val x = ((hi shl 8) or lo).toShort() / 32768f
			// historia circular simple: se desplaza una posición
			System.arraycopy(hist, 0, hist, 1, TAPS - 1)
			hist[0] = x
			phase++
			if (phase == 3) {
				phase = 0
				var acc = 0f
				for (k in 0 until TAPS) acc += FIR[k] * hist[k]
				if (len16 >= in16.size) in16 = in16.copyOf(in16.size * 2)
				in16[len16++] = acc
			}
		}
	}

	private fun runBlock() {
		val from = maxOf(emitted - CONTEXT, base16)
		val to = emitted + BLOCK + LOOKAHEAD
		val count = (to - from).toInt()
		val x = FloatArray(count)
		System.arraycopy(in16, (from - base16).toInt(), x, 0, count)
		val y = model.run(x)
		if (y.size != count * 3) throw IllegalStateException("salida de ${y.size} para $count")
		val skip = ((emitted - from) * 3).toInt()
		val take = BLOCK * 3
		ensureOut(take)
		System.arraycopy(y, skip, out, outHead + outLen, take)
		outLen += take
		emitted += BLOCK
		// Lo anterior a (emitted - CONTEXT) ya no hace falta.
		val keepFrom = emitted - CONTEXT
		val drop = (keepFrom - base16).toInt()
		if (drop > 0) {
			val left = len16 - drop
			System.arraycopy(in16, drop, in16, 0, maxOf(left, 0))
			len16 = maxOf(left, 0)
			base16 = keepFrom
		}
	}

	private fun ensureOut(extra: Int) {
		if (outHead + outLen + extra > out.size) {
			if (outHead > 0) {
				System.arraycopy(out, outHead, out, 0, outLen)
				outHead = 0
			}
			if (outLen + extra > out.size) out = out.copyOf(maxOf(out.size * 2, outLen + extra))
		}
	}
}
