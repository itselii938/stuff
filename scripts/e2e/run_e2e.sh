#!/usr/bin/env bash
# Unified CLI entrypoint for Stuff (com.yilai.stuff) Host ADB & Instrumentation E2E Harness.
#
# Modes:
#   --preflight             Read-only device, manifest, FileProvider & env readiness check
#   --adb-only              Run Host ADB orchestration scripts (wrapped in logcat guard)
#   --instrumentation-only  Run on-device AndroidJUnitRunner E2E suite (wrapped in logcat guard)
#   --all                   Run preflight + Host ADB + Instrumentation suite + restore + summary
#   --restore               Restore Galaxy A16 state from a saved snapshot file

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/adb_common.sh
source "$SCRIPT_DIR/lib/adb_common.sh"

MODE=""
SUITE="all"
TIER="all"
SERIAL_ARG=""
CUSTOM_LOG_DIR=""
CUSTOM_SNAPSHOT=""
STRICT_PREFLIGHT=0

usage() {
    cat <<'EOF'
Usage: run_e2e.sh <mode> [options]

Modes (pick one):
  --preflight                 Read-only device, package, FileProvider & snapshot readiness check
  --adb-only                  Execute Host ADB orchestration scripts wrapped in logcat guard
  --instrumentation-only      Execute com.yilai.stuff.e2e androidTest suite wrapped in logcat guard
  --all                       Execute preflight + Host ADB + Instrumentation suite + restore
  --restore                   Restore device state from --snapshot-file (or latest snapshot)

Options:
  --tier <1|2|3|4|all>        Filter by test tier (default: all)
  --suite <host|camera|car|sms|notes|cross|all>
                              Filter suite scope (default: all)
  --serial <id>               Target ADB device serial (auto-detects single device if omitted)
  --log-dir <dir>             Directory for logs, snapshot, results.tsv, summary.txt, summary.json
  --snapshot-file <file>      Explicit device snapshot file path
  --smoke-only                Passed to Host ADB scripts (skips androidTest-paired checks if absent)
  --dry-run                   Print planned actions without mutating device state
  --strict-preflight          Fail --preflight if minSdk > 33 or androidTest APK is missing
  -h, --help                  Show this help message
EOF
}

parse_args() {
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --preflight) MODE="preflight"; shift ;;
            --adb-only) MODE="adb-only"; shift ;;
            --instrumentation-only) MODE="instrumentation-only"; shift ;;
            --all) MODE="all"; shift ;;
            --restore) MODE="restore"; shift ;;
            --tier)
                require_arg_val "--tier" "$#" "${2:-}"
                TIER="$2"
                shift 2
                ;;
            --suite)
                require_arg_val "--suite" "$#" "${2:-}"
                SUITE="$2"
                shift 2
                ;;
            --serial)
                require_arg_val "--serial" "$#" "${2:-}"
                SERIAL_ARG="$2"
                shift 2
                ;;
            --log-dir)
                require_arg_val "--log-dir" "$#" "${2:-}"
                CUSTOM_LOG_DIR="$2"
                shift 2
                ;;
            --snapshot-file)
                require_arg_val "--snapshot-file" "$#" "${2:-}"
                CUSTOM_SNAPSHOT="$2"
                shift 2
                ;;
            --smoke-only) E2E_SMOKE_ONLY=1; shift ;;
            --dry-run) E2E_DRY_RUN=1; shift ;;
            --strict-preflight) STRICT_PREFLIGHT=1; shift ;;
            -h|--help) usage; exit 0 ;;
            *) log_err "Unknown option: $1"; usage; exit 2 ;;
        esac
    done

    if [[ -z "$MODE" ]]; then
        log_err "A mode flag (--preflight, --adb-only, --instrumentation-only, --all, or --restore) is required."
        usage
        exit 2
    fi

    validate_tier_filter "$TIER"

    case "$SUITE" in
        host|camera|car|sms|notes|cross|all) ;;
        *) log_err "Invalid --suite '$SUITE' (expected host|camera|car|sms|notes|cross|all)"; exit 2 ;;
    esac
}

