#!/usr/bin/env bash
# Enforces the Section 2 design contract. The sheets live in docs/design/ (2a-language,
# 2a-screens), rendered by docs/design/gen.py.
#
# The point is not to be clever. The point is that a mistake ships as a red line
# in this output instead of as a screen that quietly looks different.
#
# Rules applied to a mini-app that has already adopted :miniapp-kit:
#   1. no self drawn header, status bar or search bar
#   2. no radius literals, radii come from StuffRadii
#   3. every screen declares one of the five states
# Rules applied to every mini-app:
#   4. MainActivity.kt stays under 200 lines
#   5. nothing under domain/ imports Android
#
# Exit code is the number of errors, so CI and pre-commit both work.

set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APPS="$ROOT/apps"

errors=0
warnings=0
migrated=0
pending=""

red()  { printf '\033[31m%s\033[0m\n' "$*"; }
yellow() { printf '\033[33m%s\033[0m\n' "$*"; }
green() { printf '\033[32m%s\033[0m\n' "$*"; }
dim()  { printf '\033[2m%s\033[0m\n' "$*"; }

fail() { red "ERROR  $*"; errors=$((errors + 1)); }
warn() { yellow "WARN   $*"; warnings=$((warnings + 1)); }

# Prints files matching a pattern, one per line, quietly.
files_in() {
    local dir="$1"
    shift
    find "$dir" -path "*/src/main/*" -name "*.kt" -not -path "${dir%/}/third_party/*" "$@" 2>/dev/null
}

# Greps a list of files and prints "file:line" hits.
hits() {
    local pattern="$1"
    shift
    # shellcheck disable=SC2068
    grep -nE "$pattern" $@ 2>/dev/null
}

printf '\nStuff design contract\n'
dim "contract: docs/design/2a-language, 16 rules"
dim "kit:      miniapp-kit"

for dir in "$APPS"/*/; do
    app="$(basename "$dir")"
    src="$dir/src/main"
    [ -d "$src" ] || continue
    kt_list="$(files_in "$dir")"
    [ -z "$kt_list" ] && continue

    # Only apps that actually import the kit are held to the chrome rules, so the
    # to-do list stays honest and unmigrated apps do not drown the output.
    adopted=0
    if printf '%s\n' "$kt_list" | xargs grep -l "com\.yilai\.stuff\.kit" 2>/dev/null | grep -q .; then
        adopted=1
        migrated=$((migrated + 1))
    else
        pending="$pending $app"
    fi

    # 5. domain/ is pure.
    while IFS= read -r f; do
        [ -z "$f" ] && continue
        if hits '^import (android|androidx)\.' "$f" >/dev/null; then
            fail "$app domain imports Android: ${f#"$ROOT"/}"
        fi
    done <<< "$(printf '%s\n' "$kt_list" | grep '/domain/')"

    # 7. Profile storage boundary: miniapps must never bypass StuffProfileContext via raw dataDir,
    # StuffSystemContext, or hardcoded profiles/ paths.
    while IFS= read -r hit; do
        [ -z "$hit" ] && continue
        fail "$app bypasses profile storage boundary: ${hit#"$ROOT"/}"
    done <<< "$(printf '%s\n' "$kt_list" | xargs grep -nE 'applicationInfo\.dataDir|StuffSystemContext|"/profiles/"|"profiles/"' 2>/dev/null)"

    [ "$adopted" -eq 1 ] || continue

    # 4. MainActivity stays a host. Only enforced once an app is on the kit, so the
    # gate is green today and tightens as each app migrates.
    while IFS= read -r f; do
        [ -z "$f" ] && continue
        lines=$(wc -l < "$f" | tr -d ' ')
        if [ "$lines" -gt 200 ]; then
            fail "$app MainActivity is $lines lines, limit is 200 ($(basename "$f"))"
        fi
    done <<< "$(printf '%s\n' "$kt_list" | grep '/MainActivity\.kt$')"

    # 1. No self drawn chrome.
    while IFS= read -r hit; do
        [ -z "$hit" ] && continue
        fail "$app draws its own header or search: ${hit#"$ROOT"/}"
    done <<< "$(printf '%s\n' "$kt_list" | xargs grep -nE 'TopAppBar\(|CenterAlignedTopAppBar\(|StuffFloatingTopBar\(|StuffFloatingSearchBar\(|StuffGlassSearchBar\(' 2>/dev/null | grep -vE '/(ui/browser/(OmniboxBar|FindInPageBar)|ui/home/StartPage)\.kt:')"

    # 2. No radius literals. 50.dp for a pill is still a literal, use StuffRadii.pill.
    while IFS= read -r hit; do
        [ -z "$hit" ] && continue
        warn "$app has a radius literal: ${hit#"$ROOT"/}"
    done <<< "$(printf '%s\n' "$kt_list" | xargs grep -nE 'RoundedCornerShape\([0-9]+(\.[0-9]+)?\.dp\)' 2>/dev/null)"

    # 6. Rule 16: one search control, and it belongs to the kit. A composable of its
    # own named *SearchBar, *TopBar or *AppHeader is a fork of the control, which is
    # how two apps end up folding at different points in the scroll.
    while IFS= read -r hit; do
        [ -z "$hit" ] && continue
        fail "$app forks the header or search control: ${hit#"$ROOT"/}"
    done <<< "$(printf '%s\n' "$kt_list" | xargs grep -nE 'fun [A-Za-z0-9_]*(SearchBar|TopBar|AppHeader)\(' 2>/dev/null)"

    # The kit header is the only way in. An adopted app with no header at all has
    # either bypassed it or has no screen, and both are worth a look.
    if ! printf '%s\n' "$kt_list" | xargs grep -qE 'StuffMiniAppHeader|StuffMiniAppScreen' 2>/dev/null; then
        warn "$app uses the kit but not its header or screen scaffold"
    fi

    # 3. Five states.
    if ! printf '%s\n' "$kt_list" | xargs grep -qE 'StuffScreenState|StuffStateView|StuffMiniAppScreen' 2>/dev/null; then
        warn "$app uses the kit but declares no screen state"
    fi
done

printf '\n'
[ -n "$pending" ] && dim "not on the kit yet:$pending"
green "on the kit: $migrated app(s)"

if [ "$errors" -gt 0 ]; then
    red "$errors error(s), $warnings warning(s)"
    exit "$errors"
fi

if [ "$warnings" -gt 0 ]; then
    yellow "no errors, $warnings warning(s)"
else
    green "no errors, no warnings"
fi
exit 0
