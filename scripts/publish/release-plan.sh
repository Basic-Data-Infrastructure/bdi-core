#!/usr/bin/env bash
# What one release run publishes (TDR-CORE-0116), checked before anything is built.
#
# Usage:
#   release-plan.sh --prefix <tag-prefix> [--floor <x.y.z>] [--version <version> [--candidate <x.y.z-rc.n>]]
#                   [--repo <dir>]
#
#   no --version  a merge to the branch at HEAD: the next candidate x.y.z-rc.n, from
#                 scripts/publish/next-version.sh --candidate, built from HEAD.
#   --version     a manual run. A candidate x.y.z-rc.n is built from HEAD; it must not take a number
#                 below the highest one tagged for its x.y.z, which is how the first candidate of a
#                 stream is given. A public x.y.z needs --candidate, the candidate the PO approved,
#                 and is built from the commit that candidate's tag points to, which must be on HEAD's
#                 history; the PO may choose a higher x.y.z than the candidate's, never a lower one.
#   --floor       the lowest x.y.z this stream publishes: a computed one is raised to it, a given one
#                 below it is refused (bdi-core's stream starts at 1.0.4, TDR-CORE-0116 decision 4).
#   --repo        the git checkout to read (default: the current directory): a full clone with its tags.
#
# Prints, on stdout, key=value lines for $GITHUB_OUTPUT and exits 0:
#   version=<version>, commit=<sha to build>, reserve=<true|false>
# reserve=true means the run pushes the tag <prefix><version> on that commit before it builds, so the
# number stays used if the build fails; a public version is tagged after its upload instead.
#
# On any refusal it prints nothing on stdout, the reason on stderr, and exits 2.
set -euo pipefail

readonly RELEASE_RE='^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'
readonly CANDIDATE_RE='^((0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*))-rc\.([1-9][0-9]*)$'

die() {
  echo "release-plan: $*" >&2
  exit 2
}

# True when version $1 is higher than version $2 (both x.y.z).
version_gt() {
  [[ "$1" != "$2" && "$(printf '%s\n%s\n' "$1" "$2" | sort -V | tail -n 1)" == "$1" ]]
}

tag_exists() { # name
  git -C "$repo" rev-parse -q --verify "refs/tags/$1" >/dev/null
}

prefix="" floor="" version="" version_given=false candidate="" candidate_given=false repo="."
while (($#)); do
  case "$1" in
    --prefix | --floor | --version | --candidate | --repo)
      (($# >= 2)) || die "$1 needs a value"
      case "$1" in
        --prefix) prefix="$2" ;;
        --floor) floor="$2" ;;
        --version) version="$2" version_given=true ;;
        --candidate) candidate="$2" candidate_given=true ;;
        --repo) repo="$2" ;;
      esac
      shift 2
      ;;
    *) die "unknown argument: $1" ;;
  esac
done

[[ -n "$prefix" ]] || die "--prefix <tag-prefix> is required and must not be empty"
[[ -z "$floor" || "$floor" =~ $RELEASE_RE ]] || die "--floor must be a plain x.y.z, got: '$floor'"
git -C "$repo" rev-parse --verify --quiet 'HEAD^{commit}' >/dev/null || die "no commit at HEAD in $repo"

# A merge: the next candidate, or nothing when HEAD already is one.
if [[ "$version_given" == false ]]; then
  [[ "$candidate_given" == false ]] || die "--candidate needs --version: a merge publishes the next candidate"
  status=0
  floor_args=()
  [[ -z "$floor" ]] || floor_args=(--floor "$floor")
  version="$("$(dirname "$0")/next-version.sh" --prefix "$prefix" --candidate "${floor_args[@]}" --repo "$repo")" \
    || status=$?
  case "$status" in
    0) ;;
    3) die "HEAD already carries its candidate tag, reserved by an earlier run of this merge: if that run's build failed, re-run only the failed jobs, which publish the reserved version" ;;
    *) exit 2 ;;
  esac
  printf 'version=%s\ncommit=%s\nreserve=true\n' "$version" "$(git -C "$repo" rev-parse 'HEAD^{commit}')"
  exit 0
