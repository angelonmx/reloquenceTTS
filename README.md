# reloquenceTTS

Motor de texto a voz para Android basado en Eloquence (IBM ViaVoice, reconstruido en C por [openevv](https://github.com/Mudb0y/openevv)). Se puede usar como voz de TalkBack y de cualquier app que lea en voz alta.

*English: an Android text-to-speech engine built on Eloquence (openevv). Use it as the TalkBack voice or in any app that reads aloud. Spanish first, English summary at the end.*

Proyecto personal, sin relación con IBM, Nuance, Cerence, Google ni con el proyecto openevv. Se ofrece sin garantía (ver `LICENSE`).

## Qué incluye

- Ocho voces base (Reed, Shelley, Bobby, Rocko, Glen, Sandy, Grandma, Grandpa) y ocho parámetros de voz: velocidad, tono, inflexión, tamaño de cabeza, aspereza, soplo, volumen y género.
- Perfiles de voz y de efectos, que se pueden guardar, importar y compartir.
- Efectos de audio: ecualizador de diez bandas, reverberación, eco, compresor, compuerta, coro, flanger, phaser, trémolo, vibrato y más. Realce HD y cuerpo de voz, con salida de hasta 48 kHz.
- Diccionario de pronunciación (importa `.cfd` y `.reloqdic`), lectura de números, puntuación, emojis y símbolos, pausas.
- Detección automática de idioma, arranque directo (Direct Boot) y registro de diagnóstico opcional que nunca guarda el texto leído.
- Actualizaciones dentro de la app: se descargan de GitHub Releases, se comprueba el SHA-256 y la firma, y Android siempre pide confirmar la instalación.
- Interfaz en español, inglés, portugués, francés, italiano, alemán, polaco, ruso, turco y japonés.

## Ediciones

| edición | `applicationId` | idiomas de voz |
| --- | --- | --- |
| Full | `com.angelonmx.reloquence` | inglés (EE. UU. y Reino Unido), español (España y México), francés (Francia y Canadá), alemán, italiano, polaco y japonés |
| Lite | `com.angelonmx.reloquence.lite` | solo español |

Se pueden instalar las dos a la vez: cada una tiene sus propios ajustes y diccionario. Android 6 (API 23) o posterior; arm64-v8a y armeabi-v7a.

## Cómo activarlo

Ajustes de Android, Texto a voz (o los ajustes de voz de TalkBack), Motor preferido, **reloquenceTTS**. El engranaje junto al motor abre los ajustes de voz.

## Cómo desactivarlo (léelo antes de activarlo)

Si lo eliges como voz de TalkBack y deja de hablar, hay que deshacerlo a mano: Ajustes de Android, Texto a voz, Motor preferido, **Google** (o el motor que usabas antes). Con TalkBack mudo, pide ayuda a alguien o usa el acceso directo de accesibilidad del teléfono para apagar TalkBack y cambiar el motor.

## Descargas

Los APK firmados están en [Releases](https://github.com/angelonmx/reloquenceTTS/releases). Busca el que corresponde a tu teléfono: `arm64-v8a` para casi todos los modernos, `armeabi-v7a` para los antiguos, o el `universal`.

## Compilar

Ver `COMPILACION.md`. Necesita JDK 17, SDK de Android 36 y NDK r26.1; el motor nativo (`native/openevv`) es un submódulo de Git:

```
git submodule update --init --recursive
./gradlew testDebugUnitTest
./gradlew assembleRelease
./gradlew assembleRelease -Pevvdroid.edition=lite
```

La primera compilación del motor nativo es larga; después, cada ABI es rápida. La publicación la hace el flujo `release.yml` de GitHub Actions.

## English summary

reloquenceTTS is an Eloquence-based TTS engine for Android 6+ with eight voices, profiles, an effects chain (EQ, reverb, echo, compressor, flanger and more), HD enhancement up to 48 kHz, pronunciation dictionaries, automatic language detection and in-app signed updates. Two editions: Full (ten engine languages) and Lite (Spanish only). To turn it on: Android Settings, Text-to-speech, Preferred engine. To turn it off if TalkBack stops talking: switch the preferred engine back to Google. The UI is translated into ten languages. Licensed under GPL-3.0; TarsosDSP 2.5 by Joren Six is included under GPL-3.0.
