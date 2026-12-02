package com.angelonmx.reloquence

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.os.StatFs
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal object SidonModels {
	private const val REVISION = "a6dce244cbcd0361ef79c030e246e6f9671770c1"
	private const val BASE_URL = "https://huggingface.co/soniqo/Sidon-ONNX/resolve/$REVISION/int8"
	private const val PREDICTOR_SIZE = 195_258_154L
	private const val VOCODER_SIZE = 105_055_596L
	private const val PREDICTOR_SHA256 = "ff50dc41f309903ac5dc071afb969a3f950b15e77f7e226222fd0011e76910c7"
	private const val VOCODER_SHA256 = "b2598f7fae8913ee42a4ddedc4bb50ccd76f15546ec1f93520c19187f4a33644"
	private const val BUFFER_SIZE = 128 * 1024

	@Volatile private var activeConnection: HttpURLConnection? = null

	data class Files(val predictor: File, val vocoder: File)

	fun files(context: Context): Files {
		val directory = File(context.noBackupFilesDir, "sidon-int8")
		return Files(
			File(directory, "sidon-predictor.onnx"),
			File(directory, "sidon-vocoder.onnx")
		)
	}

	fun isInstalled(context: Context): Boolean {
		val model = files(context)
		return model.predictor.isFile && model.predictor.length() == PREDICTOR_SIZE &&
			model.vocoder.isFile && model.vocoder.length() == VOCODER_SIZE
	}

	fun cancelDownload() {
		activeConnection?.disconnect()
	}

	suspend fun download(
		context: Context,
		onProgress: suspend (downloaded: Long, total: Long) -> Unit
	): Files = withContext(Dispatchers.IO) {
		val model = files(context)
		val directory = model.predictor.parentFile
			?: throw IOException("No se pudo crear el directorio del modelo.")
		if (!directory.exists() && !directory.mkdirs()) {
			throw IOException("No se pudo crear el directorio del modelo.")
		}

		val predictorValid = validModel(model.predictor, PREDICTOR_SIZE, PREDICTOR_SHA256)
		val vocoderValid = validModel(model.vocoder, VOCODER_SIZE, VOCODER_SHA256)
		val needed = (if (predictorValid) 0L else PREDICTOR_SIZE) +
			(if (vocoderValid) 0L else VOCODER_SIZE)
		val available = StatFs(context.noBackupFilesDir.absolutePath).availableBytes
		if (available < needed + 16L * 1024 * 1024) {
			throw IOException("Se necesitan al menos ${formatMiB(needed + 16L * 1024 * 1024)} MiB libres.")
		}

		val total = PREDICTOR_SIZE + VOCODER_SIZE
		var downloaded = (if (predictorValid) PREDICTOR_SIZE else 0L) +
			(if (vocoderValid) VOCODER_SIZE else 0L)
		onProgress(downloaded, total)
		if (!predictorValid) {
			downloadFile(
				File(directory, "sidon-predictor.onnx"),
				File(directory, "sidon-predictor.onnx.part"),
				"$BASE_URL/sidon-predictor.onnx",
				PREDICTOR_SIZE,
				PREDICTOR_SHA256
			) { count ->
				downloaded = count
				onProgress(downloaded, total)
			}
		}
		if (!vocoderValid) {
			downloadFile(
				File(directory, "sidon-vocoder.onnx"),
				File(directory, "sidon-vocoder.onnx.part"),
				"$BASE_URL/sidon-vocoder.onnx",
				VOCODER_SIZE,
				VOCODER_SHA256
			) { count ->
				downloaded = PREDICTOR_SIZE + count
				onProgress(downloaded, total)
			}
		}
		if (!isInstalled(context)) throw IOException("La descarga del modelo quedó incompleta.")
		model
	}

	private suspend fun downloadFile(
		destination: File,
		temporary: File,
		url: String,
		expectedSize: Long,
		expectedSha256: String,
		onBytes: suspend (Long) -> Unit
	) {
		temporary.delete()
		val connection = (URL(url).openConnection() as HttpURLConnection).apply {
			instanceFollowRedirects = true
			connectTimeout = 20_000
			readTimeout = 60_000
			setRequestProperty("User-Agent", "Reloquence")
		}
		activeConnection = connection
		try {
			val status = connection.responseCode
			if (status != HttpURLConnection.HTTP_OK) {
				throw IOException("El servidor del modelo respondió HTTP $status.")
			}
			val digest = MessageDigest.getInstance("SHA-256")
			var count = 0L
			var lastReport = 0L
			BufferedInputStream(connection.inputStream, BUFFER_SIZE).use { input ->
				BufferedOutputStream(FileOutputStream(temporary), BUFFER_SIZE).use { output ->
					val buffer = ByteArray(BUFFER_SIZE)
					while (true) {
						currentCoroutineContext().ensureActive()
						val read = input.read(buffer)
						if (read < 0) break
						if (read == 0) continue
						count += read
						if (count > expectedSize) throw IOException("El archivo descargado excede el tamaño esperado.")
						digest.update(buffer, 0, read)
						output.write(buffer, 0, read)
						if (count - lastReport >= 512 * 1024L) {
							lastReport = count
							onBytes(count)
						}
					}
				}
			}
			currentCoroutineContext().ensureActive()
			if (count != expectedSize) throw IOException("Descarga incompleta: se recibieron $count de $expectedSize bytes.")
			val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
			if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
				throw IOException("La verificación SHA-256 del modelo falló.")
			}
			if (destination.exists() && !destination.delete()) {
				throw IOException("No se pudo reemplazar el archivo del modelo.")
			}
			if (!temporary.renameTo(destination)) {
				throw IOException("No se pudo guardar el archivo del modelo.")
			}
			onBytes(count)
		} catch (cancelled: CancellationException) {
			throw cancelled
		} finally {
			if (activeConnection === connection) activeConnection = null
			connection.disconnect()
			if (temporary.exists()) temporary.delete()
		}
	}

	private fun validModel(file: File, expectedSize: Long, expectedSha256: String): Boolean {
		if (!file.isFile || file.length() != expectedSize) return false
		val digest = MessageDigest.getInstance("SHA-256")
		file.inputStream().buffered(BUFFER_SIZE).use { input ->
			val buffer = ByteArray(BUFFER_SIZE)
			while (true) {
				val read = input.read(buffer)
				if (read < 0) break
				digest.update(buffer, 0, read)
			}
		}
		return digest.digest().joinToString("") { "%02x".format(it) }
			.equals(expectedSha256, ignoreCase = true)
	}

	private fun formatMiB(bytes: Long): Long = (bytes + 1024 * 1024 - 1) / (1024 * 1024)
}

