#!/usr/bin/env bash
# Makes a release: works out the version, opens the notes to fill in, checks everything, then publishes after one yes.
# On Windows, double-click release.cmd. Stopping halfway is fine: the next run goes on where this one stopped.
set -euo pipefail
cd "$(dirname "$0")/.."

catalog=gradle/libs.versions.toml
month=${INAMI_RELEASE_MONTH:-$(date +%Y.%-m)}

read_version() { sed -n "s/^$1 *= *\"\([^\"]*\)\".*/\1/p" "$catalog" | head -n 1; }
write_version() { sed -i "s/^\($1 *= *\"\)[^\"]*/\1$2/" "$catalog"; }
tagged() { git rev-parse -q --verify "refs/tags/v$1" >/dev/null; }
fail() { printf '\nStopped: %s\n' "$1" >&2; exit 1; }
confirm() { local answer; read -r -p "$1 [y/N] " answer; [[ $answer == [yY]* ]]; }

publish() {
  git push --atomic origin main "v$1" ||
    fail "GitHub didn't take it. Nothing is lost: run this again to retry the push."
  printf '\nv%s is on its way. GitHub builds the files and publishes the release.\n' "$1"
}

[ "$(git branch --show-current)" = main ] || fail "releases are made from main."

name=$(read_version inamiVersionName)
code=$(read_version inamiVersionCode)

if tagged "$name"; then
  online=$(git ls-remote --tags origin "refs/tags/v$name") || fail "GitHub can't be reached."
  if [ -z "$online" ]; then
    confirm "v$name is ready but not on GitHub yet. Push main and v$name now?" || exit 0
    publish "$name"
    exit 0
  fi
  code=$((code + 1))
fi

# A version that never went out keeps its number, unless a new month has begun. One set ahead of its month stays ahead:
# the app would not take a lower number for an update.
base=$(printf '%s\n%s\n' "$month" "$(cut -d. -f1,2 <<< "$name")" | sort -V | tail -n 1)
if tagged "$name" || [[ $name != "$base" && $name != "$base".* ]]; then
  name=$base
  part=0
  while tagged "$name"; do
    part=$((part + 1))
    name=$base.$part
  done
fi

notes=release-notes/$code.md
write_version inamiVersionName "$name"
write_version inamiVersionCode "$code"

since=$(git log -1 --format=%H -- "$notes")
[ -n "$since" ] || since=$(git describe --tags --abbrev=0 --match 'v*' 2>/dev/null || true)
if [ -s "$notes" ]; then
  sed -i "1s/version=[^ ]*/version=$name/" "$notes"
else
  cat > "$notes" <<EOF
<!-- version=$name -->
## Highlights

- **** <!-- icon=player open=settings:PLAYER -->

## New

-

## Better

-

## Fixed

-
EOF
fi

# The lines marked "hint" are only for writing and are taken out again.
if ! grep -q '^<!-- hint' "$notes"; then
  {
    printf '\n<!-- hint: A highlight reads: - **Short title.** One sentence. Lines left empty disappear. -->\n'
    printf '<!-- hint: Changes since the last notes: -->\n'
    git log --no-merges --format=%s ${since:+"$since..HEAD"} | grep -E '^(feat|fix|perf)' | sort | sed 's/.*/<!-- hint: & -->/' || true
  } >> "$notes"
fi

printf 'Inami %s (build %s)\n\nWrite what changed in %s, then save it.\n' "$name" "$code" "$notes"
if [ -z "${INAMI_RELEASE_NO_EDITOR:-}" ]; then
  case "$(uname -s)" in
    MINGW* | MSYS*) cmd //c start "" "$(cygpath -w "$notes")" ;;
    *) "${EDITOR:-vi}" "$notes" ;;
  esac
fi
read -r -p "Press Enter when the notes are saved. "

# Hints, empty lines of the template and headings with nothing under them go.
tidy=$(mktemp)
tr -d '\r' < "$notes" | sed -E '/^<!-- hint/d; /^[-*][[:space:]]*$/d; /^- \*{4}/d' | awk '
  /^#/ { heading = $0; next }
  /^[[:space:]]*$/ { next }
  heading != "" { printf "\n%s\n\n", heading; heading = "" }
  { print }
' > "$tidy"
grep -qE '^[-*] ' "$tidy" || { rm -f "$tidy"; fail "the notes are still empty. Run this again to go on writing."; }
cat "$tidy" > "$notes"
rm -f "$tidy"

bash tools/check_release.sh "v$name" >/dev/null

printf '\n----------------------------------------\n\n'
cat "$notes"
printf '\n----------------------------------------\n\n'
others=$(git status --porcelain 2>/dev/null | cut -c4- | grep -vxF -e "$catalog" -e "$notes" || true)
if [ -n "$others" ]; then
  printf 'Not committed, so not in this release:\n%s\n\n' "$others"
fi
confirm "Release Inami $name (build $code) from $(git rev-parse --short HEAD)? This commits, tags v$name and pushes main to GitHub." ||
  fail "nothing was committed or pushed. Run this again when you are ready."

git -c core.safecrlf=false add -- "$catalog" "$notes"
git -c core.safecrlf=false commit -q -m "chore: release $name" -- "$catalog" "$notes"
git tag "v$name"
publish "$name"