init_run_paths() {
    local ts
    ts="$(date -u +"%Y%m%dT%H%M%SZ")"
    if [[ -n "$CUSTOM_LOG_DIR" ]]; then
        E2E_LOG_DIR="$CUSTOM_LOG_DIR"
    else
        E2E_LOG_DIR="/tmp/stuff_e2e_${ts}"
    fi
    E2E_RESULTS_FILE="$E2E_LOG_DIR/results.tsv"
    if [[ -n "$CUSTOM_SNAPSHOT" ]]; then
        E2E_SNAPSHOT_FILE="$CUSTOM_SNAPSHOT"
    else
        E2E_SNAPSHOT_FILE="$E2E_LOG_DIR/master_device_state.snapshot"
    fi
    E2E_PERM_SNAPSHOT_FILE="${E2E_SNAPSHOT_FILE}.perms"
    E2E_TIER_FILTER="$TIER"
    export E2E_LOG_DIR E2E_RESULTS_FILE E2E_SNAPSHOT_FILE E2E_PERM_SNAPSHOT_FILE E2E_TIER_FILTER E2E_DRY_RUN E2E_SMOKE_ONLY
    ensure_log_dir
}

run_preflight() {
    log_step "Running read-only E2E preflight on target device ($ANDROID_SERIAL)"

    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "PREFLIGHT-ADB" "PASS" "[DRY-RUN] Device preflight checks skipped" "preflight"
        return 0
    fi

    local sdk model wm_size cur_user
    sdk="$(adb_shell_clean getprop ro.build.version.sdk)"
    model="$(adb_shell_clean getprop ro.product.model)"
    wm_size="$(adb_shell_clean wm size | head -n 1)"
    cur_user="$(adb_am get-current-user | head -n 1)"
    log_info "Device: serial=$ANDROID_SERIAL model='$model' sdk=$sdk current_user=$cur_user $wm_size"
    record_result "PREFLIGHT-DEVICE" "PASS" "Connected $model (SDK $sdk, user $cur_user)" "preflight"

    if ! is_app_installed; then
        record_result "PREFLIGHT-APP" "FAIL" "Package $E2E_APP_PKG is NOT installed for user $E2E_USER_ID" "preflight"
        return 1
    fi

    local dump_out version_code version_name min_sdk target_sdk fp_count
    dump_out="$(adb_shell_clean dumpsys package "$E2E_APP_PKG")"
    version_code="$(printf '%s\n' "$dump_out" | sed -n 's/.*versionCode=\([0-9][0-9]*\).*/\1/p' | head -n 1)"
    version_name="$(printf '%s\n' "$dump_out" | sed -n 's/.*versionName=\([^ ]*\).*/\1/p' | head -n 1)"
    min_sdk="$(printf '%s\n' "$dump_out" | sed -n 's/.*minSdk=\([0-9][0-9]*\).*/\1/p' | head -n 1)"
    target_sdk="$(printf '%s\n' "$dump_out" | sed -n 's/.*targetSdk=\([0-9][0-9]*\).*/\1/p' | head -n 1)"
    fp_count="$(printf '%s\n' "$dump_out" | grep -c "^  \[${E2E_FILEPROVIDER_AUTH}\]:" || true)"

    log_info "Package $E2E_APP_PKG: versionCode=${version_code:-?} versionName=${version_name:-?} minSdk=${min_sdk:-?} targetSdk=${target_sdk:-?}"
    record_result "PREFLIGHT-APP" "PASS" "$E2E_APP_PKG v${version_name:-?} (code ${version_code:-?}) installed" "preflight"

    if [[ "$fp_count" -eq 1 ]]; then
        record_result "PREFLIGHT-FP" "PASS" "Single FileProvider authority ($E2E_FILEPROVIDER_AUTH) verified" "preflight"
    else
        record_result "PREFLIGHT-FP" "FAIL" "Expected 1 $E2E_FILEPROVIDER_AUTH authority, found $fp_count" "preflight"
        return 1
    fi

    if [[ -n "$min_sdk" && "$min_sdk" -le 33 ]]; then
        record_result "PREFLIGHT-SDK" "PASS" "minSdk=$min_sdk (<= 33) targetSdk=${target_sdk:-?}" "preflight"
    else
        if [[ "$STRICT_PREFLIGHT" == "1" ]]; then
            record_result "PREFLIGHT-SDK" "FAIL" "minSdk=${min_sdk:-?} exceeds 33 (M1 pending)" "preflight"
            return 1
        fi
        log_warn "Installed $E2E_APP_PKG currently has minSdk=${min_sdk:-?} (R5 target is 33; expected before M1 install)"
        record_result "PREFLIGHT-SDK" "SKIP" "minSdk=${min_sdk:-?} (> 33 pre-M1; pass --strict-preflight to enforce)" "preflight"
    fi

    if is_instrumentation_installed; then
        record_result "PREFLIGHT-TESTAPK" "PASS" "Instrumentation $E2E_TEST_PKG/$E2E_TEST_RUNNER installed" "preflight"
    else
        if [[ "$STRICT_PREFLIGHT" == "1" ]]; then
            record_result "PREFLIGHT-TESTAPK" "FAIL" "Instrumentation $E2E_TEST_PKG not installed" "preflight"
            return 1
        fi
        log_warn "Instrumentation APK $E2E_TEST_PKG is not installed yet (expected before E2/androidTest install)"
        record_result "PREFLIGHT-TESTAPK" "SKIP" "$E2E_TEST_PKG not installed yet (pre-E2)" "preflight"
    fi

    # Read-only hardware/role environment capture (never modifies device)
    local sim_state
    sim_state="$(adb_shell_clean getprop gsm.sim.state | head -n 1)"
    snapshot_device_state "$E2E_SNAPSHOT_FILE"
    log_info "Read-only radio/SIM check: gsm.sim.state='$sim_state'"
    record_result "PREFLIGHT-ENV" "PASS" "Read-only environment snapshot captured cleanly ($E2E_SNAPSHOT_FILE)" "preflight"
    return 0
}

