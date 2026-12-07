package com.angelonmx.reloquence

import android.content.Context

/** Edición Lite: la mejora de voz con IA no está. */
internal object VoiceAi {
	const val available = false
	const val OUT_RATE = 48_000
	fun stage(context: Context): PcmStage? = null
	fun crashedLastTime(context: Context) = false
	fun clearCrash(context: Context) {}
}
