package com.angelonmx.reloquence

/** La puntuación dicha por el sintetizador.
 *
 *  Apagado va el texto tal cual (la lee el lector si sabe).
 *  Encendido hay tres niveles: TODO la deletrea toda ("hola,
 *  coma, cómo estás"), ESENCIAL solo la que lleva significado
 *  (. ; : ! ? ¡ ¿ …) y NINGUNA no dice ningún nombre. En los
 *  tres, cada signo sigue haciendo su pausa: la misma que hace
 *  el motor para ese signo, para que los niveles solo cambien
 *  lo que se nombra y no cómo suena la frase.
 */
object Punctuation {

	const val ALL = 0
	const val ESSENTIAL = 1
	const val NONE = 2

	fun apply(text: String, enabled: Boolean, level: Int, lang: String, pauseMs: Int = 0): String {
		if (!enabled || text.isEmpty()) return text
		return when (level) {
			ALL -> spellAll(text, tableOf(lang), pauseMs)
			NONE -> keepForPauses(text)
			else -> spellEssential(text, tableOf(lang), pauseMs)
		}
	}

	/**
	 * NINGUNA: ni un nombre de signo, pero cada signo hace su pausa.
	 *
	 * 1.3.2: antes la marca se quitaba y en su lugar se escribía una
	 * pausa `` `p `` con una duración repartida a ojo. Medido contra
	 * el motor, eso sonaba raro dos veces: la duración no era la del
	 * signo (una coma salía de 287 ms cuando la suya es de 163 ms,
	 * un punto de 586 ms cuando el suyo es de 423 ms) y, al no ver
	 * el signo, el motor no pone la melodía de fin de frase: la
	 * última sílaba sale cortada y corrida ("PM," sonaba a "P" y una
	 * M atropellada). Con la marca puesta y la pausa antes de ella
	 * la sílaba dura exactamente lo mismo que al leer normal.
	 *
	 * Así que ahora la marca SE QUEDA. El motor no la nombra nunca
	 * (probado con . , ; : ! ? - y con los paréntesis, a los que
	 * pausa como a una coma, corchetes y llaves incluidos), la pausa
	 * es la suya y, si el usuario acorta las pausas en ajustes,
	 * [Pauses] le pone la misma medida que en los demás niveles.
	 *
	 * Lo que sí se quita:
	 *
	 *  - Las comillas: el motor nombra « » y pasa de ". Se van y en
	 *    su lugar queda una pausa de coma, que es la que les toca.
	 *  - Los signos de apertura ¿ ¡: no pausan; se van y ya.
	 *  - Los símbolos que el motor sí lee (guion bajo, @, #, ...):
	 *    se van, como siempre. Un espacio separa las palabras que
	 *    unían ("hola_te_conocí_ayer_").
	 *
	 * Los números ("3.14", "2:30", "1,024"), los apóstrofos dentro
	 * de una palabra y los guiones pegados a letras ("ex-alumno")
	 * no se tocan.
	 */
	fun silence(text: String, pauseMs: Int): String {
		if (text.isEmpty()) return text
		if (text.all { isPlain(it) }) return text
		val brief = pauseMs.coerceIn(0, 2000)
		val out = StringBuilder(text.length + 16)
		var at = 0
		while (at < text.length) {
			val c = text[at]
			if (isPlain(c)) {
				out.append(c)
				at++
				continue
			}
			var after = at + 1
			while (after < text.length && text[after] == c) after++
			val before = if (at > 0) text[at - 1] else ' '
			val next = if (after < text.length) text[after] else ' '
			// Una marca entre dos dígitos es parte del número: el punto
			// de "3.14", los dos puntos de "2:30", la coma de "1,024".
			if (c in NUMBER_MARKS && before.isDigit() && next.isDigit()) {
				out.append(text, at, after)
				at = after
				continue
			}
			val start = at
			at = after
			when {
				// Un guion o raya pegado a letras por los dos lados
				// ("ex-alumno") no pausa, solo separa.
				c in DASHES && before.isLetterOrDigit() && next.isLetterOrDigit() ->
					out.append(text, start, after)
				// Marcas en las que el motor pausa de suyo: se quedan,
				// una corrida de la misma es una sola pausa.
				c in ENGINE_PAUSES -> out.append(text, start, after)
				// Otras rayas Unicode que el motor no conoce: su guion.
				c in EXTRA_DASHES -> out.append('-')
				// El motor pausa en un paréntesis como en una coma, y
				// lee los corchetes y las llaves como paréntesis.
				c in PARENS -> out.append(text, start, after)
				// Los puntos suspensivos: sus tres puntos, que pausan.
				c == '…' -> out.append("...")
				// Las comillas no pausan y las « » hasta se nombran:
				// fuera, con una pausa de coma en su lugar.
				c in QUOTES ->
					if (brief > 0) out.append(' ').append(PAUSE).append(brief).append(' ')
					else out.append(' ')
				// Los apóstrofos dentro de una palabra se conservan.
				c == '\'' && before.isLetter() && next.isLetter() -> out.append(c)
				// ¿ ¡ y cualquier otro símbolo (guion bajo, @, #, *,
				// %, barras...): ni se dice ni se deja.
				else -> out.append(' ')
			}
		}
		return SPACES.replace(out, " ")
	}