_run_adb_subscript() {
    local script_path="$1"
    local test_ids="$2"
    shift 2

    local pre_fails post_fails sub_rc=0 script_name
    script_name="$(basename "$script_path")"
    pre_fails="$(awk -F'\t' 'NR>1 && $2=="FAIL"{c++} END{print c+0}' "$E2E_RESULTS_FILE")"

    local args=("$@")
    if [[ -n "$test_ids" && "$test_ids" != "all" ]]; then
        args+=(--test "$test_ids")
    fi

    log_step "Executing $script_name (test=${test_ids:-all})"
    "$script_path" "${args[@]}" || sub_rc=$?

    post_fails="$(awk -F'\t' 'NR>1 && $2=="FAIL"{c++} END{print c+0}' "$E2E_RESULTS_FILE")"
    if [[ "$sub_rc" -ne 0 ]]; then
        if [[ "$post_fails" -le "$pre_fails" ]]; then
            record_result "SUITE-${script_name%.sh}" "FAIL" "${script_name} exited with code ${sub_rc}" "scripts/e2e"
        fi
        return 1
    fi
    return 0
}

run_adb_suite() {
    local common_args=()
    common_args+=(--serial "$ANDROID_SERIAL" --tier "$TIER" --log-dir "$E2E_LOG_DIR" --snapshot-file "$E2E_LOG_DIR/sub_device_state.snapshot")
    [[ "$E2E_DRY_RUN" == "1" ]] && common_args+=(--dry-run)
    [[ "$E2E_SMOKE_ONLY" == "1" ]] && common_args+=(--smoke-only)

    local overall_rc=0
    case "$SUITE" in
        all)
            _run_adb_subscript "$SCRIPT_DIR/e2e_process_kill_persistence.sh" "all" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_permissions_and_roles.sh" "all" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_sms_intents_and_receivers.sh" "all" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_hardware_env_toggles.sh" "all" "${common_args[@]}" || overall_rc=1
            ;;
        host)
            _run_adb_subscript "$SCRIPT_DIR/e2e_process_kill_persistence.sh" "T1-F03-03,T1-F04-03,T2-F03-01" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_permissions_and_roles.sh" "T1-F01-01,T1-F01-05,T2-F01-01,T2-F01-02,T2-F02-02,T2-F03-02" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_hardware_env_toggles.sh" "T2-F01-03" "${common_args[@]}" || overall_rc=1
            ;;
        camera)
            _run_adb_subscript "$SCRIPT_DIR/e2e_permissions_and_roles.sh" "T2-F09-01,T2-F09-05" "${common_args[@]}" || overall_rc=1
            ;;
        car)
            _run_adb_subscript "$SCRIPT_DIR/e2e_process_kill_persistence.sh" "T1-F10-01,T1-F10-02,T2-F10-01,T2-F10-02,T2-F10-05" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_hardware_env_toggles.sh" "T2-F11-02,T2-F12-02" "${common_args[@]}" || overall_rc=1
            ;;
        sms)
            _run_adb_subscript "$SCRIPT_DIR/e2e_permissions_and_roles.sh" "T1-F15-03,T2-F15-03,T2-F16-01,T2-F18-02" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_sms_intents_and_receivers.sh" "T1-F16-04,T1-F17-05,T2-F15-04,T2-F15-05,T2-F17-03,T2-F17-04" "${common_args[@]}" || overall_rc=1
            ;;
        notes)
            _run_adb_subscript "$SCRIPT_DIR/e2e_process_kill_persistence.sh" "T1-F19-05,T2-F22-03" "${common_args[@]}" || overall_rc=1
            ;;
        cross)
            _run_adb_subscript "$SCRIPT_DIR/e2e_process_kill_persistence.sh" "T3-PW-02,T3-PW-07,T3-PW-17,T3-PW-18,T3-PW-27,T4-RW-01,T4-RW-10" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_permissions_and_roles.sh" "T3-PW-14,T4-RW-08" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_sms_intents_and_receivers.sh" "T3-PW-11,T3-PW-15,T4-RW-03,T4-RW-04" "${common_args[@]}" || overall_rc=1
            _run_adb_subscript "$SCRIPT_DIR/e2e_hardware_env_toggles.sh" "T3-PW-05,T3-PW-08,T3-PW-10,T3-PW-28,T4-RW-05" "${common_args[@]}" || overall_rc=1
            ;;
    esac
    return "$overall_rc"
}

