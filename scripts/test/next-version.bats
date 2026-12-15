#!/usr/bin/env bats
# scripts/publish/next-version.sh against fixture git repositories: the next version of a
# published artifact from its tags and the Conventional Commits since the latest release, and every
# refusal. TDR-CORE-0116 sets the rules: a release is a plain x.y.z, a candidate x.y.z-rc.n whose
# number is never reused; nothing carries build metadata or SNAPSHOT.
#
# Run: bats scripts/test/next-version.bats

bats_require_minimum_version 1.5.0

load test-helper

setup() {
  bash_at_least_4_1 "${BASH_VERSINFO[0]}" "${BASH_VERSINFO[1]}"
  REPO_ROOT="$(cd "$BATS_TEST_DIRNAME/../.." && pwd)"
  SCRIPT="$REPO_ROOT/scripts/publish/next-version.sh"
  # A caller's git environment would point the fixture's git commands at the real repository.
  unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_CEILING_DIRECTORIES
  export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.invalid
  export GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.invalid
  export GIT_CONFIG_NOSYSTEM=1 GIT_CONFIG_GLOBAL=/dev/null
  W="$BATS_TEST_TMPDIR/work"
  git init -q -b main "$W"
  commit "chore: seed"
}

commit() { # message (subject, and optionally a blank line and a body)
  git -C "$W" -c core.hooksPath=/dev/null -c commit.gpgsign=false commit -q --allow-empty -m "$1"
}

tag() { # name
  git -C "$W" -c tag.gpgsign=false tag -a "$1" -m "$1"
}

next() { # args...
  run --separate-stderr "$SCRIPT" --repo "$W" "$@"
}

# A version the script printed: exactly the expected value on one line, and only numbers and dots:
# a plain x.y.z, never a prerelease part, build metadata or SNAPSHOT.
assert_published_version() { # expected
  [ "$status" -eq 0 ]
  [ "$output" = "$1" ]
  [ "${#lines[@]}" -eq 1 ]
  [[ "$output" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]]
}

# A refusal: exit 2, nothing on stdout, a message on stderr.
assert_refused() { # stderr-fragment
  [ "$status" -eq 2 ]
  [ -z "$output" ]
  [[ "$stderr" == *"$1"* ]]
}

@test "a fix after the latest release tag raises the patch version" {
  tag bdi-core/v1.2.3
  commit "fix(COMP-1): repair the thing" # ticket-tag-ok: a scoped subject as this repository writes them
  next --prefix bdi-core/v
  assert_published_version 1.2.4
}

@test "a feat after the latest release tag raises the minor version and resets the patch" {
  tag bdi-core/v1.2.3
  commit "feat(COMP-1): add the thing" # ticket-tag-ok: a scoped subject as this repository writes them
  next --prefix bdi-core/v
  assert_published_version 1.3.0
}

@test "a subject that is not a Conventional Commit counts as a patch" {
  tag bdi-core/v1.2.3
  commit "Merge pull request #12 from somewhere"
  next --prefix bdi-core/v
  assert_published_version 1.2.4
}

@test "a ! after the type raises the major version" {
  tag bdi-core/v1.2.3
  commit "feat!: drop the old endpoint"
  next --prefix bdi-core/v
  assert_published_version 2.0.0
}

@test "a ! after a scoped type raises the major version" {
  tag bdi-core/v1.2.3
  commit "fix(COMP-1)!: change what the response means" # ticket-tag-ok: a scoped subject as this repository writes them
  next --prefix bdi-core/v
  assert_published_version 2.0.0
}

@test "a BREAKING CHANGE footer raises the major version" {
  tag bdi-core/v1.2.3
  commit "$(printf 'fix(COMP-1): rename the field\n\nBREAKING CHANGE: the field is called id now')" # ticket-tag-ok: a scoped subject as this repository writes them
  next --prefix bdi-core/v
  assert_published_version 2.0.0
}