	/** Letras, dígitos, espacios y las marcas de acento pasan tal cual. */
	private fun isPlain(c: Char): Boolean =
		c.isLetterOrDigit() || c.isWhitespace() ||
			Character.getType(c) == Character.NON_SPACING_MARK.toInt()

	private val DASHES = "-–—―‒−"
	private const val NUMBER_MARKS = ".,:-"

	/** Las marcas en las que el motor pausa sin que nadie le diga
	 *  (eci_synthwork.c, isMark: los guiones largos llegan como 0x96
	 *  y 0x97). Nunca las nombra: se quedan y la pausa es la suya. */
	private const val ENGINE_PAUSES = ".,;:!?-–—"

	/** Rayas que el motor no conoce: se cambian por el guion. */
	private const val EXTRA_DASHES = "―‒−"

	/** El motor pausa en "(" como en una coma y lee "[", "]", "{"
	 *  y "}" como paréntesis (eci_synthwork.c, la parte de brackets). */
	private const val PARENS = "()[]{}"

	/** Las comillas: " no pausa ni suena y « » se nombran solas. */
	private val QUOTES = "\"«»“”‘’‹›"

	/** La anotación de pausa del motor: `` `p `` y los milisegundos. */
	private const val PAUSE = "`p"

	/**
	 * NINGUNA con el criterio antiguo: el texto tal cual, con las
	 * marcas dentro para que el motor pause en ellas. Se conserva
	 * porque es el camino por defecto cuando el nivel está en
	 * NINGUNA pero las pausas van a su medida ([Punctuation.apply]
	 * sin [silence]); con las pausas ya puestas, quien llama usa
	 * [silence].
	 */
	private fun keepForPauses(text: String): String = text

	private fun tableOf(lang: String): Map<Char, String> =
		TABLES[lang] ?: TABLES["eng"]!!

	private val SPACES = Regex(" {2,}")

	private fun squish(out: StringBuilder): String =
		SPACES.replace(out, " ").trim()

	private fun spellAll(text: String, names: Map<Char, String>, pauseMs: Int): String {
		val out = StringBuilder(text.length + 64)
		var i = 0
		while (i < text.length) {
			if (text.startsWith("...", i)) {
				out.append(' ').append(names['…'] ?: "...").append(' ')
				if (i + 3 >= text.length || text[i + 3].isWhitespace()) out.append("...")
				i += 3
				continue
			}
			val c = text[i]
			val name = names[c]
			if (name != null) {
				out.append(' ').append(name).append(' ')
				keepPause(out, text, i, pauseMs)
			} else out.append(c)
			i++
		}
		return squish(out)
	}