run_instrumentation_suite() {
    local target_pkg="com.yilai.stuff.e2e"
    if [[ "$SUITE" != "all" ]]; then
        target_pkg="com.yilai.stuff.e2e.${SUITE}"
    fi

    log_step "Running instrumentation package: $target_pkg (tier=$TIER)"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "INST-${SUITE}" "PASS" "[DRY-RUN] am instrument -w -r -e package $target_pkg" "androidTest"
        return 0
    fi

    if ! is_instrumentation_installed; then
        record_result "INST-${SUITE}" "FAIL" "Instrumentation $E2E_TEST_PKG/$E2E_TEST_RUNNER not installed" "androidTest"
        return 1
    fi

    local inst_log="$E2E_LOG_DIR/instrumentation_${SUITE}.log"
    local extra_args=()
    if [[ "$TIER" != "all" ]]; then
        extra_args+=(-e e2e_tier "$TIER")
    fi

    local rc=0
    adb_shell_clean am instrument -w -r -e package "$target_pkg" ${extra_args[@]+"${extra_args[@]}"} "${E2E_TEST_PKG}/${E2E_TEST_RUNNER}" > "$inst_log" 2>&1 || rc=$?
    if [[ "$rc" -ne 0 ]] || grep -Eq 'FAILURES!!!|Process crashed|INSTRUMENTATION_FAILED|Error type' "$inst_log"; then
        record_result "INST-${SUITE}" "FAIL" "Instrumentation failures in $target_pkg (see $inst_log)" "androidTest"
        return 1
    fi
    if ! grep -Eq 'OK \([0-9]+ test' "$inst_log"; then
        record_result "INST-${SUITE}" "FAIL" "Instrumentation did not report OK count (see $inst_log)" "androidTest"
        return 1
    fi

    local ok_summary
    ok_summary="$(grep -E 'OK \([0-9]+ test' "$inst_log" | tail -n 1)"
    record_result "INST-${SUITE}" "PASS" "$target_pkg: $ok_summary" "androidTest"
    return 0
}

