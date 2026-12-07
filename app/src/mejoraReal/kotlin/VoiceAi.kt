package com.angelonmx.reloquence

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.os.Build
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * 1.3.0: mejora de la voz con un modelo de IA pequeño (opcional).
 *
 * El modelo no va dentro de la app: se descarga una vez, con permiso
 * del usuario, a la carpeta privada de la app. Recibe audio a 16 kHz
 * y devuelve audio a 48 kHz (tres veces más muestras). Funciona con
 * ONNX Runtime de Microsoft (MIT).
 *
 * Solo actúa cuando la frecuencia de muestreo de la voz es 48 kHz.
 * Si algo falla, el audio pasa sin tocar: la voz nunca se corta por
 * esto, y si el proceso muriera dentro del código nativo, la marca
 * de [crashedLastTime] apaga el interruptor en el siguiente arranque.
 */
internal object VoiceAi {
	val available: Boolean get() = Build.VERSION.SDK_INT >= 24

	/** Dónde está el modelo y cómo comprobarlo. */
	private const val MODEL_URL =
		"https://github.com/angelonmx/reloquenceTTS/releases/download/modelo-mejora-1/mejora-voz.onnx"
	private const val MODEL_SHA256 = "6adec6c1e9857698d37061390efd09b2af669cc0f7866f24ff3abf05aa7caab1"
	private const val MODEL_SIZE = 582039L

	private const val IN_RATE = 16_000
	const val OUT_RATE = 48_000

	@Volatile private var session: OrtSession? = null
	@Volatile private var env: OrtEnvironment? = null
	@Volatile private var loading = false
	@Volatile private var failed = false
	@Volatile private var cancel = false

	private fun dir(context: Context) = File(context.noBackupFilesDir, "mejora").apply { mkdirs() }
	private fun modelFile(context: Context) = File(dir(context), "mejora-voz.onnx")
	private fun marker(context: Context) = File(dir(context), "en-uso")

	fun isDownloaded(context: Context): Boolean =
		modelFile(context).let { it.exists() && it.length() == MODEL_SIZE }

	/** Hubo una carga o inferencia que no terminó: el proceso murió. */
	fun crashedLastTime(context: Context): Boolean = marker(context).exists()

	fun clearCrash(context: Context) {
		marker(context).delete()
	}

	/** Baja el modelo. [onProgress] da el porcentaje; [onDone] true si quedó listo. */
	fun download(context: Context, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit): Thread {
		cancel = false
		val app = context.applicationContext
		val t = Thread {
			var ok = false
			val part = File(dir(app), "mejora-voz.onnx.part")
			try {
				val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
				conn.connectTimeout = 15_000
				conn.readTimeout = 30_000
				conn.instanceFollowRedirects = true
				conn.setRequestProperty("User-Agent", "reloquenceTTS")
				if (conn.responseCode == 200) {
					val total = conn.contentLengthLong.takeIf { it > 0 } ?: MODEL_SIZE
					val sha = MessageDigest.getInstance("SHA-256")
					conn.inputStream.use { input ->
						part.outputStream().use { out ->
							val buf = ByteArray(16 * 1024)
							var done = 0L
							while (!cancel) {
								val n = input.read(buf)
								if (n < 0) break
								out.write(buf, 0, n)
								sha.update(buf, 0, n)
								done += n
								onProgress(((done * 100) / total).toInt().coerceIn(0, 100))
							}
						}
					}
					val hex = sha.digest().joinToString("") { "%02x".format(it) }
					if (!cancel && part.length() == MODEL_SIZE && hex == MODEL_SHA256) {
						val target = modelFile(app)
						target.delete()
						ok = part.renameTo(target)
					}
				}
				conn.disconnect()
			} catch (t: Throwable) {
				Timber.w(t, "mejora: la descarga falló")
			} finally {
				if (!ok) part.delete()
			}
			onDone(ok)
		}
		t.start()
		return t
	}

	fun cancelDownload() {
		cancel = true
	}

	/**
	 * La etapa para una frase, o nada si el modelo aún no está listo.
	 * Nunca bloquea la voz: si no está cargado, carga en segundo plano y
	 * esta frase sale sin mejora.
	 */
	@Synchronized
	fun stage(context: Context): PcmStage? {
		if (!available) return null
		val ready = session
		if (ready != null) return SafeStage(AiStage(Runner(ready, env!!)))
		if (!failed && !loading && isDownloaded(context) && !crashedLastTime(context)) {
			loading = true
			val app = context.applicationContext
			Thread {
				try {
					marker(app).writeText("carga")
					val e = OrtEnvironment.getEnvironment()
					val options = OrtSession.SessionOptions().apply {
						setIntraOpNumThreads(2)
						// En Snapdragon 8 Elite las rutinas KleidiAI mataban el proceso.
						addConfigEntry("mlas.disable_kleidiai", "1")
						setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
					}
					val s = e.createSession(modelFile(app).readBytes(), options)
					// Una inferencia de prueba: si el código nativo muere, la marca queda.
					Runner(s, e).run(FloatArray(3200))
					env = e
					session = s
					marker(app).delete()
				} catch (t: Throwable) {
					failed = true
					marker(app).delete()
					Timber.w(t, "mejora: no se pudo cargar el modelo")
				} finally {
					loading = false
				}
			}.start()
		}
		return null
	}

	/** Una pasada por el modelo: [x] a 16 kHz, devuelve 3 veces más muestras a 48 kHz. */
	internal class Runner(private val s: OrtSession, private val e: OrtEnvironment) : AiModel {
		override fun run(x: FloatArray): FloatArray {
			val buf = ByteBuffer.allocateDirect(x.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
			buf.put(x)
			buf.rewind()
			OnnxTensor.createTensor(e, buf, longArrayOf(1, 1, x.size.toLong())).use { input ->
				s.run(java.util.Collections.singletonMap("x", input)).use { result ->
					val out = (result.get(0) as OnnxTensor).floatBuffer
					val y = FloatArray(out.remaining())
					out.get(y)
					return y
				}
			}
		}
	}

	/** Si algo falla en pleno audio, se apaga y deja pasar el audio sin tocar. */
	private class SafeStage(private val inner: AiStage) : PcmStage {
		private var broken = false
		override val tailBytes: Int get() = inner.tailBytes
		override fun process(buffer: ByteArray, n: Int) {
			if (broken) return
			try {
				inner.process(buffer, n)
			} catch (t: Throwable) {
				broken = true
				Timber.w(t, "mejora: falló en el audio; pasa sin tocar")
			}
		}
	}
}