/**
 * Sidon is an offline clip restorer, so each bounded PCM chunk is processed
 * after synthesis and resampled back to the engine's configured rate.
 */
internal class SidonRestorer(private val model: SidonModels.Files) : AutoCloseable {
	private val environment = OrtEnvironment.getEnvironment()
	private val predictor: OrtSession
	private val vocoder: OrtSession

	init {
		val options = OrtSession.SessionOptions().apply {
			setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
			setIntraOpNumThreads(2)
			setInterOpNumThreads(1)
			setCPUArenaAllocator(false)
			setMemoryPatternOptimization(false)
		}
		var openedPredictor: OrtSession? = null
		try {
			val opened = environment.createSession(model.predictor.absolutePath, options)
			openedPredictor = opened
			predictor = opened
			vocoder = environment.createSession(model.vocoder.absolutePath, options)
		} catch (failure: Throwable) {
			try {
				openedPredictor?.close()
			} catch (closeFailure: Throwable) {
				failure.addSuppressed(closeFailure)
			}
			try {
				options.close()
			} catch (closeFailure: Throwable) {
				failure.addSuppressed(closeFailure)
			}
			throw failure
		}
		options.close()
	}

	@Synchronized
	fun restore(pcm: ByteArray, sampleRate: Int): ByteArray {
		require(sampleRate > 0 && pcm.size % 2 == 0)
		val source = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
		val input = FloatArray(pcm.size / 2) { source.short.toInt() / 32768f }
		val output = FloatArray(input.size)
		val chunkSize = sampleRate * CHUNK_SECONDS
		val overlap = sampleRate / 2
		var start = 0
		var written = 0
		while (start < input.size) {
			val end = min(input.size, start + chunkSize)
			val chunk = input.copyOfRange(start, end)
			val restored = restoreChunk(chunk, sampleRate)
			val fitting = fitLength(restored, chunk.size)
			val overlapCount = min(overlap, min(written - start, fitting.size).coerceAtLeast(0))
			for (i in 0 until overlapCount) {
				val mix = (i + 1f) / (overlapCount + 1f)
				output[start + i] = output[start + i] * (1f - mix) + fitting[i] * mix
			}
			for (i in overlapCount until fitting.size) {
				val at = start + i
				if (at < output.size) output[at] = fitting[i]
			}
			written = max(written, min(output.size, start + fitting.size))
			if (end == input.size) break
			start = end - overlap
		}
		val bytes = ByteArray(output.size * 2)
		val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
		output.forEach { sample ->
			buffer.putShort((sample.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
		}
		return bytes
	}

	private fun restoreChunk(audio: FloatArray, sampleRate: Int): FloatArray {
		val at16k = SidonAudio.resample(audio, sampleRate, INPUT_RATE)
		val (features, frames) = SidonAudio.features(at16k)
		if (frames == 0) return audio
		val predicted = runGraph(
			predictor, "input_features", features,
			longArrayOf(1, frames.toLong(), FEATURE_DIM.toLong())
		)
		val restored48k = runGraph(
			vocoder, "features", predicted,
			longArrayOf(1, frames.toLong(), HIDDEN_DIM.toLong())
		)
		if (restored48k.isEmpty() || restored48k.any { !it.isFinite() }) {
			throw IllegalStateException("Sidon devolvió muestras vacías o no finitas.")
		}
		return SidonAudio.resample(restored48k, OUTPUT_RATE, sampleRate)
	}

	private fun runGraph(
		session: OrtSession,
		inputName: String,
		data: FloatArray,
		shape: LongArray
	): FloatArray {
		val input = ByteBuffer.allocateDirect(data.size * Float.SIZE_BYTES)
			.order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); flip() }
		OnnxTensor.createTensor(environment, input, shape).use { tensor ->
			session.run(mapOf(inputName to tensor)).use { result ->
				val output = result[0] as OnnxTensor
				val values = output.floatBuffer
				return FloatArray(values.remaining()).also(values::get)
			}
		}
	}