@test "a BREAKING-CHANGE footer raises the major version" {
  tag bdi-core/v1.2.3
  commit "$(printf 'chore: rename the field\n\nBREAKING-CHANGE: the field is called id now')"
  next --prefix bdi-core/v
  assert_published_version 2.0.0
}

@test "BREAKING CHANGE in the middle of a body line is not a footer" {
  tag bdi-core/v1.2.3
  commit "$(printf 'docs: explain the policy\n\nWe avoid a BREAKING CHANGE: see TDR-CORE-0092.')"
  next --prefix bdi-core/v
  assert_published_version 1.2.4
}

@test "the largest bump among the commits since the tag wins" {
  tag bdi-core/v1.2.3
  commit "fix: one"
  commit "feat: two"
  commit "chore: three"
  next --prefix bdi-core/v
  assert_published_version 1.3.0
}

@test "commits before the latest tag do not count" {
  commit "feat!: an old break"
  tag bdi-core/v2.0.0
  commit "fix: a new fix"
  next --prefix bdi-core/v
  assert_published_version 2.0.1
}

@test "the latest tag is the highest version, not the last in text order" {
  tag bdi-core/v1.9.0
  commit "fix: between"
  tag bdi-core/v1.10.0
  commit "fix: after"
  next --prefix bdi-core/v
  assert_published_version 1.10.1
}

@test "tags with another prefix are ignored" {
  tag bdi-core/v1.2.3
  commit "fix: one"
  tag v9.9.9
  tag tst/asr/5.0.0
  tag bdi-marketplace/v3.0.0
  next --prefix bdi-core/v
  assert_published_version 1.2.4
}

@test "a tag with a prerelease part, made by hand, is not a release to count from" {
  tag bdi-core/v1.2.3
  commit "feat: one"
  tag bdi-core/v1.3.0-rc.1
  commit "fix: two"
  next --prefix bdi-core/v
  assert_published_version 1.3.0
}

@test "a release tag not reachable from HEAD is ignored" {
  tag bdi-core/v1.2.3
  git -C "$W" switch -q -c elsewhere
  commit "feat: elsewhere"
  tag bdi-core/v1.3.0
  git -C "$W" switch -q main
  commit "fix: here"
  next --prefix bdi-core/v
  assert_published_version 1.2.4
}

@test "with no matching tag the version is the default initial version" {
  tag v9.9.9
  commit "feat: something"
  next --prefix bdi-core/v
  assert_published_version 0.1.0
}

@test "with no matching tag the version is the given initial version" {
  commit "feat: something"
  next --prefix bdi-core/v --initial 1.0.0
  assert_published_version 1.0.0
}

@test "no commits since the latest tag is refused: there is nothing to release" {
  tag bdi-core/v1.2.3
  next --prefix bdi-core/v
  assert_refused "no commits since bdi-core/v1.2.3"
}

@test "a missing prefix is refused" {
  next
  assert_refused "--prefix"
}

@test "an empty prefix is refused" {
  next --prefix ""
  assert_refused "--prefix"
}

@test "the former prerelease options are refused: a pull request publishes no version" {
  next --prefix bdi-core/v --pr 42 --sha HEAD
  assert_refused "--pr"
  next --prefix bdi-core/v --sha HEAD
  assert_refused "--sha"
}

@test "an initial version that is not plain SemVer is refused" {
  next --prefix bdi-core/v --initial 1.0.0-SNAPSHOT
  assert_refused "--initial"
  next --prefix bdi-core/v --initial 1.0
  assert_refused "--initial"
}

@test "a directory that is not a git repository is refused" {
  mkdir "$BATS_TEST_TMPDIR/plain"
  run --separate-stderr "$SCRIPT" --repo "$BATS_TEST_TMPDIR/plain" --prefix bdi-core/v
  assert_refused "not a git repository"
}

@test "a repository with no commits is refused, not read as one with no tags" {
  git init -q -b main "$BATS_TEST_TMPDIR/empty"
  run --separate-stderr "$SCRIPT" --repo "$BATS_TEST_TMPDIR/empty" --prefix bdi-core/v
  assert_refused "no commit at HEAD"
}

