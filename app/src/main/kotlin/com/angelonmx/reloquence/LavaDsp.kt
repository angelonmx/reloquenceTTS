package com.angelonmx.reloquence

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 1.2.0 (prueba): la parte de señal de LavaSR, la que no es la red.
 *
 * LavaSR (extensión de ancho de banda, Apache-2.0) toma voz, la
 * baja a 16 kHz, la sube a 48 kHz, saca un espectrograma mel, pasa
 * por una red (ONNX) y reconstruye con una ISTFT; por debajo de
 * 4 kHz se queda con lo original y por encima con lo de la red.
 *
 * Todo esto es una réplica de `lavasr_core.py` del puerto ONNX
 * (https://github.com/Topping1/LavaSR-ONNX). Las pruebas de JVM
 * comparan cada paso con la salida de Python.
 */
fun interface LavaNet {
	/** [mel]: 80 x [frames] (fila por banda). Devuelve real e imaginario,
	 *  cada uno 1025 x [frames] (fila por frecuencia). */
	fun run(mel: FloatArray, frames: Int): Array<FloatArray>
}

object LavaDsp {
	const val RATE = 48_000
	const val N_FFT = 2048
	const val HOP = 512
	const val MELS = 80
	const val BINS = N_FFT / 2 + 1
	const val PAD = (N_FFT - HOP) / 2

	/** Tamaño de la ventana de trabajo (potencia de 2 para la FFT). */
	const val WINDOW = 16_384

	private val hann: DoubleArray = DoubleArray(N_FFT) { 0.5 - 0.5 * cos(2.0 * PI * it / N_FFT) }

	/** Filtro de scipy.signal.resample_poly para 1/3 y 3/1. */
	private val lp3: DoubleArray = firKaiser(61, 1.0 / 3.0, 5.0)

	private val melBank: Array<FloatArray> by lazy { buildMelBank() }

	// --- FFT radix-2 -------------------------------------------------

	fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
		val n = re.size
		var j = 0
		for (i in 1 until n) {
			var bit = n shr 1
			while (j and bit != 0) {
				j = j xor bit
				bit = bit shr 1
			}
			j = j xor bit
			if (i < j) {
				val tr = re[i]; re[i] = re[j]; re[j] = tr
				val ti = im[i]; im[i] = im[j]; im[j] = ti
			}
		}
		var len = 2
		while (len <= n) {
			val ang = 2.0 * PI / len * (if (inverse) 1 else -1)
			val wr = cos(ang)
			val wi = sin(ang)
			var i = 0
			while (i < n) {
				var cr = 1.0
				var ci = 0.0
				for (k in 0 until len / 2) {
					val a = i + k
					val b = a + len / 2
					val xr = re[b] * cr - im[b] * ci
					val xi = re[b] * ci + im[b] * cr
					re[b] = re[a] - xr
					im[b] = im[a] - xi
					re[a] += xr
					im[a] += xi
					val nr = cr * wr - ci * wi
					ci = cr * wi + ci * wr
					cr = nr
				}
				i += len
			}
			len = len shl 1
		}
		if (inverse) {
			for (i in 0 until n) {
				re[i] /= n
				im[i] /= n
			}
		}
	}

	/** rfft de [x] (largo potencia de 2): n/2+1 bins. */
	private fun rfft(x: DoubleArray, outRe: DoubleArray, outIm: DoubleArray) {
		val n = x.size
		val re = x.copyOf()
		val im = DoubleArray(n)
		fft(re, im, false)
		for (k in 0..n / 2) {
			outRe[k] = re[k]
			outIm[k] = im[k]
		}
	}

	/** irfft: n/2+1 bins a [n] muestras reales. */
	private fun irfft(specRe: DoubleArray, specIm: DoubleArray, n: Int): DoubleArray {
		val re = DoubleArray(n)
		val im = DoubleArray(n)
		for (k in 0..n / 2) {
			re[k] = specRe[k]
			im[k] = if (k == 0 || k == n / 2) 0.0 else specIm[k]
		}
		for (k in 1 until n / 2) {
			re[n - k] = specRe[k]
			im[n - k] = -specIm[k]
		}
		fft(re, im, true)
		return re
	}

	// --- Remuestreo (scipy.signal.resample_poly) ---------------------

	private fun bessel0(x: Double): Double {
		var sum = 1.0
		var term = 1.0
		val q = x * x / 4.0
		var k = 1
		while (k < 60) {
			term *= q / (k.toDouble() * k)
			sum += term
			if (term < 1e-16 * sum) break
			k++
		}
		return sum
	}

	/** scipy.signal.firwin(numtaps, cutoff, window=("kaiser", beta)),
	 *  con ganancia 1 en continua. */
	private fun firKaiser(numtaps: Int, cutoff: Double, beta: Double): DoubleArray {
		val m = (numtaps - 1) / 2.0
		val h = DoubleArray(numtaps)
		val i0b = bessel0(beta)
		for (n in 0 until numtaps) {
			val t = n - m
			val sinc = if (t == 0.0) 1.0 else sin(PI * cutoff * t) / (PI * cutoff * t)
			val r = 2.0 * n / (numtaps - 1) - 1.0
			val w = bessel0(beta * sqrt(max(0.0, 1.0 - r * r))) / i0b
			h[n] = cutoff * sinc * w
		}
		val total = h.sum()
		for (n in 0 until numtaps) h[n] /= total
		return h
	}

	/** 48 kHz a 16 kHz y de vuelta a 48 kHz, como hace LavaSR antes
	 *  de la red. Mismo largo que la entrada. */
	fun bandLimit(x: FloatArray): FloatArray {
		val half = (lp3.size - 1) / 2
		val n = x.size
		// Bajar: salida[m] = sum_j x[j] * h[3m + half - j]
		val nDown = (n + 2) / 3
		val down = DoubleArray(nDown)
		for (m in 0 until nDown) {
			val center = 3 * m + half
			var acc = 0.0
			val jLo = max(0, center - (lp3.size - 1))
			val jHi = min(n - 1, center)
			for (j in jLo..jHi) acc += x[j] * lp3[center - j]
			down[m] = acc
		}
		// Subir: salida[m] = sum_j down[j] * 3 * h[m + half - 3j]
		val out = FloatArray(n)
		for (m in 0 until n) {
			val center = m + half
			var acc = 0.0
			val jLo = max(0, (center - (lp3.size - 1) + 2) / 3)
			val jHi = min(nDown - 1, center / 3)
			for (j in jLo..jHi) {
				val k = center - 3 * j
				if (k in 0 until lp3.size) acc += down[j] * 3.0 * lp3[k]
			}
			out[m] = acc.toFloat()
		}
		return out
	}

	// --- Mel ---------------------------------------------------------

	private const val F_SP = 200.0 / 3.0
	private const val MIN_LOG_HZ = 1000.0
	private val MIN_LOG_MEL = MIN_LOG_HZ / F_SP
	private val LOGSTEP = ln(6.4) / 27.0

	private fun hzToMel(f: Double): Double =
		if (f >= MIN_LOG_HZ) MIN_LOG_MEL + ln(f / MIN_LOG_HZ) / LOGSTEP else f / F_SP

	private fun melToHz(m: Double): Double =
		if (m >= MIN_LOG_MEL) MIN_LOG_HZ * exp(LOGSTEP * (m - MIN_LOG_MEL)) else F_SP * m

	private fun buildMelBank(): Array<FloatArray> {
		val sr = 44_100.0
		val fMax = 8000.0
		val freqs = DoubleArray(BINS) { it * (sr / 2.0) / (BINS - 1) }
		val mMin = hzToMel(0.0)
		val mMax = hzToMel(fMax)
		val pts = DoubleArray(MELS + 2) { melToHz(mMin + (mMax - mMin) * it / (MELS + 1)) }
		val bank = Array(MELS) { FloatArray(BINS) }
		for (i in 0 until MELS) {
			val fdiff0 = max(pts[i + 1] - pts[i], 1e-12)
			val fdiff1 = max(pts[i + 2] - pts[i + 1], 1e-12)
			val enorm = 2.0 / max(pts[i + 2] - pts[i], 1e-12)
			for (k in 0 until BINS) {
				val lower = -(pts[i] - freqs[k]) / fdiff0
				val upper = (pts[i + 2] - freqs[k]) / fdiff1
				bank[i][k] = (max(0.0, min(lower, upper)) * enorm).toFloat()
			}
		}
		return bank
	}

	private fun reflectIndex(i: Int, n: Int): Int {
		var k = i
		if (n == 1) return 0
		val period = 2 * (n - 1)
		k = ((k % period) + period) % period
		return if (k < n) k else period - k
	}

	/** Mel logarítmico 80 x T de [x] (48 kHz). T = (n + 2*PAD - N_FFT) / HOP + 1. */
	fun mel(x: FloatArray): Pair<FloatArray, Int> {
		val padded = x.size + 2 * PAD
		val frames = (padded - N_FFT) / HOP + 1
		val out = FloatArray(MELS * frames)
		val buf = DoubleArray(N_FFT)
		val re = DoubleArray(BINS)
		val im = DoubleArray(BINS)
		val mag = FloatArray(BINS)
		for (t in 0 until frames) {
			val start = t * HOP
			for (i in 0 until N_FFT) {
				val src = reflectIndex(start + i - PAD, x.size)
				buf[i] = x[src] * hann[i]
			}
			rfft(buf, re, im)
			for (k in 0 until BINS) mag[k] = sqrt(re[k] * re[k] + im[k] * im[k]).toFloat()
			for (m in 0 until MELS) {
				var acc = 0.0f
				val row = melBank[m]
				for (k in 0 until BINS) acc += row[k] * mag[k]
				out[m * frames + t] = ln(max(acc.toDouble(), 1e-5)).toFloat()
			}
		}
		return out to frames
	}

	/** ISTFT "same" de vocos: [re]/[im] 1025 x [frames]; devuelve frames*HOP muestras. */
	fun istft(re: FloatArray, im: FloatArray, frames: Int): FloatArray {
		val size = (frames - 1) * HOP + N_FFT
		val y = DoubleArray(size)
		val env = DoubleArray(size)
		val sr = DoubleArray(BINS)
		val si = DoubleArray(BINS)
		for (t in 0 until frames) {
			for (k in 0 until BINS) {
				sr[k] = re[k * frames + t].toDouble()
				si[k] = im[k * frames + t].toDouble()
			}
			val frame = irfft(sr, si, N_FFT)
			val start = t * HOP
			for (i in 0 until N_FFT) {
				y[start + i] += frame[i] * hann[i]
				env[start + i] += hann[i] * hann[i]
			}
		}
		val outLen = size - 2 * PAD
		return FloatArray(outLen) { i ->
			(y[i + PAD] / max(env[i + PAD], 1e-8)).toFloat()
		}
	}

	/** Mezcla Linkwitz: debajo de 4 kHz lo original, encima lo mejorado.
	 *  Los dos del mismo largo, potencia de 2. */
	fun merge(enhanced: FloatArray, original: FloatArray): FloatArray {
		val n = enhanced.size
		val bins = n / 2 + 1
		val e = DoubleArray(n) { enhanced[it].toDouble() }
		val o = DoubleArray(n) { original[it].toDouble() }
		val er = DoubleArray(bins); val ei = DoubleArray(bins)
		val orr = DoubleArray(bins); val oi = DoubleArray(bins)
		rfft(e, er, ei)
		rfft(o, orr, oi)
		val cutoffBin = ((4000.0 / (RATE / 2.0)) * bins).toInt()
		val half = 256 / 2
		val start = max(0, cutoffBin - half)
		val end = min(bins, cutoffBin + half)
		val outRe = DoubleArray(bins)
		val outIm = DoubleArray(bins)
		for (k in 0 until bins) {
			val mask = when {
				k < start -> 0.0
				k >= end -> 1.0
				else -> {
					val len = end - start
					val x = -1.0 + 2.0 * (k - start) / (len - 1)
					val t = (x + 1.0) / 2.0
					3 * t * t - 2 * t * t * t
				}
			}
			outRe[k] = orr[k] + (er[k] - orr[k]) * mask
			outIm[k] = oi[k] + (ei[k] - oi[k]) * mask
		}
		val y = irfft(outRe, outIm, n)
		return FloatArray(n) { y[it].toFloat() }
	}

	/** Una ventana de [WINDOW] muestras a 48 kHz pasa por todo LavaSR. */
	fun enhance(seg: FloatArray, net: LavaNet, trace: ((String) -> Unit)? = null): FloatArray {
		trace?.invoke("bandLimit")
		val limited = bandLimit(seg)
		trace?.invoke("mel")
		val (features, frames) = mel(limited)
		trace?.invoke("modelo (frames=$frames)")
		val spec = net.run(features, frames)
		trace?.invoke("istft")
		val wave = istft(spec[0], spec[1], frames)
		val same = if (wave.size == seg.size) wave else wave.copyOf(seg.size)
		trace?.invoke("merge")
		val out = merge(same, limited)
		trace?.invoke("fin")
		return out
	}

	/** Peso de ventana para solapar-sumar con salto WINDOW/2. */
	fun overlapWeight(i: Int): Float {
		val s = sin(PI * i / WINDOW)
		return (s * s).toFloat()
	}

	fun clip(v: Float): Short =
		(abs(v).coerceAtMost(1.0f) * (if (v < 0) -32768f else 32767f)).toInt().toShort()
}

