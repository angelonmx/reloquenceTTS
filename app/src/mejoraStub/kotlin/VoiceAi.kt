package com.angelonmx.reloquence

import android.content.Context

/** Edición Lite: el modelo de mejora de voz no está. */
internal object VoiceAi {
	const val available = false
	const val OUT_RATE = 48_000
	fun clearCrash(context: Context) {}
	fun isDownloaded(context: Context) = false
	fun stage(context: Context): PcmStage? = null
	fun download(context: Context, onProgress: (Int) -> Unit, onDone: (Boolean) -> Unit): Any? = null
	fun cancelDownload() {}
	/** El interruptor se apaga si la última carga o inferencia mató al proceso. */
	fun crashedLastTime(context: Context) = false
}
