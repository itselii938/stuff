#!/usr/bin/env bash
# Fails if the stable app carries any beta-only code.
#
# The two builds are different apps, not one app with a switch. A flavour, a
# runtime flag or a deleted UI section is not proof that the code is gone; the
# dex is. This unzips the F-Droid APK and greps every symbol that only exists
# because beta self-updates or reports usage.
#
# Usage:
#   ./scripts/check_stable_clean.sh
#   APK=app/build/outputs/apk/beta/release/app-beta-release.apk ./scripts/check_stable_clean.sh
#
# The second form is the negative test: pointing it at the beta APK must fail.
# Exit code is the number of forbidden hits, so 0 is clean.

set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="${APK:-$ROOT/app/build/outputs/apk/fdroid/release/app-fdroid-release-unsigned.apk}"

if [ ! -f "$APK" ]; then
  echo "ERROR  no apk at $APK"
  echo "       run ./gradlew :app:assembleFdroidRelease first"
  exit 1
fi

# Anything in here means stable can reach, or carry, something it must not.
FORBIDDEN=(
  "Lcom/yilai/stuff/channel/"
  "Lcom/yilai/stuff/core/telemetry/"
  "StuffTelemetry"
  "StuffOtaUpdater"
  "StuffAutoUpdateScheduler"
  "BetaUpdatePrefs"
  "UpdateSettingsPanel"
  "/ai/telemetry"
  "_bridge/status"
  "delta-from-version"
  "Stuff Beta"
  # The crash injector is a testing instrument, not a setting. Stable must not be able to throw
  # on purpose any more than it can update itself.
  "Deliberate crash"
  "crash_inject"
  "CrashInjector"
  "BetaChannelProvider"
)

# Strings that are tolerated for now, with the reason, so they stay visible
# instead of being quietly forgotten.
SOFT=(
  "ota-wogongzuo"
  "files.wogongzuo.dev"
)

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
unzip -o -q "$APK" 'classes*.dex' -d "$WORK" || {
  echo "ERROR  $APK has no classes.dex"
  exit 1
}

STRINGS="$WORK/strings.txt"
: >"$STRINGS"
for dex in "$WORK"/classes*.dex; do
  strings "$dex" >>"$STRINGS"
done
sort -u -o "$STRINGS" "$STRINGS"

failures=0
for needle in "${FORBIDDEN[@]}"; do
  hits="$(grep -F -- "$needle" "$STRINGS" || true)"
  if [ -n "$hits" ]; then
    echo "ERROR  stable contains $needle"
    printf '       %s\n' $(echo "$hits" | head -3)
    failures=$((failures + 1))
  fi
done

for needle in "${SOFT[@]}"; do
  if grep -q -F -- "$needle" "$STRINGS"; then
    echo "WARN   stable still mentions $needle"
  fi
done

# The reverse of the check above: a component the manifest declares but the dex cannot
# build. That combination crashes the process every time the component is invoked, and
# because a receiver is invoked by a system broadcast it crashes again on every boot,
# time sync and timezone change. Autorecovery hides it, so it ships unnoticed.
aapt2_bin=""
for candidate in "${ANDROID_HOME:-}/build-tools"/*/aapt2 "$HOME/Library/Android/sdk/build-tools"/*/aapt2; do
  if [ -x "$candidate" ]; then aapt2_bin="$candidate"; fi
done

if [ -z "$aapt2_bin" ]; then
  echo "WARN   no aapt2 found, skipping the manifest component check"
else
  pkg="$("$aapt2_bin" dump badging "$APK" 2>/dev/null | sed -n "s/^package: name='\([^']*\)'.*/\1/p")"
  tree="$WORK/manifest.txt"
  "$aapt2_bin" dump xmltree --file AndroidManifest.xml "$APK" >"$tree" 2>/dev/null || : >"$tree"

  broken="$(awk -v pkg="$pkg" '
    /^ *E: (activity|activity-alias|service|receiver|provider) / { kind=$2; next }
    /^ *E: / { kind="" ; next }
    /:name\(/ && kind != "" {
      name=$0
      sub(/.*="?"/, "", name)
      sub(/".*/, "", name)
      if (name ~ /^\./) name = pkg name
      if (name ~ /^android\./ || name ~ /^androidx\./) next
      if (name !~ /^[a-zA-Z0-9_.]+$/) next
      print kind " " name
      kind=""
    }
  ' "$tree")"

  while read -r kind name; do
    [ -z "$kind" ] && continue
    symbol="L$(printf '%s' "$name" | tr '.' '/')"
    if ! grep -q -F -- "$symbol;" "$STRINGS"; then
      echo "ERROR  manifest declares $kind $name but the dex has no such class"
      failures=$((failures + 1))
    fi
  done <<<"$broken"
fi

# A package-name check on ".beta" is how stable used to decide its own wording. That
# belongs in the flavour or the channel, never in shared source, so catch it before it
# comes back.
sniffs="$(grep -rn --include=*.kt 'endsWith("\.beta")' \
  "$ROOT/core-hub" "$ROOT/feature-launcher" "$ROOT/miniapp-kit" "$ROOT/apps" \
  "$ROOT/app/src/main" 2>/dev/null || true)"
if [ -n "$sniffs" ]; then
  echo "ERROR  shared code sniffs the beta package name"
  printf '       %s\n' "$sniffs"
  failures=$((failures + 1))
fi

if [ "$failures" -eq 0 ]; then
  echo "clean  $(basename "$APK")"
else
  echo "$failures forbidden symbol(s) in the stable build"
fi
exit "$failures"
