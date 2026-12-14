# Shared helper for the bats suites under scripts/test/: `load test-helper`.

# Fails unless bash $1.$2 is at least 4.1 (BASH_VERSINFO supplies the real values): a [[ ]] that
# fails mid-test fails the test only on bash 4.1 and later, so on an older bash a suite would pass
# whatever the script does.
bash_at_least_4_1() { # major minor
  if (($1 < 4 || ($1 == 4 && $2 < 1))); then
    echo "bash $1.$2 is older than 4.1, which these suites need" >&2
    return 1
  fi
}
