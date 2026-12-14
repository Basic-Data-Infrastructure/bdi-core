#!/usr/bin/env bats
# The version checks of the publish workflows: every published version is a release x.y.z or a
# candidate x.y.z-rc.n (TDR-CORE-0116), and a run is a release or a dry run. Each test reads the
# workflow's own allowed= pattern from the workflow file, so a check that drifts fails here and not on
# the first real publish.
#
# Run: bats scripts/test/publish-version-checks.bats

bats_require_minimum_version 1.5.0

load test-helper

# The reusable publish workflows. release.yml checks a version with scripts/publish/release-plan.sh,
# which release-plan.bats tests.
WORKFLOWS=(reusable-maven-publish.yml reusable-npm-publish.yml reusable-oci-publish.yml)

setup() {
  # A [[ ]] that fails mid-test fails the test only on bash 4.1 and later.
  bash_at_least_4_1 "${BASH_VERSINFO[0]}" "${BASH_VERSINFO[1]}"
  WF="$BATS_TEST_DIRNAME/../../.github/workflows"
}

# The workflow's allowed= pattern, exactly as the workflow file writes it; every one must be the same.
allowed_pattern() { # workflow-file
  local lines
  lines="$(grep -E "^[[:space:]]*allowed='[^']*'$" "$WF/$1" | sed -E "s/^[[:space:]]*allowed='(.*)'$/\1/" | sort -u)"
  [ -n "$lines" ] || return 1
  [ "$(wc -l <<<"$lines")" -eq 1 ] || return 1
  printf '%s' "$lines"
}

accepts() { # workflow-file version
  local pattern
  pattern="$(allowed_pattern "$1")"
  [ -n "$pattern" ]
  [[ "$2" =~ $pattern ]]
}

refuses() { # workflow-file version
  local pattern
  pattern="$(allowed_pattern "$1")"
  [ -n "$pattern" ]
  if [[ "$2" =~ $pattern ]]; then
    echo "$1 accepts $2" >&2
    return 1
  fi
}

@test "every publish workflow accepts a release x.y.z" {
  local wf
  for wf in "${WORKFLOWS[@]}"; do
    accepts "$wf" 1.3.0
    accepts "$wf" 0.1.0
    accepts "$wf" 10.20.30
  done
}

@test "every publish workflow accepts a candidate x.y.z-rc.n" {
  local wf
  for wf in "${WORKFLOWS[@]}"; do
    accepts "$wf" 1.0.4-rc.1
    accepts "$wf" 1.3.0-rc.10
  done
}

@test "every publish workflow refuses any other form" {
  local wf version
  for wf in "${WORKFLOWS[@]}"; do
    for version in 1.3.0-rc.0 1.3.0-rc.01 1.3.0-rc 1.3.0-rc.1.2 1.3.0-RC.1 1.3.0-build.1 1.3.0-build-1 \
      1.3.0-beta.1 1.3.0-pr.42.0123456789ab 1.3.0-SNAPSHOT 1.3.0-rc.1-SNAPSHOT 1.3.0+5 1.3.0-rc.1+5 \
      1.3.0.4 1.3 v1.3.0 01.3.0 ''; do
      refuses "$wf" "$version"
    done
  done
}

@test "every reusable publish workflow checks the version against its allowed pattern, in every mode" {
  grep -qF '[[ "$VERSION" =~ $allowed ]] || {' "$WF/reusable-npm-publish.yml"
  grep -qF '[[ "$VERSION" =~ $allowed ]] || {' "$WF/reusable-oci-publish.yml"
  grep -qF '[[ "$version" =~ $allowed ]] || {' "$WF/reusable-maven-publish.yml"
}

@test "every reusable publish workflow knows only release and dry-run" {
  local wf
  for wf in reusable-maven-publish.yml reusable-npm-publish.yml reusable-oci-publish.yml; do
    grep -qF 'release | dry-run) ;;' "$WF/$wf"
  done
}

@test "every publish workflow accepts the versions next-version.sh actually prints" {
  # The fixtures above are literals; this ties the checks to the producer of the version.
  unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_CEILING_DIRECTORIES
  export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.invalid
  export GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.invalid
  export GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null
  local repo="$BATS_TEST_TMPDIR/repo" release candidate wf
  git init -q -b main "$repo"
  git -C "$repo" -c core.hooksPath=/dev/null -c commit.gpgsign=false commit -q --allow-empty -m "feat: one"
  release="$("$BATS_TEST_DIRNAME/../publish/next-version.sh" --repo "$repo" --prefix v)"
  candidate="$("$BATS_TEST_DIRNAME/../publish/next-version.sh" --repo "$repo" --prefix v --candidate)"
  [ "$release" = 0.1.0 ]
  [ "$candidate" = 0.1.0-rc.1 ]
  for wf in "${WORKFLOWS[@]}"; do
    accepts "$wf" "$release"
    accepts "$wf" "$candidate"
  done
}
