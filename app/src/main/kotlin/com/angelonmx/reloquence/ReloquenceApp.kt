package com.angelonmx.reloquence

import android.app.Application
import java.io.File
import timber.log.Timber

/**
 * 5.4: el punto donde la app arranca.
 *
 * Antes no había una clase Application: la pantalla de ajustes
 * plantaba Timber y el servicio hacía lo suyo. La comprobación de
 * actualizaciones vive ahora en el modelo de Ajustes y se hace una
 * sola vez al abrir la pantalla, así que aquí solo queda el registro.
 */
class ReloquenceApp : Application() {

	override fun onCreate() {
		super.onCreate()
		// 1.3.0: si el modelo de IA mató el proceso la última vez, se apaga solo.
		if (VoiceAi.crashedLastTime(this)) {
			Settings(this).aiVoiceEnabled = false
			VoiceAi.clearCrash(this)
		}
		if (Timber.forest().isEmpty()) Timber.plant(Timber.DebugTree())
		DirectBoot.storage(this)
			.getSharedPreferences("${packageName}_preferences", MODE_PRIVATE)
			.edit()
			.remove("sidon_enhance")
			.apply()
		Thread({
			val legacyModels = File(noBackupFilesDir, "sidon-int8")
			if (legacyModels.exists() && !legacyModels.deleteRecursively()) {
				Timber.w("No se pudieron eliminar los modelos Sidon obsoletos")
			}
		}, "legacy-model-cleanup").apply { isDaemon = true }.start()
	}
}
