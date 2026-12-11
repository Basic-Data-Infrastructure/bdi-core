# Updating the vendored AfkBuild harness

`.claude/workflows/AfkBuild.js` here is generated — never hand-edit it. It is
spliced from afkbuild's own harness source plus this repo's own
`.claude/afkbuild-profile.md`. Full background:
[afkbuild's consumer-update doc](https://bitbucket.org/first8/afkbuild/src/main/docs/consumer-update.md).

## To pull in a new afkbuild.js version

Needs a checkout of `git@bitbucket.org:first8/afkbuild.git` — adjust the path
below to wherever yours is:

```
cd <afkbuild-checkout> && git pull
<afkbuild-checkout>/scripts/vendor-afkbuild.sh <this-repo> --write \
  --profile <this-repo>/.claude/afkbuild-profile.md --name <profile-name> --key COMP-9
```

`<profile-name>` is this repository's profile name as the afkbuild repository registers it
(its `profiles/<profile-name>.md`); it does not change between updates.

It refuses to run over uncommitted local changes to
`.claude/workflows/AfkBuild.js`, and refuses (without `--force`) to silently
replace this splice with the unspliced multi-profile baseline or with another
project's profile. On success it prints "all four checks passed" — review the
diff, commit both `.claude/workflows/AfkBuild.js` and (if you also touched it)
`.claude/afkbuild-profile.md` together, and push a branch (never straight to
`main`).

**"All four checks passed" does not mean the profile is up to date.** A slot this
profile leaves out quietly takes the Template's default. The afkbuild repository
keeps its own copy of this profile (`profiles/<profile-name>.md`), and that copy gets each
new slot first. Before re-vendoring, list the slot keys that copy has and this one
lacks, and port each one here:

```
diff <(sed -n '/^---$/,/^---$/p' <afkbuild-checkout>/profiles/<profile-name>.md | grep -oE '^[A-Za-z][A-Za-z0-9.-]*:' | sort -u) \
     <(sed -n '/^---$/,/^---$/p' <this-repo>/.claude/afkbuild-profile.md | grep -oE '^[A-Za-z][A-Za-z0-9.-]*:' | sort -u)
```

Lines marked `<` are slots the harness copy has and this profile lacks. Port each new
harness slot. Skip the ones that are only that copy's own staleness: as of
2026-11-08 it still names the retired `asr-frontend` module instead of the two
portals, and it writes `compliance: none` where this profile declares
`compliance.<name>` Enforcers. The re-vendor that first carried `retest.*`
(PR #1052) shipped without it. Until that was fixed, a `bug` ticket would have
closed straight to Done instead of going to its reporter for a retest.

## To confirm what's currently vendored, without changing anything

```
<afkbuild-checkout>/scripts/vendor-afkbuild.sh <this-repo> --check
```

## If your own profile changed (a new verify rung, a new module, ...)

Edit `.claude/afkbuild-profile.md` directly, then re-run the `--write`
command above — no afkbuild update needed for a profile-only change.

## If something breaks

No Jira access is assumed for this. Write a short Markdown file — see
[afkbuild-issue-template.md](afkbuild-issue-template.md) — and email it to the
AfkBuild maintainer (hartmut.benz@first8.nl).