@test "a shallow clone is refused: its release tags are missing, so the version would regress" {
  tag bdi-core/v1.2.3
  commit "fix: one"
  git clone -q --depth 1 "file://$W" "$BATS_TEST_TMPDIR/shallow"
  run --separate-stderr "$SCRIPT" --repo "$BATS_TEST_TMPDIR/shallow" --prefix bdi-core/v
  assert_refused "shallow clone"
  [[ "$stderr" == *"fetch-depth: 0"* ]]
}

@test "an unknown argument is refused" {
  next --prefix bdi-core/v --bogus
  assert_refused "--bogus"
}

# --- Candidates (TDR-CORE-0116): x.y.z-rc.n, published on every merge to main. ---------------------

# A candidate the script printed: exactly the expected value on one line, of the form x.y.z-rc.n.
assert_candidate() { # expected
  [ "$status" -eq 0 ]
  [ "$output" = "$1" ]
  [ "${#lines[@]}" -eq 1 ]
  [[ "$output" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)-rc\.[1-9][0-9]*$ ]]
}

@test "the first candidate after a release is the next version, rc.1" {
  tag v1.2.3
  commit "fix: repair the thing"
  next --prefix v --candidate
  assert_candidate 1.2.4-rc.1
}

@test "a candidate's x.y.z follows the commit types, as a release does" {
  tag v1.2.3
  commit "feat: a new thing"
  next --prefix v --candidate
  assert_candidate 1.3.0-rc.1
  commit "feat!: an incompatible thing"
  next --prefix v --candidate
  assert_candidate 2.0.0-rc.1
}

@test "the next candidate of the same x.y.z counts up from the highest one tagged" {
  tag v1.2.3
  commit "fix: one"
  tag v1.2.4-rc.1
  commit "fix: two"
  tag v1.2.4-rc.2
  commit "fix: three"
  next --prefix v --candidate
  assert_candidate 1.2.4-rc.3
}

@test "a candidate number is never reused, also when its build failed or its tag is on another branch" {
  tag v1.2.3
  commit "fix: one"
  git -C "$W" switch -q -c elsewhere
  commit "fix: a build that failed after taking its number"
  tag v1.2.4-rc.7
  git -C "$W" switch -q main
  commit "fix: two"
  next --prefix v --candidate
  assert_candidate 1.2.4-rc.8
}

@test "the numbers count in numeric order: rc.10 follows rc.9" {
  tag v1.2.3
  commit "fix: one"
  tag v1.2.4-rc.9
  commit "fix: two"
  tag v1.2.4-rc.10
  commit "fix: three"
  next --prefix v --candidate
  assert_candidate 1.2.4-rc.11
}

@test "a feat after patch candidates moves to the next minor, starting at rc.1" {
  tag v1.2.3
  commit "fix: one"
  tag v1.2.4-rc.1
  commit "feat: two"
  next --prefix v --candidate
  assert_candidate 1.3.0-rc.1
}

@test "a candidate never falls below an existing candidate's x.y.z: a stream seeded at 1.0.4-rc.1 continues from it" {
  tag v0.1.4
  commit "fix: one"
  tag v1.0.4-rc.1
  commit "fix: two"
  next --prefix v --candidate
  assert_candidate 1.0.4-rc.2
  commit "feat!: an incompatible thing, still below the seeded line"
  next --prefix v --candidate
  assert_candidate 1.0.4-rc.2
}

@test "candidates of a version already released do not count" {
  tag v1.2.3
  commit "fix: one"
  tag v1.2.4-rc.1
  tag v1.2.4
  commit "fix: two"
  next --prefix v --candidate
  assert_candidate 1.2.5-rc.1
}

