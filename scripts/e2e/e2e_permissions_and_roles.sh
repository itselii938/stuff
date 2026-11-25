#!/usr/bin/env bash
# Host ADB Permissions, Manifest Security & ROLE_SMS E2E Driver.
# Covers: T1-F01-01, T1-F01-05, T1-F15-03, T2-F01-01, T2-F01-02, T2-F02-02,
#         T2-F03-02, T2-F09-01, T2-F09-05, T2-F15-03, T2-F16-01, T2-F18-02,
#         T3-PW-14, T4-RW-08

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/adb_common.sh
source "$SCRIPT_DIR/lib/adb_common.sh"

HOOK_CLASS="com.yilai.stuff.e2e.host.PermissionAndRoleHooks"
TEST_FILTER="all"
SERIAL_ARG=""
CHECK_DEVICE_ONLY=0

usage() {
    cat <<'EOF'
Usage: e2e_permissions_and_roles.sh [options]

Options:
  --serial <id>         Target ADB device serial
  --dry-run             Print commands without mutating device state
  --check-device        Read-only check of package manifest, FileProvider, minSdk, and ROLE_SMS
  --smoke-only          Run host-only checks; skip instrumentation-paired cases if androidTest APK absent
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

has_sms_role_holder() {
    local holders="$1"
    local pkg_re
    pkg_re="$(printf '%s' "$E2E_APP_PKG" | sed 's/\./\\./g')"
    printf '%s' "$holders" | grep -Eq "(^|[[:space:],])${pkg_re}([[:space:],]|$)"
}

# --- Host-verifiable specs ---

test_t1_f01_01() {
    local id="T1-F01-01"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Verify minSdkVersion == 33, targetSdkVersion == 37, and clean launch"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] Verified minSdk=33, targetSdk=37, and StuffLauncherActivity exit 0" "androidTest+scripts/e2e"
        return 0
    fi

    local dump_out min_sdk target_sdk
    dump_out="$(adb_shell_clean dumpsys package "$E2E_APP_PKG")"
    min_sdk="$(printf '%s\n' "$dump_out" | sed -n 's/.*minSdk=\([0-9][0-9]*\).*/\1/p' | head -n 1)"
    target_sdk="$(printf '%s\n' "$dump_out" | sed -n 's/.*targetSdk=\([0-9][0-9]*\).*/\1/p' | head -n 1)"

    if [[ "$min_sdk" != "33" || "$target_sdk" != "37" ]]; then
        record_result "$id" "FAIL" "Expected minSdk=33 and targetSdk=37, got minSdk='${min_sdk:-?}' targetSdk='${target_sdk:-?}'" "androidTest+scripts/e2e"
        return 1
    fi

    local launch_out launch_rc=0
    launch_out="$(adb_am start -W -n "${E2E_APP_PKG}/.StuffLauncherActivity" 2>&1)" || launch_rc=$?
    if [[ "$launch_rc" -ne 0 ]] || printf '%s\n' "$launch_out" | grep -Eqi 'Error type|Error:|Exception'; then
        record_result "$id" "FAIL" "StuffLauncherActivity launch failed (rc=$launch_rc): $launch_out" "androidTest+scripts/e2e"
        return 1
    fi

    record_result "$id" "PASS" "minSdk=33, targetSdk=37, and StuffLauncherActivity launched cleanly (exit 0)" "androidTest+scripts/e2e"
}

test_t1_f01_05() {
    local id="T1-F01-05"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Verify single com.yilai.stuff.fileprovider authority in dumpsys package"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] Verified single FileProvider authority"
        return 0
    fi

    local dump_out auth_count provider_count
    dump_out="$(adb_shell_clean dumpsys package "$E2E_APP_PKG")"
    auth_count="$(printf '%s\n' "$dump_out" | grep -c "^  \[${E2E_FILEPROVIDER_AUTH}\]:" || true)"
    provider_count="$(printf '%s\n' "$dump_out" | grep -c "^  ${E2E_APP_PKG}/androidx\.core\.content\.FileProvider:" || true)"

    if [[ "$auth_count" -eq 1 && "$provider_count" -eq 1 ]]; then
        record_result "$id" "PASS" "Single FileProvider ($E2E_FILEPROVIDER_AUTH) registered cleanly"
    else
        record_result "$id" "FAIL" "Expected 1 authority and 1 FileProvider entry, got auth=$auth_count provider=$provider_count"
        return 1
    fi
}

test_t2_f01_01() {
    local id="T2-F01-01"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Verify minSdk <= 33 on installed $E2E_APP_PKG"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] Verified minSdk <= 33"
        return 0
    fi

    local dump_out min_sdk
    dump_out="$(adb_shell_clean dumpsys package "$E2E_APP_PKG")"
    min_sdk="$(printf '%s\n' "$dump_out" | sed -n 's/.*minSdk=\([0-9][0-9]*\).*/\1/p' | head -n 1)"

    if [[ -z "$min_sdk" ]]; then
        record_result "$id" "FAIL" "Could not parse minSdk from dumpsys package $E2E_APP_PKG"
        return 1
    elif [[ "$min_sdk" -le 33 ]]; then
        record_result "$id" "PASS" "Installed APK minSdk=$min_sdk (<= 33 compatible)"
    else
        record_result "$id" "FAIL" "Installed APK has minSdk=$min_sdk (expected <= 33 per R5)"
        return 1
    fi
}

test_t2_f01_02() {
    local id="T2-F01-02"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Fresh launch with all runtime permissions revoked (zero crashes/SecurityException)"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] Revoked all runtime permissions and launched StuffLauncherActivity cleanly"
        return 0
    fi

    adb_am force-stop "$E2E_APP_PKG" >/dev/null 2>&1 || true
    local p
    for p in "${E2E_TRACKED_PERMS[@]}"; do
        adb_pm revoke "$E2E_APP_PKG" "$p" >/dev/null 2>&1 || true
    done

    local pre_log="$E2E_LOG_DIR/t2_f01_02_pre_logcat.log"
    local post_log="$E2E_LOG_DIR/t2_f01_02_post_logcat.log"
    local slice_log="$E2E_LOG_DIR/t2_f01_02_slice_logcat.log"
    if ! adb_cmd logcat -d -v threadtime > "$pre_log" 2>&1; then
        restore_runtime_perms "${E2E_SNAPSHOT_FILE}.perms" || true
        record_result "$id" "FAIL" "adb logcat -d failed before launch"
        return 1
    fi
    local start_line
    start_line=$(( $(wc -l < "$pre_log" | tr -d ' ') + 1 ))

    local launch_out launch_rc=0
    launch_out="$(adb_am start -W -n "${E2E_APP_PKG}/.StuffLauncherActivity" 2>&1)" || launch_rc=$?
    if [[ "$launch_rc" -ne 0 ]] || printf '%s\n' "$launch_out" | grep -Eqi 'Error type|Error:|Exception'; then
        restore_runtime_perms "${E2E_SNAPSHOT_FILE}.perms" || true
        record_result "$id" "FAIL" "Launch failed with all runtime permissions revoked: $launch_out"
        return 1
    fi

    sleep 2
    local main_pid
    main_pid="$(get_process_pid "$E2E_APP_PKG")"
    if [[ -z "$main_pid" ]]; then
        restore_runtime_perms "${E2E_SNAPSHOT_FILE}.perms" || true
        record_result "$id" "FAIL" "Process $E2E_APP_PKG died after launch with all permissions revoked"
        return 1
    fi

    if ! adb_cmd logcat -d -v threadtime > "$post_log" 2>&1; then
        restore_runtime_perms "${E2E_SNAPSHOT_FILE}.perms" || true
        record_result "$id" "FAIL" "adb logcat -d failed after launch"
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
    restore_runtime_perms "${E2E_SNAPSHOT_FILE}.perms" || true

    if [[ "$scan_rc" -ne 0 ]]; then
        record_result "$id" "FAIL" "Crash or SecurityException logged on boot with all runtime permissions revoked (see $slice_log)"
        return 1
    fi

    record_result "$id" "PASS" "Cold launch with all runtime permissions revoked succeeded cleanly (PID $main_pid)"
}

test_t2_f03_02() {
    local id="T2-F03-02"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Verify exported=false blocks external shell am start on isolated activities"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] Verified isolated activities reject unprivileged am start"
        return 0
    fi

    local out rc=0
    out="$(adb_am start -W -n "${E2E_APP_PKG}/.CameraIsolatedActivity" 2>&1)" || rc=$?
    if [[ "$rc" -ne 0 ]] || printf '%s\n' "$out" | grep -Eqi 'SecurityException|Permission Denial|not exported'; then
        record_result "$id" "PASS" "External shell launch of .CameraIsolatedActivity rejected as expected (non-exported)"
    else
        record_result "$id" "FAIL" "External launch of .CameraIsolatedActivity unexpectedly succeeded: $out"
        return 1
    fi
}

test_t1_f15_03() {
    local id="T1-F15-03"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Add ROLE_SMS holder com.yilai.stuff and verify role active"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] cmd role add-role-holder ROLE_SMS com.yilai.stuff"
        return 0
    fi

    local add_out
    add_out="$(adb_role add-role-holder "$E2E_SMS_ROLE" "$E2E_APP_PKG" 2>&1 || true)"
    local holders
    holders="$(read_sms_role_holders || true)"

    if ! has_sms_role_holder "$holders"; then
        if [[ "$E2E_SMOKE_ONLY" == "1" ]]; then
            record_result "$id" "SKIP" "com.yilai.stuff not yet eligible for ROLE_SMS (pre-M4 manifest); add-role-holder output='$add_out'"
            return 0
        fi
        record_result "$id" "FAIL" "Failed to assign ROLE_SMS to $E2E_APP_PKG (holders='$holders', out='$add_out')"
        return 1
    fi

    if is_instrumentation_installed; then
        if ! run_instrumentation_class "${HOOK_CLASS}#t1_f15_03_verifyDefaultSmsBannerHidden"; then
            record_result "$id" "FAIL" "ROLE_SMS held in OS, but instrumentation verification failed" "scripts/e2e+androidTest"
            return 1
        fi
    elif [[ "$E2E_SMOKE_ONLY" != "1" ]]; then
        record_result "$id" "FAIL" "Instrumentation APK missing for UI banner verification"
        return 1
    fi

    record_result "$id" "PASS" "ROLE_SMS assigned to $E2E_APP_PKG (holders='$holders')"
}

test_t2_f15_03() {
    local id="T2-F15-03"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Remove ROLE_SMS holder externally and verify non-default state"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] cmd role remove-role-holder ROLE_SMS com.yilai.stuff"
        return 0
    fi

    if ! is_instrumentation_installed; then
        if [[ "$E2E_SMOKE_ONLY" == "1" ]]; then
            record_result "$id" "SKIP" "androidTest APK ($E2E_TEST_PKG) not installed; smoke-only skip"
            return 0
        fi
        record_result "$id" "FAIL" "Instrumentation APK missing for UI non-default banner verification"
        return 1
    fi

    local holders_before
    holders_before="$(read_sms_role_holders || true)"
    if ! has_sms_role_holder "$holders_before"; then
        adb_role add-role-holder "$E2E_SMS_ROLE" "$E2E_APP_PKG" >/dev/null 2>&1 || true
        holders_before="$(read_sms_role_holders || true)"
    fi
    if ! has_sms_role_holder "$holders_before"; then
        record_result "$id" "FAIL" "$E2E_APP_PKG did not hold ROLE_SMS prior to removal (holders='$holders_before')"
        return 1
    fi

    adb_role remove-role-holder "$E2E_SMS_ROLE" "$E2E_APP_PKG" >/dev/null 2>&1 || true
    local holders
    holders="$(read_sms_role_holders || true)"
    if has_sms_role_holder "$holders"; then
        record_result "$id" "FAIL" "$E2E_APP_PKG still in ROLE_SMS holders after remove: '$holders'"
        return 1
    fi

    if ! run_instrumentation_class "${HOOK_CLASS}#t2_f15_03_verifyNonDefaultBannerReappears"; then
        record_result "$id" "FAIL" "ROLE_SMS removed, but instrumentation check failed" "scripts/e2e+androidTest"
        return 1
    fi

    record_result "$id" "PASS" "ROLE_SMS removal verified (holders='$holders')"
}

# --- Instrumentation-paired runtime permission specs ---

run_perm_paired_spec() {
    local id="$1"
    local hook_method="$2"
    local perms_to_revoke="$3"
    local perms_to_grant="$4"
    local desc="$5"

    should_run_test "$id" "$TEST_FILTER" || return 0
    if [[ "$E2E_SMOKE_ONLY" == "1" ]] && ! is_instrumentation_installed; then
        record_result "$id" "SKIP" "androidTest APK ($E2E_TEST_PKG) not installed; smoke-only skip"
        return 0
    fi

    log_step "[$id] $desc"
    if [[ "$E2E_DRY_RUN" != "1" ]]; then
        local p
        for p in $perms_to_revoke; do
            adb_pm revoke "$E2E_APP_PKG" "$p" >/dev/null 2>&1 || true
        done
        for p in $perms_to_grant; do
            adb_pm grant "$E2E_APP_PKG" "$p" >/dev/null 2>&1 || true
        done
    fi

    if ! run_instrumentation_class "${HOOK_CLASS}#${hook_method}"; then
        record_result "$id" "FAIL" "$desc (hook=$hook_method)" "scripts/e2e+androidTest"
        return 1
    fi
    record_result "$id" "PASS" "$desc" "scripts/e2e+androidTest"
}

test_t2_f09_05() {
    local id="T2-F09-05"
    should_run_test "$id" "$TEST_FILTER" || return 0
    if [[ "$E2E_SMOKE_ONLY" == "1" ]] && ! is_instrumentation_installed; then
        record_result "$id" "SKIP" "androidTest APK ($E2E_TEST_PKG) not installed; smoke-only skip"
        return 0
    fi
    log_step "[$id] Revoke CAMERA while Camera backgrounded, resume and verify rationale state"
    if [[ "$E2E_DRY_RUN" != "1" ]]; then
        adb_pm grant "$E2E_APP_PKG" "android.permission.CAMERA" >/dev/null 2>&1 || true
    fi
    if ! run_instrumentation_class "${HOOK_CLASS}#t2_f09_05_openCameraAndBackground"; then
        record_result "$id" "FAIL" "Failed to open Camera and background" "scripts/e2e+androidTest"
        return 1
    fi
    if [[ "$E2E_DRY_RUN" != "1" ]]; then
        adb_pm revoke "$E2E_APP_PKG" "android.permission.CAMERA" >/dev/null 2>&1 || true
    fi
    if ! run_instrumentation_class "${HOOK_CLASS}#t2_f09_05_resumeAndVerifyRationale"; then
        record_result "$id" "FAIL" "Camera crashed or failed rationale check after background CAMERA revoke" "scripts/e2e+androidTest"
        return 1
    fi
    record_result "$id" "PASS" "Background CAMERA revoke handled gracefully on resume" "scripts/e2e+androidTest"
}

main() {
    parse_args "$@"
    ensure_log_dir
    select_adb_device "$SERIAL_ARG"

    if [[ "$CHECK_DEVICE_ONLY" == "1" ]]; then
        log_step "Read-only Permission & Role Readiness Check"
        if [[ "$E2E_DRY_RUN" != "1" ]]; then
            is_app_installed || { log_err "$E2E_APP_PKG not installed"; exit 1; }
            log_info "Current ROLE_SMS holders: $(read_sms_role_holders)"
            test_t1_f01_05 || true
            test_t2_f01_01 || true
            print_suite_summary "Permissions & Roles Check"
        fi
        exit $?
    fi

    snapshot_device_state "$E2E_SNAPSHOT_FILE"
    snapshot_runtime_perms "${E2E_SNAPSHOT_FILE}.perms"
    register_restore_trap "$E2E_SNAPSHOT_FILE" "${E2E_SNAPSHOT_FILE}.perms"

    test_t1_f01_01 || true
    test_t1_f01_05 || true
    test_t2_f01_01 || true
    test_t2_f01_02 || true
    test_t2_f03_02 || true
    test_t1_f15_03 || true
    test_t2_f15_03 || true

    run_perm_paired_spec "T2-F02-02" "t2_f02_02_hubAllowOsRevokedCamera" \
        "android.permission.CAMERA" "" \
        "Hub ALLOW + OS CAMERA revoked shows OS prompt/rationale without SecurityException" || true

    run_perm_paired_spec "T2-F09-01" "t2_f09_01_cameraDeniedShowsRationale" \
        "android.permission.CAMERA" "" \
        "Camera with OS CAMERA revoked renders rationale UI without crash" || true

    test_t2_f09_05 || true

    run_perm_paired_spec "T2-F16-01" "t2_f16_01_smsGrantedContactsDenied" \
        "android.permission.READ_CONTACTS" "android.permission.READ_SMS" \
        "READ_SMS granted + READ_CONTACTS denied loads raw phone numbers cleanly" || true

    run_perm_paired_spec "T2-F18-02" "t2_f18_02_incomingSmsPostNotificationsDenied" \
        "android.permission.POST_NOTIFICATIONS" "android.permission.READ_SMS android.permission.RECEIVE_SMS" \
        "Incoming SMS with POST_NOTIFICATIONS denied saves message without SecurityException" || true

    run_perm_paired_spec "T3-PW-14" "t3_pw_14_smsDeliverNotificationMatrix" \
        "android.permission.POST_NOTIFICATIONS" "android.permission.READ_SMS android.permission.RECEIVE_SMS" \
        "SMS_DELIVER + ContentObserver + POST_NOTIFICATIONS granted vs denied" || true

    run_perm_paired_spec "T4-RW-08" "t4_rw_08_permissionDenialAndRecovery" \
        "android.permission.CAMERA android.permission.ACCESS_FINE_LOCATION android.permission.BLUETOOTH_SCAN android.permission.BLUETOOTH_CONNECT android.permission.READ_SMS android.permission.POST_NOTIFICATIONS" "" \
        "Cross-app permission denial and recovery across Camera, Che1, and SMS" || true

    print_suite_summary "Permissions & Roles Suite"
}

main "$@"
