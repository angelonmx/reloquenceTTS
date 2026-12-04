package com.angelonmx.reloquence

import android.content.Context

/** Compilaciones normales: LavaSR no está. El interruptor no se muestra. */
internal object LavaSr {
	const val available = false
	fun attach(context: Context) {}
	fun stage(): PcmStage? = null
	val status: String = ""
	fun selfTest() {}
}