	@Synchronized
	override fun close() {
		vocoder.close()
		predictor.close()
	}

	private fun fitLength(input: FloatArray, length: Int): FloatArray {
		if (input.size == length) return input
		if (input.isEmpty()) return FloatArray(length)
		return FloatArray(length) { i ->
			val source = i.toDouble() * input.size / length
			val left = floor(source).toInt().coerceIn(0, input.lastIndex)
			val right = min(left + 1, input.lastIndex)
			val fraction = (source - left).toFloat()
			input[left] * (1f - fraction) + input[right] * fraction
		}
	}

	private companion object {
		const val INPUT_RATE = 16_000
		const val OUTPUT_RATE = 48_000
		const val FEATURE_DIM = 160
		const val HIDDEN_DIM = 1_024
		const val CHUNK_SECONDS = 10
	}
}

internal object SidonRuntime {
	private const val MIN_FREE_MEMORY_BYTES = 1536L * 1024 * 1024
	private val lock = Any()
	@Volatile private var restorer: SidonRestorer? = null

	fun ready(): SidonRestorer? = restorer

	fun prepare(context: Context): SidonRestorer {
		synchronized(lock) {
			restorer?.let {
				Diagnostics.log(context, "sidon", "event" to "ready_cached")
				return it
			}
			val memory = ActivityManager.MemoryInfo()
			(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
				.getMemoryInfo(memory)
			if (memory.availMem < MIN_FREE_MEMORY_BYTES) {
				throw IOException(context.getString(R.string.sidon_insufficient_memory))
			}

			val startedAt = SystemClock.elapsedRealtime()
			Diagnostics.log(context, "sidon", "event" to "sessions_opening")
			val opened = SidonRestorer(SidonModels.files(context))
			try {
				Diagnostics.log(context, "sidon", "event" to "sessions_ready")
				Diagnostics.log(context, "sidon", "event" to "smoke_test_start")
				val smokeAudio = opened.restore(ByteArray(32_000), 16_000)
				if (smokeAudio.size != 32_000) {
					throw IOException("Sidon no generó una salida válida.")
				}
			} catch (failure: Throwable) {
				try {
					opened.close()
				} catch (closeFailure: Throwable) {
					failure.addSuppressed(closeFailure)
				}
				throw failure
			}
			restorer = opened
			Diagnostics.log(
				context, "sidon",
				"event" to "inference_ready",
				"elapsed_ms" to (SystemClock.elapsedRealtime() - startedAt).toString()
			)
			return opened
		}
	}

	fun release(context: Context) {
		synchronized(lock) {
			if (Settings(context).sidonEnhance) return
			val previous = restorer
			restorer = null
			previous?.close()
		}
	}
}

internal object SidonAudio {
	private const val FRAME = 400
	private const val HOP = 160
	private const val FFT = 512
	private const val MEL_BINS = 80
	private const val FEATURE_DIM = MEL_BINS * 2
	private const val EPSILON = 1.1920928955078125e-7f
	private const val CMVN_EPSILON = 1e-5
	private val window = FloatArray(FRAME) { i ->
		(0.5 - 0.5 * cos(2.0 * PI * i / (FRAME - 1))).pow(0.85).toFloat()
	}
	private val melWeights = makeMelWeights()

