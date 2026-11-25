#!/usr/bin/env bash
# Host ADB Hardware & Environment Toggle E2E Driver
# (Location, Bluetooth, Dark/Night Mode, Airplane Mode) with automatic state & permission restoration.
# Covers: T2-F01-03, T2-F11-02, T2-F12-02, T3-PW-05, T3-PW-08, T3-PW-10, T3-PW-28, T4-RW-05

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/adb_common.sh
source "$SCRIPT_DIR/lib/adb_common.sh"

HOOK_CLASS="com.yilai.stuff.e2e.cross.HardwareEnvHooks"
TEST_FILTER="all"
SERIAL_ARG=""
CHECK_DEVICE_ONLY=0

usage() {
    cat <<'EOF'
Usage: e2e_hardware_env_toggles.sh [options]

Options:
  --serial <id>         Target ADB device serial
  --dry-run             Print commands without mutating device state
  --check-device        Read-only check of Location, Bluetooth, Night Mode, Airplane Mode
  --smoke-only          Verify host hardware toggles + app stability; skip instrumentation cases if absent
  --tier <1|2|3|4|all>  Run specs matching tier
  --test <ids>          Comma-separated test IDs
  --log-dir <dir>       Output directory
  --snapshot-file <f>   Override snapshot file path
  -h, --help            Show help
EOF
}

parse_args() {
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --serial)
                require_arg_val "--serial" "$#" "${2:-}"
                SERIAL_ARG="$2"
                shift 2
                ;;
            --dry-run) E2E_DRY_RUN=1; shift ;;
            --check-device) CHECK_DEVICE_ONLY=1; shift ;;
            --smoke-only) E2E_SMOKE_ONLY=1; shift ;;
            --tier)
                require_arg_val "--tier" "$#" "${2:-}"
                E2E_TIER_FILTER="$2"
                shift 2
                ;;
            --test)
                require_arg_val "--test" "$#" "${2:-}"
                TEST_FILTER="$2"
                shift 2
                ;;
            --log-dir)
                require_arg_val "--log-dir" "$#" "${2:-}"
                E2E_LOG_DIR="$2"
                E2E_RESULTS_FILE="$E2E_LOG_DIR/results.tsv"
                E2E_SNAPSHOT_FILE="$E2E_LOG_DIR/device_state.snapshot"
                shift 2
                ;;
            --snapshot-file)
                require_arg_val "--snapshot-file" "$#" "${2:-}"
                E2E_SNAPSHOT_FILE="$2"
                shift 2
                ;;
            -h|--help) usage; exit 0 ;;
            *) log_err "Unknown argument: $1"; usage; exit 2 ;;
        esac
    done
    validate_tier_filter "$E2E_TIER_FILTER"
}

set_location_mode() {
    local mode="$1"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] settings put secure location_mode $mode"
        return 0
    fi
    adb_settings put secure location_mode "$mode" >/dev/null
    sleep 0.5
    local actual
    actual="$(read_location_mode)"
    assert_eq "$mode" "$actual" "location_mode set to $mode"
}

set_bluetooth_state() {
    local target="$1" # 0 or 1
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] svc bluetooth $([[ "$target" == "1" ]] && echo enable || echo disable)"
        return 0
    fi
    if [[ "$target" == "1" ]]; then
        adb_shell svc bluetooth enable >/dev/null
    else
        adb_shell svc bluetooth disable >/dev/null
    fi
    local i=0 actual=""
    while [[ "$i" -lt 8 ]]; do
        sleep 0.5
        actual="$(read_bluetooth_on)"
        [[ "$actual" == "$target" ]] && return 0
        i=$((i + 1))
    done
    assert_eq "$target" "$actual" "bluetooth_on set to $target"
}

set_uimode_night() {
    local mode="$1" # yes | no | auto
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] cmd uimode night $mode"
        return 0
    fi
    adb_shell cmd uimode night "$mode" >/dev/null
    sleep 0.5
    local actual
    actual="$(read_uimode_night)"
    assert_eq "$mode" "$actual" "uimode night set to $mode"
}

set_airplane_mode() {
    local target="$1" # 0 or 1
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] settings put global airplane_mode_on $target + AIRPLANE_MODE broadcast"
        return 0
    fi
    adb_settings put global airplane_mode_on "$target" >/dev/null
    local air_bool="false"
    [[ "$target" == "1" ]] && air_bool="true"
    adb_am broadcast -a android.intent.action.AIRPLANE_MODE --ez state "$air_bool" >/dev/null 2>&1 || true
    sleep 0.5
    local actual
    actual="$(read_airplane_mode)"
    assert_eq "$target" "$actual" "airplane_mode_on set to $target"
}

