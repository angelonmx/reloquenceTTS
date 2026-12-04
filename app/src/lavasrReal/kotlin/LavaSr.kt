package com.angelonmx.reloquence

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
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
	private var net: LavaNet? = null
	private var failed = false

	fun attach(context: Context) {
		app = context.applicationContext
	}

	@Synchronized
	fun stage(): PcmStage? {
		val ready = net ?: if (failed) null else load()?.also { net = it }
		if (ready == null) {
			failed = true
			return null
		}
		return LavaStage(ready)
	}

	private fun load(): LavaNet? {
		val context = app ?: return null
		return try {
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
			val env = OrtEnvironment.getEnvironment()
			val options = OrtSession.SessionOptions().apply {
				setIntraOpNumThreads(2)
				setInterOpNumThreads(1)
				setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
			}
			val backbone = env.createSession(File(dir, "enhancer_backbone.onnx").path, options)
			val head = env.createSession(File(dir, "enhancer_spec_head.onnx").path, options)
			val backIn = backbone.inputNames.first()
			val headIn = head.inputNames.first()
			Timber.i("LavaSR cargado")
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
			Timber.e(t, "LavaSR no pudo cargarse")
			null
		}
	}
}