write_reports() {
    local logcat_status="$1"
    local txt_report="$E2E_LOG_DIR/summary.txt"
    local json_report="$E2E_LOG_DIR/summary.json"

    local pass_n fail_n skip_n total_n
    pass_n="$(awk -F'\t' 'NR>1 && $2=="PASS"{c++} END{print c+0}' "$E2E_RESULTS_FILE")"
    fail_n="$(awk -F'\t' 'NR>1 && $2=="FAIL"{c++} END{print c+0}' "$E2E_RESULTS_FILE")"
    skip_n="$(awk -F'\t' 'NR>1 && $2=="SKIP"{c++} END{print c+0}' "$E2E_RESULTS_FILE")"
    total_n=$((pass_n + fail_n + skip_n))

    {
        printf '========================================\n'
        printf 'Stuff E2E Summary (%s)\n' "$(_e2e_ts)"
        printf 'Mode: %s | Suite: %s | Tier: %s | Device: %s\n' "$MODE" "$SUITE" "$TIER" "${ANDROID_SERIAL:-unknown}"
        printf 'Logcat Guard: %s\n' "$logcat_status"
        printf 'Totals: PASS=%d  FAIL=%d  SKIP=%d  TOTAL=%d\n' "$pass_n" "$fail_n" "$skip_n" "$total_n"
        printf 'Results TSV: %s\n' "$E2E_RESULTS_FILE"
        printf '========================================\n'
        awk -F'\t' 'NR>1 {printf "  [%-4s] %-16s %-22s %s\n", $2, $1, $3, $4}' "$E2E_RESULTS_FILE"
    } > "$txt_report"

    E2E_JSON_TS="$(_e2e_ts)" \
    E2E_JSON_MODE="$MODE" \
    E2E_JSON_SUITE="$SUITE" \
    E2E_JSON_TIER="$TIER" \
    E2E_JSON_SERIAL="${ANDROID_SERIAL:-unknown}" \
    E2E_JSON_LOGCAT="$logcat_status" \
    E2E_JSON_PASS="$pass_n" \
    E2E_JSON_FAIL="$fail_n" \
    E2E_JSON_SKIP="$skip_n" \
    E2E_JSON_TOTAL="$total_n" \
    awk -F'\t' '
        function esc(s) {
            gsub(/\\/, "\\\\", s)
            gsub(/"/, "\\\"", s)
            gsub(/\t/, "\\t", s)
            gsub(/\r/, "\\r", s)
            gsub(/\b/, "\\b", s)
            gsub(/\f/, "\\f", s)
            gsub(/\n/, "\\n", s)
            gsub(/[\001-\037\177]/, "", s)
            return s
        }
        BEGIN {
            printf "{\n"
            printf "  \"timestamp\": \"%s\",\n", esc(ENVIRON["E2E_JSON_TS"])
            printf "  \"mode\": \"%s\",\n", esc(ENVIRON["E2E_JSON_MODE"])
            printf "  \"suite\": \"%s\",\n", esc(ENVIRON["E2E_JSON_SUITE"])
            printf "  \"tier\": \"%s\",\n", esc(ENVIRON["E2E_JSON_TIER"])
            printf "  \"device\": \"%s\",\n", esc(ENVIRON["E2E_JSON_SERIAL"])
            printf "  \"logcat_guard\": \"%s\",\n", esc(ENVIRON["E2E_JSON_LOGCAT"])
            printf "  \"counts\": {\"pass\": %d, \"fail\": %d, \"skip\": %d, \"total\": %d},\n", \
                ENVIRON["E2E_JSON_PASS"]+0, ENVIRON["E2E_JSON_FAIL"]+0, ENVIRON["E2E_JSON_SKIP"]+0, ENVIRON["E2E_JSON_TOTAL"]+0
            printf "  \"results\": [\n"
            first = 1
        }
        NR > 1 {
            if (!first) printf ",\n"
            first = 0
            printf "    {\"test_id\": \"%s\", \"status\": \"%s\", \"channel\": \"%s\", \"message\": \"%s\", \"timestamp\": \"%s\"}", \
                esc($1), esc($2), esc($3), esc($4), esc($5)
        }
        END {
            printf "\n  ]\n}\n"
        }
    ' "$E2E_RESULTS_FILE" > "$json_report"

    cat "$txt_report"
    log_info "Machine-readable report: $json_report"
}

handle_restore_mode() {
    select_adb_device "$SERIAL_ARG"
    local snap=""
    if [[ -n "$CUSTOM_SNAPSHOT" ]]; then
        snap="$CUSTOM_SNAPSHOT"
    elif [[ -n "$CUSTOM_LOG_DIR" ]]; then
        if [[ -f "$CUSTOM_LOG_DIR/master_device_state.snapshot" ]]; then
            snap="$CUSTOM_LOG_DIR/master_device_state.snapshot"
        elif [[ -f "$CUSTOM_LOG_DIR/device_state.snapshot" ]]; then
            snap="$CUSTOM_LOG_DIR/device_state.snapshot"
        else
            snap="$CUSTOM_LOG_DIR/master_device_state.snapshot"
        fi
    else
        snap="$(ls -1t /tmp/stuff_e2e*/master_device_state.snapshot /tmp/stuff_e2e*/device_state.snapshot 2>/dev/null | head -n 1 || true)"
    fi

    if [[ -z "$snap" ]]; then
        log_warn "No snapshot file found to restore"
        exit 0
    fi
    if [[ -f "${snap}.perms" ]]; then
        restore_runtime_perms "${snap}.perms" || true
    fi
    restore_device_state "$snap"
    exit 0
}

