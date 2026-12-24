#!/usr/bin/env bash
# Stops a release whose tag, version code or notes don't fit together.
# Usage: tools/check_release.sh v1.0.0
set -euo pipefail
cd "$(dirname "$0")/.."

tag="${1:?Usage: tools/check_release.sh v<version>}"
catalog=gradle/libs.versions.toml

read_version() { sed -n "s/^$1 *= *\"\([^\"]*\)\".*/\1/p" | head -n 1; }
fail() { echo "Release stopped: $1" >&2; exit 1; }

name=$(read_version inamiVersionName < "$catalog")
code=$(read_version inamiVersionCode < "$catalog")

[ "$tag" = "v$name" ] || fail "the tag is $tag, but the app says $name. Tag it v$name."
[ -s "release-notes/$code.md" ] || fail "release-notes/$code.md is missing or empty."
grep -q "version=$name" "release-notes/$code.md" || fail "release-notes/$code.md is not about $name."

while read -r earlier; do
  [ "$earlier" = "$tag" ] && continue
  earlier_code=$(git show "$earlier:$catalog" 2>/dev/null | read_version inamiVersionCode || true)
  [ -z "$earlier_code" ] && continue
  [ "$code" -gt "$earlier_code" ] || fail "version code $code has to be higher than $earlier_code, which $earlier used."
done < <(git tag --list 'v*')

echo "release-notes/$code.md"
