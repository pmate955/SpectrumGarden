#!/usr/bin/env bash
# Writes release notes (Markdown) for a tag from the commits since the previous version tag.
#
# Usage: release-notes.sh <tag> [<version name>]
# Commits are grouped by the first word of their subject: "Add …" and similar are new features,
# "Fix …" are fixes, everything else is listed under other changes. Merge commits are skipped.
set -euo pipefail

tag="$1"
version="${2:-${tag#v}}"
repo="${GITHUB_REPOSITORY:-}"

# The newest version tag reachable from the commit before this tag.
prev="$(git describe --tags --abbrev=0 --match 'v[0-9]*' "${tag}^" 2>/dev/null || true)"
range="${prev:+${prev}..}${tag}"

subjects="$(git log --no-merges --reverse --format='%s' "$range")"

features_re='^(Add|Allow|Let|Support|Introduce|Enable|Show|Persist)\b'
fixes_re='^(Fix|Correct|Repair|Prevent|Avoid)\b'

section() {
    local title="$1" lines="$2"
    if [ -n "$lines" ]; then
        printf '\n### %s\n\n' "$title"
        printf '%s\n' "$lines" | sed 's/^/- /'
    fi
}

echo "## SpectrumGarden ${version}"
if [ -z "$subjects" ]; then
    printf '\nNo changes since %s.\n' "${prev:-the beginning}"
else
    section "New features" "$(printf '%s\n' "$subjects" | grep -E "$features_re" || true)"
    section "Fixes" "$(printf '%s\n' "$subjects" | grep -E "$fixes_re" || true)"
    section "Other changes" "$(printf '%s\n' "$subjects" | grep -Ev "$features_re|$fixes_re" || true)"
fi

echo
if [ -n "$prev" ]; then
    if [ -n "$repo" ]; then
        echo "**Full changelog:** https://github.com/${repo}/compare/${prev}...${tag}"
    else
        echo "Changes since ${prev}."
    fi
else
    echo "First release."
fi
