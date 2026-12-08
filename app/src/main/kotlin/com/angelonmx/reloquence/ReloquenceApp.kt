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
		if (Timber.forest().isEmpty()) Timber.plant(Timber.DebugTree())
		DirectBoot.storage(this)
			.getSharedPreferences("${packageName}_preferences", MODE_PRIVATE)
			.edit()
			.remove("sidon_enhance")
			.apply()
		Thread({
			// 1.3.1: restos del modelo de IA de 1.3.0 (marca de carga).
			File(noBackupFilesDir, "mejora").deleteRecursively()
			val legacyModels = File(noBackupFilesDir, "sidon-int8")
			if (legacyModels.exists() && !legacyModels.deleteRecursively()) {
				Timber.w("No se pudieron eliminar los modelos Sidon obsoletos")
			}
		}, "legacy-model-cleanup").apply { isDaemon = true }.start()
	}
}
