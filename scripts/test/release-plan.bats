#!/usr/bin/env bats
# scripts/publish/release-plan.sh against fixture git repositories: what one release run publishes
# (TDR-CORE-0116). A merge to main publishes the next candidate x.y.z-rc.n and reserves its tag before
# the build; a manual run publishes a given candidate, or the public x.y.z the PO approved, built from
# the commit of the candidate it was tested as. Every refusal exits 2 before anything is built.
#
# Run: bats scripts/test/release-plan.bats

bats_require_minimum_version 1.5.0

load test-helper

setup() {
  bash_at_least_4_1 "${BASH_VERSINFO[0]}" "${BASH_VERSINFO[1]}"
  REPO_ROOT="$(cd "$BATS_TEST_DIRNAME/../.." && pwd)"
  SCRIPT="$REPO_ROOT/scripts/publish/release-plan.sh"
  unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_CEILING_DIRECTORIES
  export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.invalid
  export GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.invalid
  export GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null
  W="$BATS_TEST_TMPDIR/work"
  git init -q -b main "$W"
  commit "chore: seed"
  tag v0.1.4
}

commit() { # message
  git -C "$W" -c core.hooksPath=/dev/null -c commit.gpgsign=false commit -q --allow-empty -m "$1"
}

tag() { # name [commit]
  git -C "$W" -c tag.gpgsign=false tag -a "$1" -m "$1" "${2:-HEAD}"
}

sha() { # rev
  git -C "$W" rev-parse "$1^{commit}"
}

plan() { # args...
  run --separate-stderr "$SCRIPT" --repo "$W" --prefix v "$@"
}

# The plan printed: exit 0 and exactly these key=value lines, in this order.
assert_plan() { # expected-lines...
  [ "$status" -eq 0 ]
  local expected
  expected="$(printf '%s\n' "$@")"
  [ "$output" = "$expected" ]
}

assert_refused() { # stderr-fragment
  [ "$status" -eq 2 ]
  [ -z "$output" ]
  [[ "$stderr" == *"$1"* ]]
}

# --- A merge to main -------------------------------------------------------------------------------

@test "a merge publishes the next candidate from HEAD and reserves its tag before the build" {
  tag v1.0.4-rc.1
  commit "fix: one"
  plan
  assert_plan "version=1.0.4-rc.2" "commit=$(sha HEAD)" "reserve=true"
}

@test "a merge to a commit that is already a candidate is refused: a full re-run must not end green unpublished" {
  # The tag was reserved before the build: only re-running the failed jobs publishes it.
  commit "fix: one"
  tag v0.1.5-rc.1
  plan
  assert_refused "re-run only the failed jobs"
}

@test "a merge with no commit since the latest public version is refused" {
  plan
  assert_refused "nothing to release"
}

@test "the first merge of a stream that starts at 1.0.4 publishes 1.0.4-rc.1" {
  commit "feat: one"
  plan --floor 1.0.4
  assert_plan "version=1.0.4-rc.1" "commit=$(sha HEAD)" "reserve=true"
}

# --- A manual candidate ----------------------------------------------------------------------------

@test "a manual version below the floor is refused" {
  commit "fix: one"
  plan --floor 1.0.4 --version 0.2.0-rc.1
  assert_refused "below 1.0.4"
}


@test "a manual candidate is published from HEAD and reserves its tag: the first candidate 1.0.4-rc.1" {
  commit "fix: one"
  plan --version 1.0.4-rc.1
  assert_plan "version=1.0.4-rc.1" "commit=$(sha HEAD)" "reserve=true"
}

@test "a manual candidate whose tag exists is refused" {
  commit "fix: one"
  tag v1.0.4-rc.1 HEAD~1
  plan --version 1.0.4-rc.1
  assert_refused "v1.0.4-rc.1 exists"
}

@test "a manual candidate that does not follow the highest number tagged for its x.y.z is refused" {
  commit "fix: one"
  tag v1.0.4-rc.3
  commit "fix: two"
  plan --version 1.0.4-rc.2
  assert_refused "v1.0.4-rc.3"
}

@test "a manual candidate not above the latest public version is refused" {
  commit "fix: one"
  plan --version 0.1.4-rc.1
  assert_refused "not above the latest public version 0.1.4"
}

