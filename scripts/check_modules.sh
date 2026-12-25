#!/usr/bin/env bash
# Compile every module's Kotlin on a memory-tight machine.
#
# A full `:app:assembleBetaDebug` does not fit in 4 GB: it thrashes around task 124 of ~400 and can
# starve the box (there is no swap and none can be enabled, the container lacks CAP_SYS_ADMIN).
# Compiling the Kotlin of all modules in one serial Gradle run keeps the heap near 2 GB while still
# proving that every module's source compiles. Roughly 12-18 min for all 39 modules.
#
# One invocation, not one per module: a per-module `--no-daemon` run costs 4-5 min of startup and
# configuration, so 39 of them would be 3 hours. Failures are still attributed, Gradle prints
# `> Task :app-maps:compileDebugKotlin FAILED`.
#
# Usage:
#   scripts/check_modules.sh              # every Gradle module with source
#   scripts/check_modules.sh maps music   # only modules whose name contains one of the arguments

set -uo pipefail

cd "$(dirname "$0")/.." || exit 1

export JAVA_HOME="${JAVA_HOME:-$HOME/sdk/jdk21}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/sdk/android-sdk}"
export PATH="$JAVA_HOME/bin:$PATH"

LOG_DIR="${TMPDIR:-/tmp}/stuff-modules"
mkdir -p "$LOG_DIR"
LOG="$LOG_DIR/compile-all.log"

mapfile -t MODULES < <(grep -oE 'include\("(:[a-z0-9-]+)"\)' settings.gradle.kts | sed -E 's/include\("(:[a-z0-9-]+)"\)/\1/' | sort)

if [ "$#" -gt 0 ]; then
  filtered=()
  for m in "${MODULES[@]}"; do
    for want in "$@"; do
      case "$m" in *"$want"*) filtered+=("$m");; esac
    done
  done
  MODULES=("${filtered[@]}")
fi

# Gradle path -> source directory:
#   :app -> app/ | :app-maps -> apps/maps/ | :core-hub, :minios, :miniapp-kit, :channel-beta -> same name
TASKS=()
for m in "${MODULES[@]}"; do
  name="${m#:}"
  case "$name" in
    app)   dir="app" ;;
    app-*) dir="apps/${name#app-}" ;;
    *)     dir="$name" ;;
  esac
  if [ -d "$dir/src" ]; then
    TASKS+=("${m}:compileDebugKotlin")
  else
    printf 'skip   %s (no %s/src)\n' "$m" "$dir"
  fi
done

printf 'modules: %d\n' "${#TASKS[@]}"
time ./gradlew "${TASKS[@]}" \
  --console=plain \
  --no-daemon \
  --max-workers=1 \
  --continue \
  -Dorg.gradle.jvmargs=-Xmx2000m\ -XX:MaxMetaspaceSize=768m \
  -Dkotlin.compiler.execution.strategy=in-process 2>&1 | tee "$LOG"

status=${PIPESTATUS[0]}
echo
echo "--- failures ---"
grep -E '^> Task .* FAILED|^e: ' "$LOG" | head -40 || echo none
echo "log: $LOG"
exit "$status"