	fun features(audio: FloatArray): Pair<FloatArray, Int> {
		if (audio.size < FRAME) return FloatArray(0) to 0
		val frames = 1 + (audio.size - FRAME) / HOP
		if (frames < 2) return FloatArray(0) to 0
		val logMel = FloatArray(frames * MEL_BINS)
		val re = FloatArray(FFT)
		val im = FloatArray(FFT)
		val frame = FloatArray(FFT)
		for (t in 0 until frames) {
			val offset = t * HOP
			var mean = 0.0
			for (i in 0 until FRAME) {
				frame[i] = audio[offset + i] * 32768f
				mean += frame[i]
			}
			mean /= FRAME
			for (i in 0 until FRAME) frame[i] = (frame[i] - mean).toFloat()
			for (i in FRAME - 1 downTo 1) frame[i] -= 0.97f * frame[i - 1]
			frame[0] *= 0.03f
			for (i in 0 until FRAME) frame[i] *= window[i]
			for (i in FRAME until FFT) frame[i] = 0f
			fft(frame, re, im)
			for (mel in 0 until MEL_BINS) {
				var energy = 0f
				val base = mel * (FFT / 2 + 1)
				for (bin in 0..FFT / 2) {
					energy += (re[bin] * re[bin] + im[bin] * im[bin]) * melWeights[base + bin]
				}
				logMel[t * MEL_BINS + mel] = ln(max(energy, EPSILON))
			}
		}
		for (mel in 0 until MEL_BINS) {
			var sum = 0.0
			for (t in 0 until frames) sum += logMel[t * MEL_BINS + mel]
			val mean = sum / frames
			var variance = 0.0
			for (t in 0 until frames) {
				val delta = logMel[t * MEL_BINS + mel] - mean
				variance += delta * delta
			}
			variance = if (frames > 1) variance / (frames - 1) else 0.0
			val inverseStd = 1.0 / sqrt(variance + CMVN_EPSILON)
			for (t in 0 until frames) {
				val at = t * MEL_BINS + mel
				logMel[at] = ((logMel[at] - mean) * inverseStd).toFloat()
			}
		}
		val stackedFrames = frames / 2
		val stacked = FloatArray(stackedFrames * FEATURE_DIM)
		for (t in 0 until stackedFrames) {
			logMel.copyInto(stacked, t * FEATURE_DIM, 2 * t * MEL_BINS, (2 * t + 1) * MEL_BINS)
			logMel.copyInto(stacked, t * FEATURE_DIM + MEL_BINS, (2 * t + 1) * MEL_BINS, (2 * t + 2) * MEL_BINS)
		}
		return stacked to stackedFrames
	}

