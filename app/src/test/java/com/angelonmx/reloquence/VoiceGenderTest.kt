package com.angelonmx.reloquence

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 1.3.6: el género que enseña la pantalla sale de la voz, no de un
 * cero.
 *
 * Sin nada elegido, `SettingsModel.gender` caía en 0 a secas y las
 * cuatro voces femeninas se anunciaban como hombre. Ahora cae en
 * `VoicePlan.defaultValue`, que para el género devuelve el del preset
 * de esa voz (el mismo que el motor ya usaba para hablar). Este caso
 * fija el reparto: Shelley, Bobby, Sandy y Grandma mujeres; Reed,
 * Rocko, Glen y Grandpa hombres.
 *
 * Los presets son los del motor (lang/enus/enus.settings, Voice1..8).
 */
class VoiceGenderTest {

	private fun preset(gender: Int): Map<Int, Int> = mapOf(Eci.VOICE_GENDER to gender)

	/** Los ocho de enus, en el orden de [Eci.PRESET_NAMES]. */
	private val enus = listOf(
		preset(0), preset(1), preset(1), preset(0),
		preset(0), preset(1), preset(1), preset(0)
	)

	@Test
	fun theFemaleVoicesAnnounceThemselvesAsWomen() {
		for (voice in listOf(1, 2, 5, 6)) {
			assertEquals(
				"la voz ${Eci.PRESET_NAMES[voice]} debería salir mujer",
				1,
				VoicePlan.defaultValue(Eci.VOICE_GENDER, enus[voice])
			)
		}
	}

	@Test
	fun theMaleVoicesAnnounceThemselvesAsMen() {
		for (voice in listOf(0, 3, 4, 7)) {
			assertEquals(
				"la voz ${Eci.PRESET_NAMES[voice]} debería salir hombre",
				0,
				VoicePlan.defaultValue(Eci.VOICE_GENDER, enus[voice])
			)
		}
	}

	@Test
	fun withoutAPresetItStillSaysManAndNotAnError() {
		// Si el motor aún no abrió no hay preset que leer; el cero es
		// el último recurso, no una excepción.
		assertEquals(0, VoicePlan.defaultValue(Eci.VOICE_GENDER, emptyMap()))
	}

	@Test
	fun whatTheUserChoseWinsOverTheVoice() {
		// El usuario que ya eligió género en una voz sigue mandando: el
		// plan usa su valor, no el del preset.
		val plan = VoicePlan.plan(1, mapOf(Eci.VOICE_GENDER to 0), enus[1])
		assertEquals(0, plan.value(Eci.VOICE_GENDER))
		val untouched = VoicePlan.plan(1, emptyMap(), enus[1])
		assertEquals(1, untouched.value(Eci.VOICE_GENDER))
	}
}