run_hw_smoke() {
    log_step "Running host-only hardware environment toggle & restore smoke"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "HW-SMOKE" "PASS" "[DRY-RUN] Verified location/BT/night/airplane toggle roundtrip"
        return 0
    fi

    set_location_mode "0" || { record_result "HW-SMOKE" "FAIL" "Failed to toggle location_mode=0"; return 1; }
    set_uimode_night "yes" || { record_result "HW-SMOKE" "FAIL" "Failed to toggle uimode night=yes"; return 1; }
    set_bluetooth_state "0" || { record_result "HW-SMOKE" "FAIL" "Failed to disable Bluetooth"; return 1; }
    set_airplane_mode "1" || { record_result "HW-SMOKE" "FAIL" "Failed to enable airplane mode"; return 1; }

    local start_out start_rc=0
    start_out="$(adb_am start -W -n "${E2E_APP_PKG}/.StuffLauncherActivity" 2>&1)" || start_rc=$?
    if [[ "$start_rc" -ne 0 ]] || printf '%s\n' "$start_out" | grep -Eqi 'Error type|Error:|Exception'; then
        restore_device_state "$E2E_SNAPSHOT_FILE" >/dev/null 2>&1 || true
        record_result "HW-SMOKE" "FAIL" "StuffLauncherActivity failed to launch under offline/dark/BT-off/loc-off: $start_out"
        return 1
    fi

    restore_device_state "$E2E_SNAPSHOT_FILE"
    record_result "HW-SMOKE" "PASS" "Toggled location/BT/night/airplane, launched app cleanly, and restored snapshot"
}

test_t2_f01_03() {
    local id="T2-F01-03"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Launch :app and open Settings, Notes, Car Suite, and Camera in Airplane Mode (offline)"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] Verified offline Airplane Mode launches across Settings, Notes, Car, Camera"
        return 0
    fi

    set_airplane_mode "1" || {
        restore_device_state "$E2E_SNAPSHOT_FILE" >/dev/null 2>&1 || true
        record_result "$id" "FAIL" "Failed to enable airplane mode for offline check"
        return 1
    }
    adb_shell svc wifi disable >/dev/null 2>&1 || true

    local pre_log="$E2E_LOG_DIR/t2_f01_03_pre_logcat.log"
    local post_log="$E2E_LOG_DIR/t2_f01_03_post_logcat.log"
    local slice_log="$E2E_LOG_DIR/t2_f01_03_slice_logcat.log"
    if ! adb_cmd logcat -d -v threadtime > "$pre_log" 2>&1; then
        restore_device_state "$E2E_SNAPSHOT_FILE" >/dev/null 2>&1 || true
        record_result "$id" "FAIL" "adb logcat -d failed before offline launches"
        return 1
    fi
    local start_line
    start_line=$(( $(wc -l < "$pre_log" | tr -d ' ') + 1 ))

    local comp out rc
    for comp in \
        "${E2E_APP_PKG}/.StuffLauncherActivity" \
        "${E2E_APP_PKG}/com.eli.launcher.StuffSettingsActivity" \
        "${E2E_APP_PKG}/com.eli.notes.MainActivity" \
        "${E2E_APP_PKG}/com.eli.che1.MainActivity" \
        "${E2E_APP_PKG}/com.eli.camera.MainActivity"; do
        rc=0
        out="$(adb_am start -W -n "$comp" 2>&1)" || rc=$?
        if [[ "$rc" -ne 0 ]] || printf '%s\n' "$out" | grep -Eqi 'Error type|Error:|Exception'; then
            restore_device_state "$E2E_SNAPSHOT_FILE" >/dev/null 2>&1 || true
            record_result "$id" "FAIL" "Offline launch failed for $comp (rc=$rc): $out"
            return 1
        fi
        sleep 0.5
    done

    if ! adb_cmd logcat -d -v threadtime > "$post_log" 2>&1; then
        restore_device_state "$E2E_SNAPSHOT_FILE" >/dev/null 2>&1 || true
        record_result "$id" "FAIL" "adb logcat -d failed after offline launches"
        return 1
    fi
    local total_lines
    total_lines="$(wc -l < "$post_log" | tr -d ' ')"
    if [[ "$total_lines" -ge "$start_line" ]]; then
        tail -n +"$start_line" "$post_log" > "$slice_log"
    else
        cp "$post_log" "$slice_log"
    fi

    local scan_rc=0
    "$SCRIPT_DIR/e2e_logcat_guard.sh" scan "$slice_log" >/dev/null 2>&1 || scan_rc=$?
    restore_device_state "$E2E_SNAPSHOT_FILE" >/dev/null 2>&1 || true

    if [[ "$scan_rc" -ne 0 ]]; then
        record_result "$id" "FAIL" "Unhandled crash/exception in logcat during offline Airplane Mode launches (see $slice_log)"
        return 1
    fi
    record_result "$id" "PASS" "Offline Airplane Mode launches across Launcher, Settings, Notes, Car, and Camera succeeded cleanly"
}

