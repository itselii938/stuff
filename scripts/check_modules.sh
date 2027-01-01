#!/usr/bin/env bash
# Compile every module's Kotlin on a memory-tight machine.
#
# A full `:app:assembleBetaDebug` does not fit in 4 GB: it thrashes around task 124 of ~400 and can
# starve the box. There is no swap and none can be enabled (the container lacks CAP_SYS_ADMIN), so
# 4 GB is a hard ceiling.
#
# What works is compiling the Kotlin of every module, but not in one Gradle run either: a single run
# accumulates metaspace and Kotlin/KSP caches across 39 modules and ends up pinned at 99% of RAM
# (measured 2026-12-26, stalled at 30 of 39). So modules are compiled in batches, one fresh JVM per
# batch, which bounds the ceiling. About 6-8 min per batch of 10, 30 min for everything.
#
# Usage:
#   scripts/check_modules.sh              # every module, batches of 10
#   scripts/check_modules.sh maps music   # only modules whose name contains one of the arguments
#   BATCH=13 scripts/check_modules.sh     # bigger batches, riskier on 4 GB
#
# Failures are attributed by Gradle itself: `> Task :app-maps:compileDebugKotlin FAILED`.

set -uo pipefail

cd "$(dirname "$0")/.." || exit 1

export JAVA_HOME="${JAVA_HOME:-$HOME/sdk/jdk21}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/sdk/android-sdk}"
export PATH="$JAVA_HOME/bin:$PATH"

BATCH="${BATCH:-10}"
# Logs go under $HOME, not $TMPDIR: /tmp lives on the small overlay filesystem that a sandbox
# recycle throws away, and these logs are what you need after a run that went wrong.
LOG_DIR="${LOG_DIR:-$HOME/stuff-build-logs}"
mkdir -p "$LOG_DIR"

mapfile -t ALL < <(grep -oE 'include\("(:[a-z0-9-]+)"\)' settings.gradle.kts | sed -E 's/include\("(:[a-z0-9-]+)"\)/\1/' | sort)

if [ "$#" -gt 0 ]; then
  wanted=()
  for m in "${ALL[@]}"; do
    for want in "$@"; do
      case "$m" in *"$want"*) wanted+=("$m"); break;; esac
    done
  done
  ALL=("${wanted[@]}")
fi

# Gradle path -> source directory:
#   :app -> app/ | :app-maps -> apps/maps/ | :core-hub, :minios, :miniapp-kit, :channel-beta -> same name
TASKS=()
for m in "${ALL[@]}"; do
  name="${m#:}"
  case "$name" in
    app)   dir="app" ;;
    app-*) dir="apps/${name#app-}" ;;
    *)     dir="$name" ;;
  esac
  [ -d "$dir/src" ] || { printf 'skip   %s (no %s/src)\n' "$m" "$dir"; continue; }

  # Task names differ by plugin: plain Kotlin/JVM modules (:app-towerdefense-core) expose
  # compileKotlin, Android modules expose compileDebugKotlin, and Android modules with product
  # flavours (:app) only have compile<Flavour>DebugKotlin, so those get the beta flavour.
  build_file="$dir/build.gradle.kts"
  if ! grep -qs 'libs.plugins.android' "$build_file"; then
    TASKS+=("${m}:compileKotlin")
  elif grep -qs 'productFlavors' "$build_file"; then
    TASKS+=("${m}:compileBetaDebugKotlin")
  else
    TASKS+=("${m}:compileDebugKotlin")
  fi
done

total=${#TASKS[@]}
printf 'modules: %d, batch size: %d\n' "$total" "$BATCH"

failed_all=()
for ((i = 0; i < total; i += BATCH)); do
  chunk=("${TASKS[@]:i:BATCH}")
  n=$((i / BATCH + 1))

  # Do not start a batch while the box is still holding the previous JVM.
  for _ in $(seq 1 60); do
    avail=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
    [ "$avail" -gt 900 ] && break
    sleep 5
  done

  printf '\n=== batch %d: %s ===\n' "$n" "${chunk[*]}"
  log="$LOG_DIR/batch-$n.log"
  ./gradlew "${chunk[@]}" \
    --console=plain \
    --no-daemon \
    --max-workers=1 \
    --continue \
    -Dorg.gradle.jvmargs=-Xmx1800m\ -XX:MaxMetaspaceSize=640m \
    -Dkotlin.compiler.execution.strategy=in-process 2>&1 | tee "$log" | grep -E '^> Task .*FAILED|^e: |^BUILD'

  mapfile -t batch_failed < <(grep -oE '^> Task (:[a-z0-9-]+).* FAILED' "$log" | sed -E 's/^> Task (:[a-z0-9-]+).*/\1/')
  if [ "${#batch_failed[@]}" -eq 0 ]; then
    printf 'batch %d: clean\n' "$n"
  else
    printf 'batch %d: failed %s\n' "$n" "${batch_failed[*]}"
    failed_all+=("${batch_failed[@]}")
  fi
done

echo
if [ "${#failed_all[@]}" -eq 0 ]; then
  echo "all $total module compiles clean"
  exit 0
fi
echo "failed modules: ${failed_all[*]}"
echo "logs: $LOG_DIR/batch-*.log"
exit 1