fi

# Checks that hold for every manual run.
if [[ "$version" =~ $CANDIDATE_RE ]]; then
  core="${BASH_REMATCH[1]}" number="${BASH_REMATCH[5]}"
elif [[ "$version" =~ $RELEASE_RE ]]; then
  core="$version" number=""
else
  die "--version must be a public x.y.z or a candidate x.y.z-rc.n, got: '$version'"
fi
if [[ -n "$floor" ]] && version_gt "$floor" "$core"; then
  die "$version is below $floor, where this stream starts"
fi
! tag_exists "$prefix$version" || die "the tag $prefix$version exists already: a version is never published twice"
latest=""
while IFS= read -r name; do
  [[ "$name" == "$prefix"* && "${name#"$prefix"}" =~ $RELEASE_RE ]] || continue
  if [[ -z "$latest" ]] || version_gt "${name#"$prefix"}" "$latest"; then
    latest="${name#"$prefix"}"
  fi
done < <(git -C "$repo" tag --list)
if [[ -n "$latest" ]] && ! version_gt "$core" "$latest"; then
  die "$version is not above the latest public version $latest"
fi

# A manual candidate: from HEAD, with a number above every one tagged for its x.y.z.
if [[ -n "$number" ]]; then
  [[ "$candidate_given" == false ]] || die "--candidate is only for a public version, not for the candidate $version"
  while IFS= read -r name; do
    [[ "$name" == "$prefix"* && "${name#"$prefix"}" =~ $CANDIDATE_RE ]] || continue
    die "HEAD is already the candidate $name: a commit is published as one candidate"
  done < <(git -C "$repo" tag --points-at HEAD --list)
  while IFS= read -r name; do
    [[ "$name" == "$prefix"* && "${name#"$prefix"}" =~ $CANDIDATE_RE ]] || continue
    if [[ "${BASH_REMATCH[1]}" == "$core" ]] && ((BASH_REMATCH[5] >= number)); then
      die "$version does not follow the candidate $name: a candidate number is never reused or taken out of order"
    fi
  done < <(git -C "$repo" tag --list)
  printf 'version=%s\ncommit=%s\nreserve=true\n' "$version" "$(git -C "$repo" rev-parse 'HEAD^{commit}')"
  exit 0
fi

# A public version: from the commit of the candidate the PO approved.
[[ "$candidate_given" == true ]] || die "a public version needs --candidate, the x.y.z-rc.n the PO approved"
[[ "$candidate" =~ $CANDIDATE_RE ]] || die "--candidate must be a candidate x.y.z-rc.n, got: '$candidate'"
candidate_core="${BASH_REMATCH[1]}"
tag_exists "$prefix$candidate" || die "the candidate tag $prefix$candidate does not exist"
commit="$(git -C "$repo" rev-parse "refs/tags/$prefix$candidate^{commit}")"
git -C "$repo" merge-base --is-ancestor "$commit" HEAD \
  || die "the candidate $prefix$candidate is not on the branch this run releases from"
if version_gt "$candidate_core" "$version"; then
  die "$version is below the candidate's $candidate_core: the PO may choose a higher version, never a lower one"
fi
if [[ -n "$latest" ]] \
  && ! git -C "$repo" merge-base --is-ancestor "refs/tags/$prefix$latest^{commit}" "$commit"; then
  die "the candidate $prefix$candidate is older than the latest public version $prefix$latest: it lacks that release's changes"
fi
while IFS= read -r name; do
  [[ "$name" == "$prefix"* && "${name#"$prefix"}" =~ $RELEASE_RE ]] || continue
  die "the candidate's commit already carries the public version $name"
done < <(git -C "$repo" tag --points-at "$commit" --list)
printf 'version=%s\ncommit=%s\nreserve=false\n' "$version" "$commit"