run_hw_paired_case() {
    local id="$1"
    local method="$2"
    local env_setup_fn="$3"
    local desc="$4"

    should_run_test "$id" "$TEST_FILTER" || return 0
    if [[ "$E2E_SMOKE_ONLY" == "1" ]] && ! is_instrumentation_installed; then
        record_result "$id" "SKIP" "androidTest APK ($E2E_TEST_PKG) not installed; smoke-only skip"
        return 0
    fi

    log_step "[$id] $desc"
    if ! "$env_setup_fn"; then
        restore_runtime_perms "${E2E_SNAPSHOT_FILE}.perms" >/dev/null 2>&1 || true
        restore_device_state "$E2E_SNAPSHOT_FILE" >/dev/null 2>&1 || true
        record_result "$id" "FAIL" "Failed to configure hardware/env preconditions for $id" "scripts/e2e+androidTest"
        return 1
    fi

    local hook_rc=0
    run_instrumentation_class "${HOOK_CLASS}#${method}" || hook_rc=$?

    restore_runtime_perms "${E2E_SNAPSHOT_FILE}.perms" >/dev/null 2>&1 || true
    restore_device_state "$E2E_SNAPSHOT_FILE" >/dev/null 2>&1 || true

    if [[ "$hook_rc" -ne 0 ]]; then
        record_result "$id" "FAIL" "$desc (hook=$method)" "scripts/e2e+androidTest"
        return 1
    fi
    record_result "$id" "PASS" "$desc" "scripts/e2e+androidTest"
}

env_t2_f11_02() { set_location_mode "0"; }
env_t2_f12_02() { set_bluetooth_state "0"; }
env_t3_pw_05() { set_uimode_night "yes"; }
env_t3_pw_08() { set_location_mode "0"; }
env_t3_pw_10() {
    set_bluetooth_state "0"
    if [[ "$E2E_DRY_RUN" != "1" ]]; then
        adb_pm revoke "$E2E_APP_PKG" android.permission.BLUETOOTH_SCAN >/dev/null 2>&1 || true
        adb_pm revoke "$E2E_APP_PKG" android.permission.BLUETOOTH_CONNECT >/dev/null 2>&1 || true
    fi
}
env_t3_pw_28() {
    set_airplane_mode "1"
    set_uimode_night "yes"
}
env_t4_rw_05() { set_airplane_mode "1"; }

main() {
    parse_args "$@"
    ensure_log_dir
    select_adb_device "$SERIAL_ARG"

    if [[ "$CHECK_DEVICE_ONLY" == "1" ]]; then
        log_step "Read-only Hardware & Environment State Check"
        if [[ "$E2E_DRY_RUN" != "1" ]]; then
            log_info "airplane_mode_on = $(read_airplane_mode)"
            log_info "bluetooth_on     = $(read_bluetooth_on)"
            log_info "location_mode    = $(read_location_mode)"
            log_info "uimode night     = $(read_uimode_night)"
        fi
        exit 0
    fi

    snapshot_device_state "$E2E_SNAPSHOT_FILE"
    snapshot_runtime_perms "${E2E_SNAPSHOT_FILE}.perms"
    register_restore_trap "$E2E_SNAPSHOT_FILE" "${E2E_SNAPSHOT_FILE}.perms"

    if [[ "$E2E_SMOKE_ONLY" == "1" ]] && ! is_instrumentation_installed; then
        run_hw_smoke || true
    fi

    test_t2_f01_03 || true

    run_hw_paired_case "T2-F11-02" "t2_f11_02_parkingLocationOffManualFallback" "env_t2_f11_02" \
        "Location OFF (location_mode=0): Parking GPS shows friendly error & manual save works" || true

    run_hw_paired_case "T2-F12-02" "t2_f12_02_obdBluetoothOffWithSimulatedMode" "env_t2_f12_02" \
        "Bluetooth OFF: OBD Scan prompts safely while Simulated ELM327 continues working" || true

    run_hw_paired_case "T3-PW-05" "t3_pw_05_darkAndLightThemeAcrossMiniApps" "env_t3_pw_05" \
        "Dark/Light uimode across Camera, Che1, SMS, and Notes renders cleanly" || true

    run_hw_paired_case "T3-PW-08" "t3_pw_08_parkingGpsOffManualSyncsToCarScreen" "env_t3_pw_08" \
        "Location OFF manual parking note syncs to MyCarAppScreen without GPS crash" || true

    run_hw_paired_case "T3-PW-10" "t3_pw_10_obdBtOffErrorDoesNotCorruptTrips" "env_t3_pw_10" \
        "BT off + BT perms denied on OBD tab does not block or corrupt Trips & EV persistence" || true

    run_hw_paired_case "T3-PW-28" "t3_pw_28_offlineDarkModeFourMiniAppSmoke" "env_t3_pw_28" \
        "Airplane Mode + Dark Theme smoke flow across Camera, Che1, SMS, and Notes" || true

    run_hw_paired_case "T4-RW-05" "t4_rw_05_offlineNotesChecklistAndMdExport" "env_t4_rw_05" \
        "Offline Airplane Mode Notes checklist creation, search, persistence, and .md export" || true

    print_suite_summary "Hardware & Environment Toggles Suite"
}

main "$@"