/** Una etapa de audio PCM16 mono en el sitio, con retraso fijo. */
interface PcmStage {
	/** Procesa [n] bytes de [buffer] en el sitio. */
	fun process(buffer: ByteArray, n: Int)

	/** Bytes de silencio que hay que pasar al final para vaciarla. */
	val tailBytes: Int
}

/**
 * LavaSR en flujo: ventanas de 16384 muestras con salto de 8192,
 * solapadas y sumadas con ventana de Hann. Lo de debajo de 4 kHz sale
 * exacto (los pesos suman 1 y es la misma señal), solo lo agudo cambia.
 * Retraso fijo: una ventana (unos 340 ms a 48 kHz). La salida tiene el
 * mismo largo que la entrada, así que se vacía pasando [tailBytes] de
 * silencio al final.
 */
class LavaStage(private val net: LavaNet) : PcmStage {
	private val w = LavaDsp.WINDOW
	private val h = w / 2

	private var inBuf = FloatArray(w * 3)
	private var inBase = 0L
	private var inLen = 0
	private var k = 0
	private val carry = FloatArray(h)
	private val seg = FloatArray(w)

	private var outBuf = FloatArray(w * 3)
	private var outHead = 0
	private var outLen = w // la cola arranca con una ventana de silencio

	override val tailBytes: Int get() = w * 2

