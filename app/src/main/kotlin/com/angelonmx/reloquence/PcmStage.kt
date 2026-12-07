package com.angelonmx.reloquence

/** Una etapa de audio PCM16 mono en el sitio, con retraso fijo. */
interface PcmStage {
	/** Procesa [n] bytes de [buffer] en el sitio. */
	fun process(buffer: ByteArray, n: Int)

	/** Bytes de silencio que hay que pasar al final para vaciarla. */
	val tailBytes: Int
}
