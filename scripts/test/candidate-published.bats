#!/usr/bin/env bats
# scripts/publish/candidate-published.sh with a stub npm: a public version is released only from a
# candidate whose run published everything. The run publishes the npm packages last, after the Maven
# upload, so every npm package present at the candidate's version means the whole candidate was
# published (TDR-CORE-0116).
#
# Run: bats scripts/test/candidate-published.bats

bats_require_minimum_version 1.5.0

load test-helper

setup() {
  bash_at_least_4_1 "${BASH_VERSINFO[0]}" "${BASH_VERSINFO[1]}"
  SCRIPT="$BATS_TEST_DIRNAME/../publish/candidate-published.sh"
  STUBS="$BATS_TEST_TMPDIR/stubs"
  mkdir -p "$STUBS"
  # The stub answers `npm view <name>@<version> version` from PUBLISHED, one name@version per line,
  # as the registry does: the version on stdout when it exists, an E404 on stderr and exit 1 when not.
  cat >"$STUBS/npm" <<'STUB'
#!/usr/bin/env bash
[[ "$1" == view && "$3" == version && $# -eq 3 ]] || { echo "stub npm: unexpected call: $*" >&2; exit 99; }
if [[ -n "${REFUSE:-}" ]]; then
  echo "npm error code $REFUSE" >&2
  echo "npm error $REFUSE Permission denied - GET https://npm.pkg.github.com/${2%@*}" >&2
  exit 1
elif grep -qxF "$2" "$PUBLISHED"; then
  echo "${2##*@}"
else
  echo "npm error code E404" >&2
  echo "npm error 404 Not Found - GET https://npm.pkg.github.com/${2%@*}" >&2
  exit 1
fi
STUB
  chmod +x "$STUBS/npm"
  export PATH="$STUBS:$PATH" PUBLISHED="$BATS_TEST_TMPDIR/published"
  : >"$PUBLISHED"
}

published() { # name@version...
  printf '%s\n' "$@" >>"$PUBLISHED"
}

check() { # args...
  run --separate-stderr "$SCRIPT" "$@"
}

@test "a candidate with every package published passes" {
  published @s/a@1.0.4-rc.1 @s/b@1.0.4-rc.1
  check --version 1.0.4-rc.1 @s/a @s/b
  [ "$status" -eq 0 ]
}

@test "a candidate whose run never published is refused, naming the missing package" {
  published @s/a@1.0.4-rc.1
  check --version 1.0.4-rc.1 @s/a @s/b
  [ "$status" -eq 2 ]
  [[ "$stderr" == *"@s/b@1.0.4-rc.1 is not published"* ]]
  [[ "$stderr" != *"public version"* ]]
}

@test "a registry that refuses access is reported as such, with npm's own error, not as unpublished" {
  published @s/a@1.0.4-rc.1
  REFUSE=E403 check --version 1.0.4-rc.1 @s/a
  [ "$status" -eq 2 ]
  [[ "$stderr" == *"cannot read @s/a@1.0.4-rc.1"* ]]
  [[ "$stderr" == *"E403"* ]]
  [[ "$stderr" == *"Manage Actions access"* ]]
  [[ "$stderr" != *"is not published"* ]]
}

@test "any npm failure other than E404 is not read as unpublished" {
  REFUSE=E401 check --version 1.0.4-rc.1 @s/a
  [ "$status" -eq 2 ]
  [[ "$stderr" == *"cannot read @s/a@1.0.4-rc.1"* ]]
  [[ "$stderr" == *"E401"* ]]
}

@test "another version of the package does not count" {
  published @s/a@1.0.4-rc.2
  check --version 1.0.4-rc.1 @s/a
  [ "$status" -eq 2 ]
}

@test "a version that is not a candidate, or no package, is refused" {
  check --version 1.0.4 @s/a
  [ "$status" -eq 2 ]
  [[ "$stderr" == *"--version"* ]]
  check --version 1.0.4-rc.1
  [ "$status" -eq 2 ]
  [[ "$stderr" == *"package"* ]]
}