	/** Después de decir el nombre del signo, la pausa que le toca
	 *  ("hola coma, cómo estás"). Las marcas en las que el motor
	 *  pausa solo se quedan y él la hace; los puntos suspensivos se
	 *  quedan como sus tres puntos; las comillas, que el motor no
	 *  pausa (y las « » hasta nombra), se cambian por una pausa de
	 *  coma escrita a mano. Solo si pausaría de verdad: detrás va
	 *  blanco o el final, así que "3.14" y "a-b" no ganan una pausa
	 *  en medio. */
	private fun keepPause(out: StringBuilder, text: String, at: Int, pauseMs: Int) {
		val c = text[at]
		val next = if (at + 1 < text.length) text[at + 1] else ' '
		// Un paréntesis pausa en el motor con su regla de paréntesis:
		// el que abre sin letra o dígito delante (" (creo") y el que
		// cierra sin letra o dígito detrás ("creo) "), no solo con
		// blanco detrás como el resto.
		if (c == '(' || c == ')') {
			val before = if (at > 0) text[at - 1] else ' '
			val opens = c == '(' && !before.isLetterOrDigit() && !next.isWhitespace()
			val closes = c == ')' && !next.isLetterOrDigit()
			if (opens || closes) out.append(c)
			return
		}
		// Las comillas se pegan a su palabra: la pausa no depende de
		// un blanco detrás como la del resto de marcas.
		if (c in QUOTES) {
			if (pauseMs > 0) out.append(' ').append(PAUSE).append(pauseMs.coerceIn(0, 2000)).append(' ')
			return
		}
		if (!next.isWhitespace()) return
		when {
			c in PAUSING -> out.append(c)
			c == '…' -> out.append("...")
		}
	}

	private const val PAUSING = ".,;:!?–—"

	private fun spellEssential(text: String, names: Map<Char, String>, pauseMs: Int): String {
		val out = StringBuilder(text.length + 64)
		var i = 0
		while (i < text.length) {
			if (text.startsWith("...", i)) {
				out.append(' ').append(names['…'] ?: "...").append(' ')
				if (i + 3 >= text.length || text[i + 3].isWhitespace()) out.append("...")
				i += 3
				continue
			}
			val c = text[i]
			if (c in ESSENTIAL_MARKS) {
				val name = names[c]
				if (name != null) {
					out.append(' ').append(name).append(' ')
					keepPause(out, text, i, pauseMs)
				} else out.append(c)
			} else if (c in QUOTES) {
				// Las comillas no son esenciales: no se nombran, pero
				// pausan como en NINGUNA. (El motor nombraría « ».)
				val brief = pauseMs.coerceIn(0, 2000)
				if (brief > 0) out.append(' ').append(PAUSE).append(brief).append(' ')
				else out.append(' ')
			} else {
				out.append(c)
			}
			i++
		}
		return squish(out)
	}

	// 1.3.2: la coma se fue de aquí a petición del autor ("esencial"
	// no la nombra): como el motor pausa en ella solo, pasarla tal
	// cual ya la deja sin nombre y con su pausa.
	private val ESSENTIAL_MARKS: Set<Char> = setOf('.', ';', ':', '!', '?', '¡', '¿', '…')

