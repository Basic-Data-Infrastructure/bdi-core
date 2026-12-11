#!/usr/bin/env bash
# Checks the packed @bdinetwork tarballs before the reusable npm publish workflow publishes them:
#
#   - every package is in the @bdinetwork scope, at the one version being published;
#   - every @bdinetwork dependency is pinned to that same version, so a portal installs the core-ui
#     published with it; no dependency is a file: path and none names a SNAPSHOT;
#   - every package names its repository, which is how GitHub links it to its source;
#   - exactly one tarball is @bdinetwork/core-ui, so a run that packed only the portals fails;
#   - @bdinetwork/core-ui carries src/data/api-types.gen.d.ts, the API types its prepack generates
#     and that are not in git: without them every consumer's type check fails.
#
# Usage: scripts/publish/check-npm-tarballs.sh <tarball-dir> <version>
# Prints one "<package>: finding" line per finding and exits 1; prints "OK: ..." and exits 0 when
# clean; exits 2 with a message on stderr, printing nothing on stdout, when it cannot evaluate: a
# missing argument, no *.tgz in the directory, an unreadable tarball or package.json, or no jq/tar.
set -euo pipefail

if (($# != 2)) || [[ -z "$1" || -z "$2" ]]; then
  echo "usage: ${0##*/} <tarball-dir> <version>" >&2
  exit 2
fi
dir="$1" version="$2"
for tool in jq tar; do
  command -v "$tool" >/dev/null || { echo "${0##*/}: needs $tool on PATH" >&2; exit 2; }
done
shopt -s nullglob
tarballs=("$dir"/*.tgz)
if ((${#tarballs[@]} == 0)); then
  echo "${0##*/}: no tarball (*.tgz) in $dir" >&2
  exit 2
fi

findings=()
core_ui=0
for tgz in "${tarballs[@]}"; do
  if ! manifest="$(tar -xzOf "$tgz" package/package.json 2>/dev/null)"; then
    echo "${0##*/}: cannot read package/package.json from $tgz" >&2
    exit 2
  fi
  if ! jq -e 'type == "object"' <<<"$manifest" >/dev/null 2>&1; then
    echo "${0##*/}: package/package.json in $tgz is not a JSON object" >&2
    exit 2
  fi
  name="$(jq -r '.name // ""' <<<"$manifest")"
  [[ "$name" == @bdinetwork/* ]] || findings+=("$name: outside the @bdinetwork scope (${tgz##*/})")
  got="$(jq -r '.version // ""' <<<"$manifest")"
  [[ "$got" == "$version" ]] || findings+=("$name: version $got, not $version")
  while IFS=$'\t' read -r section dep spec; do
    if [[ "$spec" == file:* ]]; then
      findings+=("$name: $section $dep is $spec; a file: path does not exist outside this repository")
    elif [[ "$spec" == *SNAPSHOT* ]]; then
      findings+=("$name: $section $dep is $spec; no SNAPSHOT may cross repositories (TDR-CORE-0092)")
    elif [[ "$dep" == @bdinetwork/* && "$spec" != "$version" ]]; then
      findings+=("$name: $section $dep is $spec, not the $version published with it")
    fi
  done < <(jq -r '
    ("dependencies", "peerDependencies", "devDependencies", "optionalDependencies") as $s
    | (.[$s] // {}) | to_entries[] | [$s, .key, .value] | @tsv' <<<"$manifest")
  [[ -n "$(jq -r '(if (.repository | type) == "object" then .repository.url else .repository end) // "" | strings' <<<"$manifest")" ]] \
    || findings+=("$name: names no repository; GitHub would not link the package to its source")
  if [[ "$name" == @bdinetwork/core-ui ]]; then
    core_ui=$((core_ui + 1))
    # The whole listing first, then the search: `tar -t | grep -q` lets grep stop at the first match,
    # tar dies writing to the closed pipe, and pipefail would turn a present file into a missing one.
    listing="$(tar -tzf "$tgz")" || { echo "${0##*/}: cannot list $tgz" >&2; exit 2; }
    grep -qx 'package/src/data/api-types.gen.d.ts' <<<"$listing" \
      || findings+=("$name: holds no src/data/api-types.gen.d.ts; its prepack did not generate the API types")
  fi
done
((core_ui == 1)) || findings+=("@bdinetwork/core-ui: $core_ui tarballs, not exactly one; the portals need the core-ui published with them")

if ((${#findings[@]})); then
  printf '%s\n' "${findings[@]}"
  exit 1
fi
echo "OK: ${#tarballs[@]} @bdinetwork package(s) at $version"
