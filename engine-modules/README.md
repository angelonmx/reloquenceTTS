# Módulos del motor que son nuestros

El motor (openevv) entra como submódulo y se queda como lo dejó su autor: sin
ramas nuestras ni commits nuestros dentro. Lo que es nuestro vive aquí y se
copia dentro del motor antes de que se escriban las tablas.

Hoy hay uno:

- `mnkh/` — el módulo de mongol, etapa 1. Sale del módulo italiano del motor
  (`lang/itit`), así que su chasis y la mayoría de sus reglas son italianos, con
  letras, fonemas y números propios encima. Habla con aproximaciones usando solo
  fonemas que el motor ya tiene, y trae su tabla de caracteres
  (`mnkh.codepoints`) para que el cirílico llegue al motor.

## Cómo entra en el motor

`native/sync-engine-modules.sh` copia cada carpeta de aquí a
`native/openevv/lang/<tag>/`, borrando antes el destino: repetirlo deja lo
mismo, y un fichero quitado del módulo no se queda atrás en el motor.
`native/build-native.sh` lo llama solo para los módulos que esa compilación
lleva (los de `LANGS`), así que la edición Lite no copia ninguno.

A mano, antes de un `make` dentro del motor:

```sh
bash native/sync-engine-modules.sh              # todos
bash native/sync-engine-modules.sh lang/mnkh    # uno
```

Después de compilar, `native/openevv` muestra `lang/mnkh` como sin seguimiento.
Es lo que se copió, no un cambio en el submódulo; los parches de
`native/patches` dejan el árbol sucio de la misma manera. `git submodule
status` sigue diciendo el mismo commit.

## El motor se actualiza solo

Antes de compilar, `native/update-engine.sh` le pregunta a upstream una vez y
mueve el submódulo a lo último que haya (`origin/main`), y después
`sync-engine-modules.sh` vuelve a poner el módulo encima. Así una corrección de
Mudb0y llega sin ir a buscarla y el mongol sigue ahí.

- Cuando el motor se mueve lo dice, con el commit de antes y el de ahora.
- Si la compilación falla después de moverse, el error lo repite: un fallo que
  llegó con la actualización no es lo mismo que uno que ya estaba.
- Sin red no se rompe nada: el `fetch` que no puede terminar lo dice y se sigue
  con el motor que ya está.
- Se apaga con `ENGINE_UPDATE=0` o con `-Pevvdroid.engineUpdate=false`.
- El submódulo queda por delante del commit que guarda el repo; para que un
  clon nuevo lo traiga hay que `git add native/openevv` y commitear el puntero.
  El script lo avisa cuando pasa.

A mano: `bash native/update-engine.sh`.

## Reconstruir las tablas

Los `.c` que el motor versiona para cada idioma (`delta_authored`,
`delta_consts`, `delta_codepoints`, `delta_globals`, `delta_lang`,
`delta_link`, `delta_rules_none`, `delta_sets` y `eci_ini`) van dentro de la
carpeta ya generados, como en los demás idiomas, así que compilar no necesita
nada más. Solo `delta_rules_*.c` y `delta_builtin_*.c` se escriben en cada
compilación, y no están aquí.

Si se tocan las fuentes (`rules/`, `letters`, `mnkh.codepoints`, `mnkh.consts`,
`mnkh.settings`, `mnkh.statements`), se regeneran desde `native/openevv` con la
copia ya hecha, y luego se traen de vuelta:

```sh
bash native/sync-engine-modules.sh lang/mnkh
cd native/openevv
python3 tools/rules/consts.py mnkh
python3 tools/rules/consts.py write mnkh
python3 tools/module/codepoints.py mnkh
python3 tools/rules/letters.py write mnkh
make LANGS="lang/mnkh" tables-write
make LANGS="lang/mnkh" tables-check
```

```sh
# de vuelta a engine-modules/mnkh
for f in delta_authored_mnkh.c delta_consts_mnkh.c delta_codepoints_mnkh.c \
         delta_globals_mnkh.c delta_lang_mnkh.c delta_link_mnkh.c \
         delta_rules_none_mnkh.c delta_sets_mnkh.c eci_ini_mnkh.c; do
	cp -a "native/openevv/lang/mnkh/$f" engine-modules/mnkh/
done
```

Una excepción: `delta_lang_mnkh.c` lo escribe `tools/module/gather.py`, y el
nombre del idioma que lleva dentro sale de su tabla `NAMES`; se generó con
`"mnkh": "Mongolian"` añadido, y el motor que viene de arriba no lo tiene. Como
el fichero va aquí ya generado no hace falta tocarlo, pero regenerarlo desde un
motor limpio le devolvería el nombre `mnkh`.

## Qué hace falta para probarlo

```sh
cd native/openevv
make LANGS="lang/mnkh" probe
build/probe-mnkh 2026 /tmp/x.wav p    # fonemas
build/probe-mnkh 2026 /tmp/x.wav      # audio
```

Lo que habla, lo que falta y por qué está en `mnkh/NOTES.md`.