@test "with no release tag, a candidate starts at the initial version, or continues an existing candidate" {
  next --prefix v --candidate --initial 1.0.4
  assert_candidate 1.0.4-rc.1
  tag v1.0.4-rc.1
  commit "fix: one"
  next --prefix v --candidate --initial 1.0.4
  assert_candidate 1.0.4-rc.2
}

@test "candidate tags with another prefix, or not of the form x.y.z-rc.n, are ignored" {
  tag v1.2.3
  commit "fix: one"
  tag other/v1.2.4-rc.5
  tag v1.2.4-rc.0
  tag v1.2.4-rc.07
  tag v1.2.4-build.9
  tag v1.2.4-rc.3-SNAPSHOT
  commit "fix: two"
  next --prefix v --candidate
  assert_candidate 1.2.4-rc.1
}

@test "a commit that already carries a candidate is refused with exit 3, so a re-run publishes nothing twice" {
  tag v1.2.3
  commit "fix: one"
  tag v1.2.4-rc.1
  next --prefix v --candidate
  [ "$status" -eq 3 ]
  [ -z "$output" ]
  [[ "$stderr" == *"v1.2.4-rc.1"* ]]
}

@test "a lower candidate number listed after a higher one does not lower the result" {
  # Tags list in text order, so rc.9 comes after rc.10: the loop ends on a comparison that is false.
  tag v1.2.3
  commit "fix: one"
  tag v1.2.4-rc.10
  commit "fix: two"
  tag v1.2.4-rc.9
  commit "fix: three"
  next --prefix v --candidate
  assert_candidate 1.2.4-rc.11
}

@test "a floor raises a lower computed version: the first candidate of a stream that starts at 1.0.4" {
  tag v0.1.4
  commit "feat: one"
  next --prefix v --candidate --floor 1.0.4
  assert_candidate 1.0.4-rc.1
  next --prefix v --floor 1.0.4
  assert_published_version 1.0.4
}

@test "a floor does not lower a higher computed version" {
  tag v1.2.3
  commit "fix: one"
  next --prefix v --candidate --floor 1.0.4
  assert_candidate 1.2.4-rc.1
}

@test "a floor that is not plain SemVer is refused" {
  next --prefix v --floor 1.0.4-rc.1
  assert_refused "--floor"
}

@test "without --candidate the version stays a plain release, whatever candidates exist" {
  tag v1.2.3
  commit "fix: one"
  tag v1.2.4-rc.4
  commit "fix: two"
  next --prefix v
  assert_published_version 1.2.4
}

# --- Snapshots (TDR-CORE-0116): the next candidate, unpublished, x.y.z-rc.n-SNAPSHOT. ---------------

assert_snapshot() { # expected
  [ "$status" -eq 0 ]
  [ "$output" = "$1" ]
  [ "${#lines[@]}" -eq 1 ]
  [[ "$output" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)-rc\.[1-9][0-9]*-SNAPSHOT$ ]]
}

@test "a snapshot is the next candidate with -SNAPSHOT: 1.0.4-rc.2-SNAPSHOT after 1.0.4-rc.1" {
  tag v0.1.4
  commit "fix: one"
  tag v1.0.4-rc.1
  commit "fix: two"
  next --prefix v --snapshot --floor 1.0.4
  assert_snapshot 1.0.4-rc.2-SNAPSHOT
}

@test "a snapshot of a commit that already is a candidate is the next candidate, not a refusal" {
  tag v1.2.3
  commit "fix: one"
  tag v1.2.4-rc.1
  next --prefix v --snapshot
  assert_snapshot 1.2.4-rc.2-SNAPSHOT
}

@test "a snapshot of a commit that is the latest public version is the next patch's first candidate" {
  commit "fix: one"
  tag v1.2.3
  next --prefix v --snapshot
  assert_snapshot 1.2.4-rc.1-SNAPSHOT
}

@test "with --snapshot, --candidate is implied" {
  tag v1.2.3
  commit "feat: one"
  next --prefix v --candidate --snapshot
  assert_snapshot 1.3.0-rc.1-SNAPSHOT
}