main() {
    parse_args "$@"

    if [[ "$MODE" == "restore" ]]; then
        handle_restore_mode
    fi

    init_run_paths
    select_adb_device "$SERIAL_ARG"

    if [[ "$MODE" == "preflight" ]]; then
        local pre_rc=0
        run_preflight || pre_rc=$?
        write_reports "not-started (read-only preflight)"
        exit "$pre_rc"
    fi

    # Active run modes (--adb-only, --instrumentation-only, --all):
    # snapshot state + runtime perms, arm cleanup trap, and wrap in logcat guard
    local logcat_file="$E2E_LOG_DIR/logcat_guard.log"
    local logcat_pid_file="$E2E_LOG_DIR/logcat_guard.pid"
    E2E_LOGCAT_GUARD_SCRIPT="$SCRIPT_DIR/e2e_logcat_guard.sh"
    E2E_LOGCAT_PID_FILE="$logcat_pid_file"
    E2E_LOGCAT_LOG_FILE="$logcat_file"

    snapshot_device_state "$E2E_SNAPSHOT_FILE"
    snapshot_runtime_perms "${E2E_SNAPSHOT_FILE}.perms"
    register_restore_trap "$E2E_SNAPSHOT_FILE" "${E2E_SNAPSHOT_FILE}.perms"

    "$SCRIPT_DIR/e2e_logcat_guard.sh" start "$logcat_file" "$logcat_pid_file" --serial "$ANDROID_SERIAL"

    local run_rc=0
    case "$MODE" in
        adb-only)
            run_adb_suite || run_rc=1
            ;;
        instrumentation-only)
            run_instrumentation_suite || run_rc=1
            ;;
        all)
            run_preflight || run_rc=1
            run_adb_suite || run_rc=1
            run_instrumentation_suite || run_rc=1
            ;;
    esac

    local logcat_status="PASS"
    if ! "$SCRIPT_DIR/e2e_logcat_guard.sh" stop "$logcat_pid_file" "$logcat_file"; then
        logcat_status="FAIL"
        run_rc=1
        record_result "LOGCAT-GUARD" "FAIL" "Fatal crash/ANR/SecurityException detected in $logcat_file" "logcat"
    else
        record_result "LOGCAT-GUARD" "PASS" "Zero fatal exceptions/ANRs in $logcat_file" "logcat"
    fi

    if [[ "$MODE" == "all" ]] && [[ "$TIER" == "all" || "$TIER" == "4" ]] && [[ "$SUITE" == "all" || "$SUITE" == "cross" ]]; then
        local pre_rw12_fails
        pre_rw12_fails="$(awk -F'\t' 'NR>1 && $2=="FAIL"{c++} END{print c+0}' "$E2E_RESULTS_FILE")"
        if [[ "$E2E_DRY_RUN" == "1" ]]; then
            record_result "T4-RW-12" "PASS" "[DRY-RUN] Coordinated full Galaxy A16 production release runthrough" "scripts/e2e+androidTest"
        elif [[ "$run_rc" -eq 0 && "$logcat_status" == "PASS" && "$pre_rw12_fails" -eq 0 ]]; then
            record_result "T4-RW-12" "PASS" "Coordinated full A16 runthrough passed (0 failures, clean logcat)" "scripts/e2e+androidTest"
        else
            run_rc=1
            record_result "T4-RW-12" "FAIL" "Coordinated full A16 runthrough failed (run_rc=$run_rc, fail_n=$pre_rw12_fails, logcat=$logcat_status)" "scripts/e2e+androidTest"
        fi
    fi

    _E2E_CLEANUP_DONE=1
    trap - EXIT INT TERM
    restore_runtime_perms "${E2E_SNAPSHOT_FILE}.perms" || true
    restore_device_state "$E2E_SNAPSHOT_FILE" || true

    write_reports "$logcat_status"

    local fail_n
    fail_n="$(awk -F'\t' 'NR>1 && $2=="FAIL"{c++} END{print c+0}' "$E2E_RESULTS_FILE")"
    if [[ "$run_rc" -ne 0 || "$fail_n" -gt 0 ]]; then
        exit 1
    fi
    exit 0
}

main "$@"
