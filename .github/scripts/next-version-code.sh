#!/usr/bin/env bash
# Reserves the next versionCode as the ref refs/vc/<number>. Creating a ref is atomic, so two runs
# never get the same number, and nothing has to be committed.
set -euo pipefail

base=$(sed -n "s/.*versionCode = .*'\([0-9]*\)') as int.*/\1/p" app/build.gradle)
for _ in 1 2 3 4 5; do
  refs=$(gh api --paginate "repos/$GITHUB_REPOSITORY/git/matching-refs/vc/" -q '.[].ref')
  last=$(printf '%s\n' "$refs" | sed 's|^refs/vc/||' | sort -n | tail -1)
  code=$(( (last > base ? last : base) + 1 ))
  if gh api "repos/$GITHUB_REPOSITORY/git/refs" -f ref="refs/vc/$code" -f sha="$GITHUB_SHA" >/dev/null; then
    echo "code=$code" >> "$GITHUB_OUTPUT"
    echo "versionCode $code"
    exit 0
  fi
  sleep 2
done
echo "Could not reserve a versionCode"
exit 1