	fun resample(input: FloatArray, fromRate: Int, toRate: Int): FloatArray {
		if (fromRate == toRate || input.isEmpty()) return input
		require(fromRate > 0 && toRate > 0)
		val output = FloatArray((input.size.toLong() * toRate / fromRate).toInt())
		val cutoff = min(1.0, toRate.toDouble() / fromRate)
		val radius = 16
		for (i in output.indices) {
			val position = i.toDouble() * fromRate / toRate
			val center = floor(position).toInt()
			var sum = 0.0
			var weightSum = 0.0
			for (tap in -radius..radius) {
				val distance = position - (center + tap)
				if (abs(distance) >= radius) continue
				val x = distance * cutoff
				val sinc = if (abs(x) < 1e-9) 1.0 else sin(PI * x) / (PI * x)
				val windowPosition = (distance / radius + 1.0) * 0.5
				val blackman = 0.42 - 0.5 * cos(2 * PI * windowPosition) +
					0.08 * cos(4 * PI * windowPosition)
				val weight = sinc * blackman * cutoff
				val source = (center + tap).coerceIn(0, input.lastIndex)
				sum += input[source] * weight
				weightSum += weight
			}
			output[i] = if (weightSum != 0.0) (sum / weightSum).toFloat() else 0f
		}
		return output
	}

	private fun fft(input: FloatArray, real: FloatArray, imaginary: FloatArray) {
		for (i in 0 until FFT) {
			real[i] = input[i]
			imaginary[i] = 0f
		}
		var j = 0
		for (i in 1 until FFT) {
			var bit = FFT shr 1
			while (j and bit != 0) {
				j = j xor bit
				bit = bit shr 1
			}
			j = j xor bit
			if (i < j) {
				val r = real[i]; real[i] = real[j]; real[j] = r
				val im = imaginary[i]; imaginary[i] = imaginary[j]; imaginary[j] = im
			}
		}
		var length = 2
		while (length <= FFT) {
			val angle = -2.0 * PI / length
			val stepR = cos(angle).toFloat()
			val stepI = sin(angle).toFloat()
			for (start in 0 until FFT step length) {
				var wr = 1f
				var wi = 0f
				for (offset in 0 until length / 2) {
					val even = start + offset
					val odd = even + length / 2
					val tr = wr * real[odd] - wi * imaginary[odd]
					val ti = wr * imaginary[odd] + wi * real[odd]
					real[odd] = real[even] - tr
					imaginary[odd] = imaginary[even] - ti
					real[even] += tr
					imaginary[even] += ti
					val nextWr = wr * stepR - wi * stepI
					wi = wr * stepI + wi * stepR
					wr = nextWr
				}
			}
			length = length shl 1
		}
	}

	private fun makeMelWeights(): FloatArray {
		val bins = FFT / 2 + 1
		val weights = FloatArray(MEL_BINS * bins)
		fun hzToMel(hz: Double) = 1127.0 * ln(1.0 + hz / 700.0)
		val minMel = hzToMel(20.0)
		val delta = (hzToMel(8000.0) - minMel) / (MEL_BINS + 1)
		for (mel in 0 until MEL_BINS) {
			val left = minMel + mel * delta
			val center = minMel + (mel + 1) * delta
			val right = minMel + (mel + 2) * delta
			for (bin in 0 until FFT / 2) {
				val value = hzToMel(16000.0 * bin / FFT)
				if (value > left && value < right) {
					val weight = min((value - left) / (center - left), (right - value) / (right - center))
					weights[mel * bins + bin] = max(weight, 0.0).toFloat()
				}
			}
		}
		return weights
	}
}