	override fun process(buffer: ByteArray, n: Int) {
		val samples = n / 2
		if (samples <= 0) return
		pushInput(buffer, samples)
		while (inBase + inLen >= (k + 1).toLong() * h) {
			runWindow()
		}
		for (i in 0 until samples) {
			val v = if (outLen > 0) {
				val x = outBuf[outHead]
				outHead++
				outLen--
				x
			} else 0f
			val s = LavaDsp.clip(v).toInt()
			buffer[2 * i] = (s and 0xff).toByte()
			buffer[2 * i + 1] = ((s shr 8) and 0xff).toByte()
		}
	}

	private fun pushInput(buffer: ByteArray, samples: Int) {
		if (inLen + samples > inBuf.size) {
			inBuf = inBuf.copyOf(maxOf(inBuf.size * 2, inLen + samples))
		}
		for (i in 0 until samples) {
			val lo = buffer[2 * i].toInt() and 0xff
			val hi = buffer[2 * i + 1].toInt()
			inBuf[inLen + i] = ((hi shl 8) or lo).toShort() / 32768f
		}
		inLen += samples
	}

	/** Ventana k cubre las muestras absolutas [(k-1)*h, (k+1)*h). */
	private fun runWindow() {
		val start = (k - 1).toLong() * h
		for (i in 0 until w) {
			val abs = start + i
			seg[i] = if (abs < 0) 0f else inBuf[(abs - inBase).toInt()]
		}
		val y = LavaDsp.enhance(seg, net)
		if (k >= 1) {
			ensureOut(h)
			val base = outHead + outLen
			for (i in 0 until h) {
				outBuf[base + i] = carry[i] + LavaDsp.overlapWeight(i) * y[i]
			}
			outLen += h
		}
		for (i in 0 until h) {
			carry[i] = LavaDsp.overlapWeight(h + i) * y[h + i]
		}
		k++
		// Lo anterior a (k-1)*h ya no hace falta.
		val keepFrom = (k - 1).toLong() * h
		val drop = (keepFrom - inBase).toInt()
		if (drop > 0) {
			val left = inLen - drop
			System.arraycopy(inBuf, drop, inBuf, 0, max(left, 0))
			inLen = max(left, 0)
			inBase = keepFrom
		}
	}

	private fun ensureOut(extra: Int) {
		if (outHead + outLen + extra > outBuf.size) {
			if (outHead > 0) {
				System.arraycopy(outBuf, outHead, outBuf, 0, outLen)
				outHead = 0
			}
			if (outLen + extra > outBuf.size) {
				outBuf = outBuf.copyOf(maxOf(outBuf.size * 2, outLen + extra))
			}
		}
	}
}
