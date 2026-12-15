#!/usr/bin/env bash
# The next version of a published artifact (TDR-CORE-0116): a public x.y.z worked out from the latest
# release tag and the Conventional Commits since it, or with --candidate the next candidate x.y.z-rc.n
# of that version. A merge to main publishes a candidate; a public version waits for the PO's approval.
# A pull request publishes none.
#
# Usage:
#   next-version.sh --prefix <tag-prefix> [--candidate | --snapshot] [--initial <x.y.z>] [--floor <x.y.z>]
#                   [--repo <dir>]
#
#   --prefix     the tag prefix that marks this artifact's versions, e.g. bdi-core/v. Only tags
#                <prefix>X.Y.Z (releases) and <prefix>X.Y.Z-rc.N (candidates) count; any other tag
#                is ignored, so other tags in the same repository cannot change the result.
#   --candidate  print the next candidate x.y.z-rc.n instead of the next release x.y.z.
#   --snapshot   print the next candidate with -SNAPSHOT, x.y.z-rc.n-SNAPSHOT: the version of a build
#                that publishes nothing (CI, a laptop). It never refuses a commit that already is a
#                candidate or the latest release: such a build is still a build towards the next one.
#   --initial    the version when no release tag reachable from HEAD exists yet (default 0.1.0).
#                Printed as is, not bumped.
#   --floor      the lowest x.y.z to print: a lower computed one is raised to it, so a stream can start
#                at a given version (bdi-core's starts at 1.0.4, TDR-CORE-0116 decision 4).
#   --repo      the git checkout to read (default: the current directory). It must be a full clone
#                with its tags (actions/checkout: fetch-depth: 0): a shallow clone lacks the tags, and
#                counting from none would regress the version, so it is refused.
#
# The release, over every commit since the latest release tag reachable from HEAD: a ! after the
# type, or a "BREAKING CHANGE:" / "BREAKING-CHANGE:" footer, raises the major version; a feat raises
# the minor version; anything else, including a subject that is no Conventional Commit, the patch
# version.
#
# A candidate's x.y.z is that release, but never below the x.y.z of a candidate reachable from HEAD
# that is above the latest release: a stream started at a given candidate continues from it. Its n is
# one more than the highest n tagged for that x.y.z anywhere in the repository, so a number is never
# reused, also when the build that took it failed or its tag sits on another branch.
#
# Prints exactly one version on stdout and exits 0: x.y.z, x.y.z-rc.n with --candidate, or
# x.y.z-rc.n-SNAPSHOT with --snapshot; never build metadata (+...).
# On bad input, or when there is no commit since the latest release tag (nothing to release), it
# prints nothing on stdout, a message on stderr, and exits 2. With --candidate, when HEAD already
# carries a candidate tag it prints nothing, names that tag on stderr, and exits 3: there is nothing
# new to publish.
set -euo pipefail

readonly SEMVER_RE='^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'
readonly CANDIDATE_RE='^((0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*))-rc\.([1-9][0-9]*)$'

die() {
  echo "next-version: $*" >&2
  exit 2
}

# True when version $1 is higher than version $2 (both x.y.z).
version_gt() {
  [[ "$1" != "$2" && "$(printf '%s\n%s\n' "$1" "$2" | sort -V | tail -n 1)" == "$1" ]]
}

prefix="" prefix_given=false initial="0.1.0" floor="" repo="." candidate=false snapshot=false
while (($#)); do
  case "$1" in
    --candidate)
      candidate=true
      shift
      ;;
    --snapshot)
      candidate=true snapshot=true
      shift
      ;;
    --prefix | --initial | --floor | --repo)
      (($# >= 2)) || die "$1 needs a value"
      case "$1" in
        --prefix) prefix="$2" prefix_given=true ;;
        --initial) initial="$2" ;;
        --floor) floor="$2" ;;
        --repo) repo="$2" ;;
      esac
      shift 2
      ;;
    *) die "unknown argument: $1" ;;
  esac
done

[[ "$prefix_given" == true && -n "$prefix" ]] || die "--prefix <tag-prefix> is required and must not be empty"
[[ "$initial" =~ $SEMVER_RE ]] || die "--initial must be plain SemVer x.y.z, got: $initial"
[[ -z "$floor" || "$floor" =~ $SEMVER_RE ]] || die "--floor must be plain SemVer x.y.z, got: $floor"