	private val TABLES: Map<String, Map<Char, String>> = mapOf(
		"spa" to mapOf(
			'.' to "punto", ',' to "coma", ';' to "punto y coma", ':' to "dos puntos",
			'!' to "exclamación", '?' to "interrogación",
			'¡' to "apertura de exclamación", '¿' to "apertura de interrogación",
			'-' to "guion", '–' to "semirraya", '—' to "raya",
			'(' to "abre paréntesis", ')' to "cierra paréntesis",
			'"' to "comillas", '«' to "abre comillas", '»' to "cierra comillas",
			'…' to "puntos suspensivos", '\'' to "apóstrofo", '/' to "barra",
			'@' to "arroba", '#' to "numeral", '%' to "por ciento", '&' to "y comercial",
			'*' to "asterisco", '+' to "más", '=' to "igual",
			'<' to "menor que", '>' to "mayor que"
		),
		"eng" to mapOf(
			'.' to "period", ',' to "comma", ';' to "semicolon", ':' to "colon",
			'!' to "exclamation mark", '?' to "question mark",
			'¡' to "inverted exclamation mark", '¿' to "inverted question mark",
			'-' to "hyphen", '–' to "en dash", '—' to "em dash",
			'(' to "opening parenthesis", ')' to "closing parenthesis",
			'"' to "quote", '«' to "opening guillemet", '»' to "closing guillemet",
			'…' to "ellipsis", '\'' to "apostrophe", '/' to "slash",
			'@' to "at sign", '#' to "hash", '%' to "percent", '&' to "ampersand",
			'*' to "asterisk", '+' to "plus", '=' to "equals",
			'<' to "less than", '>' to "greater than"
		),
		"fra" to mapOf(
			'.' to "point", ',' to "virgule", ';' to "point-virgule", ':' to "deux-points",
			'!' to "point d'exclamation", '?' to "point d'interrogation",
			'¡' to "point d'exclamation inversé", '¿' to "point d'interrogation inversé",
			'-' to "trait d'union", '–' to "tiret demi-cadratin", '—' to "tiret cadratin",
			'(' to "parenthèse ouvrante", ')' to "parenthèse fermante",
			'"' to "guillemet", '«' to "guillemet ouvrant", '»' to "guillemet fermant",
			'…' to "points de suspension", '\'' to "apostrophe", '/' to "barre oblique",
			'@' to "arobase", '#' to "dièse", '%' to "pour cent", '&' to "esperluette",
			'*' to "astérisque", '+' to "plus", '=' to "égal",
			'<' to "inférieur à", '>' to "supérieur à"
		),
		"deu" to mapOf(
			'.' to "Punkt", ',' to "Komma", ';' to "Semikolon", ':' to "Doppelpunkt",
			'!' to "Ausrufezeichen", '?' to "Fragezeichen",
			'¡' to "umgekehrtes Ausrufezeichen", '¿' to "umgekehrtes Fragezeichen",
			'-' to "Bindestrich", '–' to "Halbgeviertstrich", '—' to "Geviertstrich",
			'(' to "Klammer auf", ')' to "Klammer zu",
			'"' to "Anführungszeichen", '«' to "Anführungszeichen auf", '»' to "Anführungszeichen zu",
			'…' to "Auslassungspunkte", '\'' to "Apostroph", '/' to "Schrägstrich",
			'@' to "At-Zeichen", '#' to "Raute", '%' to "Prozent", '&' to "Und-Zeichen",
			'*' to "Sternchen", '+' to "Plus", '=' to "Gleichheitszeichen",
			'<' to "kleiner als", '>' to "größer als"
		),
		"ita" to mapOf(
			'.' to "punto", ',' to "virgola", ';' to "punto e virgola", ':' to "due punti",
			'!' to "punto esclamativo", '?' to "punto interrogativo",
			'¡' to "punto esclamativo rovesciato", '¿' to "punto interrogativo rovesciato",
			'-' to "trattino", '–' to "lineetta", '—' to "lineetta lunga",
			'(' to "parentesi aperta", ')' to "parentesi chiusa",
			'"' to "virgolette", '«' to "virgolette aperte", '»' to "virgolette chiuse",
			'…' to "puntini di sospensione", '\'' to "apostrofo", '/' to "barra",
			'@' to "chiocciola", '#' to "cancelletto", '%' to "per cento", '&' to "e commerciale",
			'*' to "asterisco", '+' to "più", '=' to "uguale",
			'<' to "minore di", '>' to "maggiore di"
		),
		"jpn" to mapOf(
			'.' to "ピリオド", ',' to "カンマ", ';' to "セミコロン", ':' to "コロン",
			'!' to "感嘆符", '?' to "疑問符",
			'¡' to "逆感嘆符", '¿' to "逆疑問符",
			'-' to "ハイフン", '–' to "ダッシュ", '—' to "ダッシュ",
			'(' to "括弧開き", ')' to "括弧閉じ",
			'"' to "引用符", '«' to "引用符開き", '»' to "引用符閉じ",
			'…' to "三点リーダ", '\'' to "アポストロフィ", '/' to "スラッシュ",
			'@' to "アットマーク", '#' to "シャープ", '%' to "パーセント", '&' to "アンパサンド",
			'*' to "アスタリスク", '+' to "プラス", '=' to "イコール",
			'<' to "小なり", '>' to "大なり"
		),
		"pol" to mapOf(
			'.' to "kropka", ',' to "przecinek", ';' to "średnik", ':' to "dwukropek",
			'!' to "wykrzyknik", '?' to "znak zapytania",
			'¡' to "odwrócony wykrzyknik", '¿' to "odwrócony znak zapytania",
			'-' to "myślnik", '–' to "półpauza", '—' to "pauza",
			'(' to "nawias otwierający", ')' to "nawias zamykający",
			'"' to "cudzysłów", '«' to "cudzysłów otwierający", '»' to "cudzysłów zamykający",
			'…' to "wielokropek", '\'' to "apostrof", '/' to "ukośnik",
			'@' to "małpa", '#' to "kratka", '%' to "procent", '&' to "et",
			'*' to "gwiazdka", '+' to "plus", '=' to "równa się",
			'<' to "mniejsze niż", '>' to "większe niż"
		),
		// 1.1: finés y portugués de Brasil. Los nombres son los que
		// usa cada idioma al dictar, no una traducción del español.
		"fin" to mapOf(
			'.' to "piste", ',' to "pilkku", ';' to "puolipiste", ':' to "kaksoispiste",
			'!' to "huutomerkki", '?' to "kysymysmerkki",
			'¡' to "ylösalainen huutomerkki", '¿' to "ylösalainen kysymysmerkki",
			'-' to "väliviiva", '–' to "ajatusviiva", '—' to "pitkä ajatusviiva",
			'(' to "vasen sulku", ')' to "oikea sulku",
			'"' to "lainausmerkki", '«' to "vasen lainausmerkki", '»' to "oikea lainausmerkki",
			'…' to "pistekolmikko", '\'' to "heittomerkki", '/' to "vinoviiva",
			'@' to "ät-merkki", '#' to "risuaita", '%' to "prosenttimerkki", '&' to "et-merkki",
			'*' to "tähti", '+' to "plusmerkki", '=' to "yhtä suuri kuin",
			'<' to "pienempi kuin", '>' to "suurempi kuin"
		),
		"por" to mapOf(
			'.' to "ponto", ',' to "vírgula", ';' to "ponto e vírgula", ':' to "dois pontos",
			'!' to "ponto de exclamação", '?' to "ponto de interrogação",
			'¡' to "ponto de exclamação invertido", '¿' to "ponto de interrogação invertido",
			'-' to "hífen", '–' to "meia-risca", '—' to "travessão",
			'(' to "parêntese esquerdo", ')' to "parêntese direito",
			'"' to "aspas", '«' to "aspas de abertura", '»' to "aspas de fechamento",
			'…' to "reticências", '\'' to "apóstrofo", '/' to "barra",
			'@' to "arroba", '#' to "cerquilha", '%' to "por cento", '&' to "e comercial",
			'*' to "asterisco", '+' to "mais", '=' to "igual",
			'<' to "menor que", '>' to "maior que"
		)
	)
}
