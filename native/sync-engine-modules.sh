#!/usr/bin/env bash
# Lays this repository's own engine modules into native/openevv.
#
# The engine comes from upstream as a submodule and stays as upstream left it.
# A module that is ours -- the Mongolian one, so far -- lives in
# engine-modules/ here and is copied into the engine before its tables are
# written. It is the same idea as native/patches, which is how the engine's own
# sources are changed for Android: an engine update keeps working, and what is
# ours is in our history rather than in a fork of somebody else's repository.
#
# Idempotent: the destination is removed and written again, so running it twice
# leaves the same tree, and a file taken out of a module does not stay behind in
# the engine. What that costs is the module's rule code, which make writes again
# in about two seconds.
#
# usage: native/sync-engine-modules.sh [lang/tag ...]
#        With no arguments, every module under engine-modules/ is laid down.

set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/.." && pwd)
engine="$here/openevv"

if [ ! -f "$engine/Makefile" ]; then
	echo "native/openevv is empty; run: git submodule update --init --recursive" >&2
	exit 1
fi

# The modules named, or every one there is. A module is a directory whose name
# is the engine's tag for it, which is also the name of its directory in the
# engine's lang/.
if [ "$#" -gt 0 ]; then
	wanted=""
	for l in "$@"; do wanted="$wanted ${l##*/}"; done
else
	wanted=""
	for d in "$root"/engine-modules/*/; do
		[ -d "$d" ] || continue
		wanted="$wanted $(basename "$d")"
	done
fi

for tag in $wanted; do
	src="$root/engine-modules/$tag"
	dst="$engine/lang/$tag"
	if [ ! -d "$src" ]; then
		echo "engine-modules/$tag is missing; it cannot be laid into the engine" >&2
		exit 1
	fi
	# Nothing outside the engine's lang/ is ever written to.
	case "$dst" in
		"$engine"/lang/?*) ;;
		*) echo "refusing to write $dst" >&2; exit 1 ;;
	esac
	rm -rf "$dst"
	cp -a "$src" "$dst"
	echo "laid engine-modules/$tag into the engine"
done