@test "a manual candidate on a commit that is already a candidate is refused" {
  commit "fix: one"
  tag v1.0.4-rc.1
  plan --version 1.0.5-rc.1
  assert_refused "v1.0.4-rc.1"
}

@test "a manual candidate with a candidate input is refused" {
  commit "fix: one"
  plan --version 1.0.4-rc.1 --candidate 1.0.4-rc.1
  assert_refused "--candidate"
}

# --- A public version ------------------------------------------------------------------------------

@test "a public version is built from its candidate's commit and tagged after the upload" {
  commit "fix: one"
  tag v1.0.4-rc.1
  local tested
  tested="$(sha HEAD)"
  commit "fix: a later change the PO did not test"
  plan --version 1.0.4 --candidate 1.0.4-rc.1
  assert_plan "version=1.0.4" "commit=$tested" "reserve=false"
}

@test "the PO may choose a version above the candidate's x.y.z" {
  commit "fix: one"
  tag v1.0.4-rc.1
  plan --version 1.1.0 --candidate 1.0.4-rc.1
  assert_plan "version=1.1.0" "commit=$(sha HEAD)" "reserve=false"
}

@test "a public version below its candidate's x.y.z is refused" {
  commit "feat: one"
  tag v1.1.0-rc.1
  plan --version 1.0.4 --candidate 1.1.0-rc.1
  assert_refused "below the candidate's 1.1.0"
}

@test "a public version without a candidate is refused" {
  commit "fix: one"
  plan --version 1.0.4
  assert_refused "--candidate"
}

@test "a candidate input that is not of the form x.y.z-rc.n is refused" {
  commit "fix: one"
  tag v1.0.4-rc.1
  plan --version 1.0.4 --candidate v1.0.4-rc.1
  assert_refused "--candidate"
}

@test "a candidate whose tag does not exist is refused" {
  commit "fix: one"
  plan --version 1.0.4 --candidate 1.0.4-rc.1
  assert_refused "v1.0.4-rc.1 does not exist"
}

@test "a candidate whose commit is not on the released branch is refused" {
  commit "fix: one"
  git -C "$W" switch -q -c elsewhere
  commit "fix: off main"
  tag v1.0.4-rc.1
  git -C "$W" switch -q main
  plan --version 1.0.4 --candidate 1.0.4-rc.1
  assert_refused "not on the branch"
}

@test "a public version whose tag exists is refused" {
  commit "fix: one"
  tag v1.0.4-rc.1
  tag v1.0.4
  commit "fix: two"
  tag v1.0.5-rc.1
  plan --version 1.0.4 --candidate 1.0.5-rc.1
  assert_refused "v1.0.4 exists"
}

@test "a public version not above the latest public version is refused" {
  commit "fix: one"
  tag v1.0.4-rc.1
  tag v2.0.0 HEAD~1
  plan --version 1.0.4 --candidate 1.0.4-rc.1
  assert_refused "not above the latest public version 2.0.0"
}

@test "a public version from a candidate older than the latest public version is refused" {
  commit "fix: one"
  tag v1.0.4-rc.1
  commit "fix: two"
  tag v1.0.5-rc.1
  tag v1.0.5
  commit "fix: three"
  plan --version 1.0.6 --candidate 1.0.4-rc.1
  assert_refused "older than the latest public version v1.0.5"
}

@test "a second public version on one commit is refused" {
  commit "fix: one"
  tag v1.0.4-rc.1
  tag v1.0.4
  plan --version 1.0.5 --candidate 1.0.4-rc.1
  assert_refused "already carries the public version v1.0.4"
}

# --- Bad input -------------------------------------------------------------------------------------

@test "a version of any other form is refused" {
  commit "fix: one"
  local version
  for version in 1.0.4-build.1 1.0.4-rc.0 1.0.4-SNAPSHOT 1.0.4-rc.1-SNAPSHOT 1.0.4+5 v1.0.4 1.0 ''; do
    plan --version "$version"
    assert_refused "--version"
  done
}

@test "a missing prefix and an unknown argument are refused" {
  run --separate-stderr "$SCRIPT" --repo "$W"
  assert_refused "--prefix"
  plan --bogus
  assert_refused "--bogus"
}
