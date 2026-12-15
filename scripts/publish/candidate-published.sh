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
# Exits 0 when every package exists at that version. Otherwise it exits 2 and says why on stderr: a
# package npm reports as absent (E404) is not published; any other npm failure, such as a token that
# may not read the package (E401/E403), is a failure to read, shown with npm's own error. GitHub's npm
# registry lets a workflow read a package only from its own repository and those named under the
# package's Manage Actions access.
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

errors="$(mktemp)"
trap 'rm -f "$errors"' EXIT
for name in "$@"; do
  status=0
  found="$(npm view "$name@$version" version 2>"$errors")" || status=$?
  if ((status == 0)) && [[ "$found" == "$version" ]]; then
    continue
  fi
  npm_said="$(grep -m 2 -E 'npm (error|ERR!)' "$errors" | tr '\n' ' ' || true)"
  if ((status == 0)) || grep -q 'E404' "$errors"; then
    # A registry may also answer 404 to a token that may not see the package: say so.
    die "$name@$version is not published, by the registry's answer (${npm_said:-npm printed another version}): the run that took this candidate's number did not finish. If that run did publish it, this workflow may not read the package: give its repository Read access under the package's Manage Actions access"
  fi
  die "cannot read $name@$version from the registry, so whether it is published is unknown (${npm_said:-npm exit $status}): a workflow of another repository needs Read access under the package's Manage Actions access"
done
