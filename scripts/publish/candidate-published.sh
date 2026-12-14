#!/usr/bin/env bash
# Whether a candidate was published in full, before a public version is released from it
# (TDR-CORE-0116): a candidate's tag is pushed before its build, so a tag alone does not prove the
# build passed. A release run publishes its npm packages last, after the Maven upload, so every one of
# them present at the candidate's version means the whole candidate reached the registries.
#
# Usage:
#   candidate-published.sh --version <x.y.z-rc.n> <npm-package-name>...
#
# Reads the registry through the npm configuration in effect (the scope's registry and its token).
# Exits 0 when every package exists at that version; otherwise names the first missing one on stderr
# and exits 2.
set -euo pipefail

readonly CANDIDATE_RE='^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)-rc\.[1-9][0-9]*$'

die() {
  echo "candidate-published: $*" >&2
  exit 2
}

[[ "${1:-}" == --version && $# -ge 2 ]] || die "usage: --version <x.y.z-rc.n> <npm-package-name>..."
version="$2"
shift 2
[[ "$version" =~ $CANDIDATE_RE ]] || die "--version must be a candidate x.y.z-rc.n, got: '$version'"
(($# > 0)) || die "name at least one npm package"

for name in "$@"; do
  found="$(npm view "$name@$version" version 2>/dev/null || true)"
  [[ "$found" == "$version" ]] \
    || die "$name@$version is not published: the candidate's run did not finish, so it cannot become a public version"
done
