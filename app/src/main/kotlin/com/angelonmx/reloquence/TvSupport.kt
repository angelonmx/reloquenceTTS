package com.angelonmx.reloquence

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Android TV: lo poco que la pantalla de ajustes necesita para que
 * se pueda manejar con el control remoto.
 *
 * En un televisor no hay dedo ni pantalla táctil: el foco es lo único
 * que existe. Compose ya hace que cada fila pulsable sea enfocable y
 * que la cruz mueva el foco, pero le faltan tres cosas que en un
 * teléfono nadie nota y en una tele se notan todas:
 *
 *  - al abrir la pantalla no hay nada enfocado, así que el control
 *    parece muerto hasta que el sistema elige algo;
 *  - el resalte de foco de Material es un velo muy tenue, invisible
 *    a tres metros;
 *  - una fila enfocada fuera de la ventana no siempre se ve.
 *
 * Nada de esto se compone en un teléfono: [isTelevision] devuelve
 * false y las tres funciones se van. La experiencia móvil y la de
 * TalkBack en el teléfono quedan exactamente como estaban.
 */

/** ¿La app está corriendo en un televisor? */
internal fun isTelevision(context: Context): Boolean =
	context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

/**
 * Resalte de foco para el control remoto: un fondo tenue y un borde
 * de 2 dp cuando la fila tiene el foco, y la fila se trae a la vista
 * si el foco la dejó fuera de la ventana.
 *
 * Se pone antes del `clickable` (o del `selectable`) de la fila:
 * `onFocusChanged` tiene que ir antes del modificador de foco que
 * observa. En un teléfono el borde solo aparece con foco de teclado,
 * que es lo mismo que ya pasaba, así que no cambia nada.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.tvFocusHighlight(shape: Shape = RoundedCornerShape(10.dp)): Modifier {
	var focused by remember { mutableStateOf(false) }
	val requester = remember { BringIntoViewRequester() }
	val scope = rememberCoroutineScope()
	val accent = MaterialTheme.colorScheme.primary
	return this
		.bringIntoViewRequester(requester)
		.background(if (focused) accent.copy(alpha = 0.16f) else Color.Transparent, shape)
		.then(if (focused) Modifier.border(2.dp, accent, shape) else Modifier)
		.onFocusChanged { state ->
			focused = state.isFocused
			if (state.isFocused) {
				scope.launch { runCatching { requester.bringIntoView() } }
			}
		}
}

/**
 * Punto de arranque del foco en el control remoto.
 *
 * Es una caja de un píxel, sin nada dibujado, arriba de todo: cuando
 * recibe el foco lo pasa hacia abajo, a la primera fila del apartado
 * que se está viendo. Se vuelve a pedir en cada cambio de apartado,
 * así que al entrar a una sección el foco queda en su primera fila y
 * al volver queda otra vez en la primera tarjeta.
 *
 * Si el apartado no tiene nada enfocable debajo, el foco se queda en
 * la caja y el usuario sale con la cruz; no se pierde.
 */
@Composable
internal fun TvInitialFocus(route: String) {
	if (!isTelevision(LocalContext.current)) return
	val requester = remember { FocusRequester() }
	val focus = LocalFocusManager.current
	LaunchedEffect(route) {
		// Un cuadro para que el contenido del apartado nuevo ya esté
		// medido cuando se busca qué enfocar.
		withFrameNanos { }
		runCatching { requester.requestFocus() }
	}
	Box(
		modifier = Modifier
			.size(1.dp)
			.focusRequester(requester)
			.onFocusChanged { if (it.isFocused) focus.moveFocus(FocusDirection.Down) }
			.focusable()
	)
}
