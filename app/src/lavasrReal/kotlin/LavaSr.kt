package com.angelonmx.reloquence

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.sin
import java.io.File
import java.nio.FloatBuffer
import timber.log.Timber

/**
 * Compilación de prueba de LavaSR: los modelos (ONNX, Apache-2.0,
 * https://github.com/Topping1/LavaSR-ONNX) vienen dentro del APK y se
 * copian una vez a disco porque ONNX Runtime necesita el archivo de
 * pesos junto al modelo.
 */
internal object LavaSr {
	const val available = true

	@Volatile private var app: Context? = null
	@Volatile private var net: LavaNet? = null
	private var failed = false
	private var loading = false

	/** Estado visible en Ajustes (solo en esta compilación de prueba). */
	var status by mutableStateOf("")
		private set

	private fun logFile(): File? =
		app?.let { File(File(it.noBackupFilesDir, "lavasr").apply { mkdirs() }, "log.txt") }

	/** Migas de pan: si el proceso muere en código nativo, queda la última. */
	fun log(msg: String) {
		Timber.i("LavaSR: %s", msg)
		status = msg
		try {
			logFile()?.appendText("${System.currentTimeMillis()} $msg\n")
		} catch (_: Throwable) {
		}
	}

	fun attach(context: Context) {
		if (app == null) {
			app = context.applicationContext
			try {
				val last = logFile()?.takeIf { it.exists() }?.readLines()?.lastOrNull()
				if (last != null) {
					val text = last.substringAfter(' ')
					status = if (text.startsWith("OK") || text.startsWith("ERROR")) text
					else "La app se cerró justo después de: $text"
				}
			} catch (_: Throwable) {
			}
		}
	}

	/** Nunca bloquea la voz: si el modelo no está cargado, carga en segundo plano y esta frase sale sin LavaSR. */
	@Synchronized
	fun stage(): PcmStage? {
		val ready = net
		if (ready != null) return SafeStage(LavaStage(ready))
		if (!failed && !loading) startLoad(selfTest = false)
		return null
	}

	/** Botón de prueba: carga y procesa un segundo de seno, sin tocar la voz. */
	@Synchronized
	fun selfTest() {
		if (loading) return
		failed = false
		startLoad(selfTest = true)
	}

	private fun startLoad(selfTest: Boolean) {
		loading = true
		Thread {
			try {
				if (net == null) net = load()
				val ready = net
				if (ready == null) {
					failed = true
				} else if (selfTest) {
					val seg = FloatArray(LavaDsp.WINDOW) { (0.3 * sin(2 * PI * 300 * it / 48000)).toFloat() }
					var total = 0L
					for (n in 1..3) {
						val t0 = System.nanoTime()
						LavaDsp.enhance(seg, ready) { step -> log("Prueba, ventana $n, paso: $step") }
						val ms = (System.nanoTime() - t0) / 1_000_000
						total += ms
						log("Prueba, ventana $n lista en $ms ms")
					}
					log("OK prueba: 3 ventanas, media ${total / 3} ms por ventana de 0,34 s")
				}
			} catch (t: Throwable) {
				failed = true
				log("ERROR en la prueba: ${t.javaClass.simpleName}: ${t.message}")
			} finally {
				loading = false
			}
		}.start()
	}

	/** Si algo falla en pleno audio, se apaga y deja pasar el audio sin tocar. */
	private class SafeStage(private val inner: LavaStage) : PcmStage {
		private var broken = false
		override val tailBytes: Int get() = inner.tailBytes
		override fun process(buffer: ByteArray, n: Int) {
			if (broken) return
			try {
				inner.process(buffer, n)
			} catch (t: Throwable) {
				broken = true
				log("ERROR en el audio: ${t.javaClass.simpleName}: ${t.message}")
			}
		}
	}

	private fun load(): LavaNet? {
		val context = app ?: return null
		return try {
			log("Copiando modelos")
			val dir = File(context.noBackupFilesDir, "lavasr").apply { mkdirs() }
			val files = listOf(
				"enhancer_backbone.onnx", "enhancer_backbone.onnx.data",
				"enhancer_spec_head.onnx", "enhancer_spec_head.onnx.data"
			)
			for (name in files) {
				val target = File(dir, name)
				val size = context.assets.openFd("lavasr/$name").use { it.length }
				if (!target.exists() || target.length() != size) {
					context.assets.open("lavasr/$name").use { input ->
						target.outputStream().use { input.copyTo(it) }
					}
				}
			}
			log("Iniciando ONNX Runtime")
			val env = OrtEnvironment.getEnvironment()
			val options = OrtSession.SessionOptions().apply {
				setIntraOpNumThreads(2)
				setInterOpNumThreads(1)
				addConfigEntry("mlas.disable_kleidiai", "1")
				setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
			}
			log("Cargando modelo 1")
			val backbone = env.createSession(File(dir, "enhancer_backbone.onnx").path, options)
			log("Cargando modelo 2")
			val head = env.createSession(File(dir, "enhancer_spec_head.onnx").path, options)
			val backIn = backbone.inputNames.first()
			val headIn = head.inputNames.first()
			log("OK modelos cargados")
			LavaNet { mel, frames ->
				val shape = longArrayOf(1, LavaDsp.MELS.toLong(), frames.toLong())
				OnnxTensor.createTensor(env, FloatBuffer.wrap(mel), shape).use { input ->
					backbone.run(mapOf(backIn to input)).use { hidden ->
						val h = hidden.get(0) as OnnxTensor
						head.run(mapOf(headIn to h)).use { spec ->
							val re = (spec.get(0) as OnnxTensor).floatBuffer
							val im = (spec.get(1) as OnnxTensor).floatBuffer
							val a = FloatArray(re.remaining())
							val b = FloatArray(im.remaining())
							re.get(a)
							im.get(b)
							arrayOf(a, b)
						}
					}
				}
			}
		} catch (t: Throwable) {
			log("ERROR al cargar: ${t.javaClass.simpleName}: ${t.message}")
			null
		}
	}
}
