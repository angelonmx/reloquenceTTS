#!/usr/bin/env bash
# Brings the engine submodule up to whatever upstream has now, before a build.
#
# The engine is Mudb0y's, and his fixes are worth having without going to look
# for them, so a build asks upstream once and moves the submodule's working tree
# to what it answers. Our own modules are laid on top afterwards by
# native/sync-engine-modules.sh, so they survive the move.
#
# Three rules, because this runs before every build:
#
#  - It can be turned off: ENGINE_UPDATE=0, or -Pevvdroid.engineUpdate=false.
#  - A build with no network still builds. A failed fetch says so and carries on
#    with the engine already checked out; it is not an error.
#  - When the engine moves it says so, and writes what it moved from and to into
#    build/engine-update.txt, which build-native.sh reads if the build then
#    fails: a failure that arrived with an engine change is not the same thing
#    as one that was always there.
#
# It moves the submodule's working tree, which leaves native/openevv ahead of
# the commit this repository records. That is what asking for the newest engine
# means; committing the pointer is a decision for a person, and it is said at
# the end when it happens.

set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/.." && pwd)
engine="$here/openevv"
note="$root/build/engine-update.txt"

# One build, one note: what this build did, not what an earlier one did.
rm -f "$note"

if [ ! -f "$engine/Makefile" ]; then
	echo "engine: native/openevv is empty; run: git submodule update --init --recursive" >&2
	exit 1
fi

case "${ENGINE_UPDATE:-1}" in
	0|false|no|off|False|FALSE|No|Off)
		echo "engine: la actualización automática está apagada (ENGINE_UPDATE=${ENGINE_UPDATE})"
		exit 0
		;;
esac

if ! git -C "$engine" rev-parse --git-dir >/dev/null 2>&1; then
	echo "engine: native/openevv no es un repositorio git; sigo con el motor que hay"
	exit 0
fi

old=$(git -C "$engine" rev-parse HEAD)
short_old=$(git -C "$engine" rev-parse --short HEAD)

# A fetch that cannot finish must not hold the build. `timeout` is coreutils and
# Git Bash has it, but Windows has one of its own under the same name that waits
# instead of running a command, so it is only used if it can run one.
can_timeout() {
	command -v timeout >/dev/null 2>&1 && timeout 1 true >/dev/null 2>&1
}

if can_timeout; then
	fetch() { timeout 120 git -C "$engine" fetch --quiet origin; }
else
	fetch() { git -C "$engine" fetch --quiet origin; }
fi

if ! fetch 2>/dev/null; then
	echo "engine: no pude preguntar a upstream (sin red o el remoto falló); sigo con $short_old"
	exit 0
fi

# Upstream's default branch, which is what `git submodule update --remote` takes:
# origin/HEAD names it, and main is the fallback.
upstream=$(git -C "$engine" symbolic-ref --quiet --short refs/remotes/origin/HEAD 2>/dev/null || true)
[ -n "$upstream" ] || upstream=origin/main
new=$(git -C "$engine" rev-parse --verify --quiet "$upstream^{commit}" || true)
if [ -z "$new" ]; then
	echo "engine: upstream no tiene $upstream; sigo con $short_old"
	exit 0
fi

if [ "$new" = "$old" ]; then
	echo "engine: al día en $short_old"
	exit 0
fi

# Our patches leave tracked files modified, and a checkout refuses to write over
# that. They are ours and the build puts them back on right after this, so they
# come off first. One that will not come off means somebody else has edited the
# engine, and then it is not moved at all.
for patch in "$here"/patches/*.patch; do
	[ -e "$patch" ] || continue
	if git -C "$engine" apply --reverse --check "$patch" >/dev/null 2>&1; then
		git -C "$engine" apply --reverse --whitespace=nowarn "$patch" || true
	fi
done

if ! git -C "$engine" checkout --quiet --detach "$new" 2>/dev/null; then
	echo "engine: upstream está en ${new:0:7}, pero no lo muevo: el árbol tiene cambios que no son nuestros" >&2
	echo "engine: sigo con $short_old (para moverlo a mano: git -C native/openevv checkout -- .)" >&2
	exit 0
fi

mkdir -p "$root/build" 2>/dev/null || true
if ! {
	echo "$short_old -> ${new:0:7}"
	git -C "$engine" log -1 --format='   %h %s (%ad)' --date=short "$new"
} > "$note" 2>/dev/null; then
	echo "engine: no pude dejar la nota en build/engine-update.txt" >&2
fi

echo "engine: actualizado $short_old -> ${new:0:7}"
git -C "$engine" log -1 --format='engine:   %h %s (%ad)' --date=short "$new"
# The commit this repository records is what a fresh clone gets, and moving the
# working tree does not change it. Said only when the two really differ.
recorded=$(git -C "$root" rev-parse --verify --quiet "HEAD:native/openevv" || true)
if [ -n "$recorded" ] && [ "$recorded" != "$new" ]; then
	echo "engine: el submódulo queda por delante del commit registrado (${recorded:0:7}); si vas a subir el repo, git add native/openevv"
fi