git -C "$repo" rev-parse --git-dir >/dev/null 2>&1 || die "not a git repository: $repo"
git -C "$repo" rev-parse --verify --quiet 'HEAD^{commit}' >/dev/null || die "no commit at HEAD in $repo"
shallow="$(git -C "$repo" rev-parse --is-shallow-repository)" || die "cannot tell whether $repo is a shallow clone"
[[ "$shallow" == false ]] \
  || die "$repo is a shallow clone: its release tags are missing, so the version would regress; fetch the full history and tags (actions/checkout: fetch-depth: 0)"

# A commit that is already a candidate has nothing new to publish: a re-run must not publish it twice.
if [[ "$candidate" == true && "$snapshot" == false ]]; then
  while IFS= read -r name; do
    [[ "$name" == "$prefix"* && "${name#"$prefix"}" =~ $CANDIDATE_RE ]] || continue
    echo "next-version: HEAD is already the candidate $name: nothing new to publish" >&2
    exit 3
  done < <(git -C "$repo" tag --points-at HEAD --list)
fi

# The highest <prefix>X.Y.Z tag reachable from HEAD; a tag with anything after X.Y.Z is not a release.
latest="" latest_version=""
while IFS= read -r name; do
  [[ "$name" == "$prefix"* ]] || continue
  version="${name#"$prefix"}"
  [[ "$version" =~ $SEMVER_RE ]] || continue
  if [[ -z "$latest_version" ]] || version_gt "$version" "$latest_version"; then
    latest="$name" latest_version="$version"
  fi
done < <(git -C "$repo" tag --merged HEAD --list)

if [[ -z "$latest" ]]; then
  next="$initial"
else
  [[ "$latest_version" =~ $SEMVER_RE ]]
  major="${BASH_REMATCH[1]}" minor="${BASH_REMATCH[2]}" patch="${BASH_REMATCH[3]}"
  # NUL-separated full messages, so a footer in the body is seen and messages cannot run together.
  bump="" count=0
  while IFS= read -r -d '' message; do
    count=$((count + 1))
    subject="${message%%$'\n'*}"
    if [[ "$subject" =~ ^[A-Za-z]+(\([^\)]*\))?!: ]] \
      || grep -Eq '^BREAKING[ -]CHANGE: ' <<<"$message"; then
      bump=major
    elif [[ "$subject" =~ ^feat(\([^\)]*\))?: && "$bump" != major ]]; then
      bump=minor
    elif [[ -z "$bump" ]]; then
      bump=patch
    fi
  done < <(git -C "$repo" log -z --format=%B "$latest..HEAD")
  if ((count == 0)); then
    # A snapshot of the released commit itself builds towards the next patch.
    [[ "$snapshot" == true ]] || die "no commits since $latest: nothing to release"
    bump=patch
  fi
  case "$bump" in
    major) next="$((major + 1)).0.0" ;;
    minor) next="$major.$((minor + 1)).0" ;;
    patch) next="$major.$minor.$((patch + 1))" ;;
  esac
fi

if [[ -n "$floor" ]] && version_gt "$floor" "$next"; then
  next="$floor"
fi

if [[ "$candidate" == true ]]; then
  # The floor: the highest x.y.z of a candidate reachable from HEAD that is above the latest release.
  while IFS= read -r name; do
    [[ "$name" == "$prefix"* && "${name#"$prefix"}" =~ $CANDIDATE_RE ]] || continue
    core="${BASH_REMATCH[1]}"
    if [[ -z "$latest_version" ]] || version_gt "$core" "$latest_version"; then
      if version_gt "$core" "$next"; then
        next="$core"
      fi
    fi
  done < <(git -C "$repo" tag --merged HEAD --list)
  # The number: one more than the highest ever tagged for that x.y.z, on any branch.
  highest=0
  while IFS= read -r name; do
    [[ "$name" == "$prefix"* && "${name#"$prefix"}" =~ $CANDIDATE_RE ]] || continue
    [[ "${BASH_REMATCH[1]}" == "$next" ]] || continue
    if ((BASH_REMATCH[5] > highest)); then
      highest="${BASH_REMATCH[5]}"
    fi
  done < <(git -C "$repo" tag --list)
  next="$next-rc.$((highest + 1))"
  [[ "$snapshot" == false ]] || next="$next-SNAPSHOT"
fi

printf '%s\n' "$next"
