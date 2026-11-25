#!/usr/bin/env bash
# Host ADB Process-Lifecycle, Isolation (:iso_*), and Kill-Persistence E2E Driver.
# Covers: T1-F03-03, T1-F04-03, T1-F10-01, T1-F10-02, T1-F19-05,
#         T2-F03-01, T2-F10-01, T2-F10-02, T2-F10-05, T2-F22-03,
#         T3-PW-02, T3-PW-07, T3-PW-17, T3-PW-18, T3-PW-27,
#         T4-RW-01, T4-RW-10

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/adb_common.sh
source "$SCRIPT_DIR/lib/adb_common.sh"

HOOK_CLASS="com.yilai.stuff.e2e.cross.PersistenceLifecycleHooks"
CHECK_DEVICE_ONLY=0
TEST_FILTER="all"
SERIAL_ARG=""

usage() {
    cat <<'EOF'
Usage: e2e_process_kill_persistence.sh [options]

Options:
  --serial <id>         Target ADB device serial
  --dry-run             Print ADB & instrumentation actions without mutating device
  --check-device        Verify device, app install, and process inspection readiness only
  --smoke-only          Run host-only process launch/kill/force-stop smoke checks (skip androidTest hooks if absent)
  --tier <1|2|3|4|all>  Run specs matching tier
  --test <ids>          Comma-separated test IDs (e.g., T1-F03-03,T4-RW-10)
  --log-dir <dir>       Output directory for results.tsv
  --snapshot-file <f>   Override snapshot file path (accepted for harness consistency)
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

force_stop_and_verify_dead() {
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] am force-stop --user $E2E_USER_ID $E2E_APP_PKG"
        return 0
    fi
    adb_am force-stop "$E2E_APP_PKG" >/dev/null
    sleep 1
    local remaining
    remaining="$(adb_shell_clean ps -A | awk -v p="$E2E_APP_PKG" '$NF ~ ("^" p "(:|$)") {print $2 ":" $NF}')"
    if [[ -n "$remaining" ]]; then
        log_err "Processes survived force-stop: $remaining"
        return 1
    fi
    return 0
}

run_host_process_smoke() {
    log_step "Running host-only process lifecycle smoke checks"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "PROC-SMOKE" "PASS" "[DRY-RUN] Verified launcher start, ps -A PID check, and am force-stop"
        return 0
    fi

    force_stop_and_verify_dead || {
        record_result "PROC-SMOKE" "FAIL" "Pre-clean force-stop left lingering processes"
        return 1
    }

    local start_out start_rc=0
    start_out="$(adb_am start -W -n "${E2E_APP_PKG}/.StuffLauncherActivity" 2>&1)" || start_rc=$?
    if [[ "$start_rc" -ne 0 ]] || printf '%s\n' "$start_out" | grep -Eqi 'Error type|Error:|Exception'; then
        record_result "PROC-SMOKE" "FAIL" "Failed to launch StuffLauncherActivity: $start_out"
        return 1
    fi
    sleep 1

    local main_pid
    main_pid="$(get_process_pid "$E2E_APP_PKG")"
    if [[ -z "$main_pid" ]]; then
        record_result "PROC-SMOKE" "FAIL" "Main process $E2E_APP_PKG not visible in ps -A after launch"
        return 1
    fi

    if ! force_stop_and_verify_dead; then
        record_result "PROC-SMOKE" "FAIL" "Process survived am force-stop"
        return 1
    fi

    local relaunch_out relaunch_rc=0
    relaunch_out="$(adb_am start -W -n "${E2E_APP_PKG}/.StuffLauncherActivity" 2>&1)" || relaunch_rc=$?
    if [[ "$relaunch_rc" -ne 0 ]] || printf '%s\n' "$relaunch_out" | grep -Eqi 'Error type|Error:|Exception'; then
        record_result "PROC-SMOKE" "FAIL" "Cold relaunch failed: $relaunch_out"
        return 1
    fi
    sleep 1
    local respawn_pid
    respawn_pid="$(get_process_pid "$E2E_APP_PKG")"
    if [[ -z "$respawn_pid" || "$respawn_pid" == "$main_pid" ]]; then
        record_result "PROC-SMOKE" "FAIL" "Cold relaunch failed or reused stale PID (old=$main_pid new=$respawn_pid)"
        return 1
    fi

    force_stop_and_verify_dead >/dev/null 2>&1 || true
    record_result "PROC-SMOKE" "PASS" "Launcher started (PID $main_pid), force-stop cleared all processes, cold relaunch spawned PID $respawn_pid"
    return 0
}

_skip_if_no_instrumentation() {
    local test_id="$1"
    if [[ "$E2E_SMOKE_ONLY" == "1" ]] && ! is_instrumentation_installed; then
        record_result "$test_id" "SKIP" "androidTest APK ($E2E_TEST_PKG) not installed; smoke-only skip"
        return 0
    fi
    return 1
}

run_paired_hook_case() {
    local test_id="$1"
    local setup_method="$2"
    local lifecycle_action="$3"
    local verify_method="$4"
    local description="$5"

    if ! should_run_test "$test_id" "$TEST_FILTER"; then
        return 0
    fi
    if _skip_if_no_instrumentation "$test_id"; then
        return 0
    fi

    log_step "[$test_id] $description"
    if ! run_instrumentation_class "${HOOK_CLASS}#${setup_method}"; then
        record_result "$test_id" "FAIL" "Setup hook ${setup_method} failed" "scripts/e2e+androidTest"
        return 1
    fi

    case "$lifecycle_action" in
        force_stop)
            if ! force_stop_and_verify_dead; then
                record_result "$test_id" "FAIL" "force-stop failed to terminate $E2E_APP_PKG" "scripts/e2e+androidTest"
                return 1
            fi
            ;;
        home_then_force_stop)
            if [[ "$E2E_DRY_RUN" != "1" ]]; then
                adb_shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
                sleep 1
            fi
            if ! force_stop_and_verify_dead; then
                record_result "$test_id" "FAIL" "force-stop after HOME failed" "scripts/e2e+androidTest"
                return 1
            fi
            ;;
        kill_iso_che1)
            if [[ "$E2E_DRY_RUN" != "1" ]]; then
                local iso_pid
                iso_pid="$(get_process_pid "${E2E_APP_PKG}:iso_che1")"
                if [[ -z "$iso_pid" ]]; then
                    record_result "$test_id" "FAIL" "Expected ${E2E_APP_PKG}:iso_che1 process to be running before kill" "scripts/e2e+androidTest"
                    return 1
                fi
                if ! kill_process_by_name "${E2E_APP_PKG}:iso_che1"; then
                    record_result "$test_id" "FAIL" "Process ${E2E_APP_PKG}:iso_che1 survived kill" "scripts/e2e+androidTest"
                    return 1
                fi
            fi
            ;;
        verify_iso_che1_and_main)
            if [[ "$E2E_DRY_RUN" != "1" ]]; then
                local pid_che1 pid_main
                pid_che1="$(get_process_pid "${E2E_APP_PKG}:iso_che1")"
                pid_main="$(get_process_pid "${E2E_APP_PKG}")"
                if [[ -z "$pid_che1" || -z "$pid_main" ]]; then
                    record_result "$test_id" "FAIL" "Expected both main ($pid_main) and :iso_che1 ($pid_che1) processes" "scripts/e2e+androidTest"
                    return 1
                fi
            fi
            ;;
        verify_iso_sms_notes)
            if [[ "$E2E_DRY_RUN" != "1" ]]; then
                local pid_sms pid_notes
                pid_sms="$(get_process_pid "${E2E_APP_PKG}:iso_sms")"
                pid_notes="$(get_process_pid "${E2E_APP_PKG}:iso_notes")"
                if [[ -z "$pid_sms" || -z "$pid_notes" ]]; then
                    record_result "$test_id" "FAIL" "Expected :iso_sms ($pid_sms) and :iso_notes ($pid_notes) processes" "scripts/e2e+androidTest"
                    return 1
                fi
            fi
            ;;
        verify_iso_camera)
            if [[ "$E2E_DRY_RUN" != "1" ]]; then
                local pid_cam
                pid_cam="$(get_process_pid "${E2E_APP_PKG}:iso_camera")"
                if [[ -z "$pid_cam" ]]; then
                    record_result "$test_id" "FAIL" "Expected ${E2E_APP_PKG}:iso_camera process" "scripts/e2e+androidTest"
                    return 1
                fi
            fi
            ;;
        verify_iso_notes)
            if [[ "$E2E_DRY_RUN" != "1" ]]; then
                local pid_notes
                pid_notes="$(get_process_pid "${E2E_APP_PKG}:iso_notes")"
                if [[ -z "$pid_notes" ]]; then
                    record_result "$test_id" "FAIL" "Expected ${E2E_APP_PKG}:iso_notes process" "scripts/e2e+androidTest"
                    return 1
                fi
            fi
            ;;
        kill_iso_che1_preserve_main)
            if [[ "$E2E_DRY_RUN" != "1" ]]; then
                local main_before iso_pid main_after
                main_before="$(get_process_pid "${E2E_APP_PKG}")"
                iso_pid="$(get_process_pid "${E2E_APP_PKG}:iso_che1")"
                if [[ -z "$main_before" || -z "$iso_pid" ]]; then
                    record_result "$test_id" "FAIL" "Missing main ($main_before) or :iso_che1 ($iso_pid) before kill" "scripts/e2e+androidTest"
                    return 1
                fi
                if ! kill_process_by_name "${E2E_APP_PKG}:iso_che1"; then
                    record_result "$test_id" "FAIL" "Process ${E2E_APP_PKG}:iso_che1 survived kill" "scripts/e2e+androidTest"
                    return 1
                fi
                main_after="$(get_process_pid "${E2E_APP_PKG}")"
                if [[ "$main_after" != "$main_before" ]]; then
                    record_result "$test_id" "FAIL" "Main process PID changed/died when :iso_che1 killed (before=$main_before after=$main_after)" "scripts/e2e+androidTest"
                    return 1
                fi
            fi
            ;;
        none)
            ;;
        *)
            log_err "Unknown lifecycle action: $lifecycle_action"
            return 2
            ;;
    esac

    if ! run_instrumentation_class "${HOOK_CLASS}#${verify_method}"; then
        record_result "$test_id" "FAIL" "Verify hook ${verify_method} failed after ${lifecycle_action}" "scripts/e2e+androidTest"
        return 1
    fi

    record_result "$test_id" "PASS" "$description" "scripts/e2e+androidTest"
    return 0
}

main() {
    parse_args "$@"
    ensure_log_dir
    select_adb_device "$SERIAL_ARG"

    if [[ "$CHECK_DEVICE_ONLY" == "1" ]]; then
        log_step "Device & Process Inspection Check"
        if [[ "$E2E_DRY_RUN" != "1" ]]; then
            is_app_installed || { log_err "$E2E_APP_PKG not installed"; exit 1; }
            log_info "$E2E_APP_PKG is installed"
            adb_shell_clean ps -A | awk -v p="$E2E_APP_PKG" '$NF ~ p {print "  PID=" $2 " PROC=" $NF}' || true
            if is_instrumentation_installed; then
                log_info "Instrumentation $E2E_TEST_PKG is installed"
            else
                log_warn "Instrumentation $E2E_TEST_PKG is NOT installed yet"
            fi
        fi
        exit 0
    fi

    if [[ "$E2E_SMOKE_ONLY" == "1" ]]; then
        run_host_process_smoke || true
    elif [[ "$E2E_DRY_RUN" != "1" ]] && ! is_instrumentation_installed; then
        log_err "Instrumentation $E2E_TEST_PKG/$E2E_TEST_RUNNER not installed. Pass --smoke-only or --dry-run until androidTest APK is installed."
        exit 2
    fi

    run_paired_hook_case "T1-F03-03" "t1_f03_03_setupChe1Isolation" "verify_iso_che1_and_main" "t1_f03_03_verifySharedAndIsolated" "Verify :iso_che1 isolated while sms & notes run in com.yilai.stuff" || true
    run_paired_hook_case "T1-F04-03" "t1_f04_03_setupSmsNotesIsolation" "verify_iso_sms_notes" "t1_f04_03_verifyIsolatedSmsNotes" "Verify SmsIsolatedActivity (:iso_sms) & NotesIsolatedActivity (:iso_notes) run cleanly" || true
    run_paired_hook_case "T1-F10-01" "t1_f10_01_setupParkingSpot" "kill_iso_che1" "t1_f10_01_verifyParkingSpotPersisted" "Parking spot survives :iso_che1 process kill and relaunch" || true
    run_paired_hook_case "T1-F10-02" "t1_f10_02_setupEvAndReminder" "force_stop" "t1_f10_02_verifyEvAndReminderPersisted" "EV charging log & maintenance reminder survive force-stop" || true
    run_paired_hook_case "T1-F19-05" "t1_f19_05_setupNoteFolderPin" "force_stop" "t1_f19_05_verifyNoteFolderPinPersisted" "Notes content, folder & pin state survive force-stop" || true
    run_paired_hook_case "T2-F03-01" "t2_f03_01_openWindowAndToggleIsolation" "none" "t2_f03_01_verifyCleanWindowSwitch" "Toggling isolation ON closes open mini-app task cleanly without corrupting state" || true
    run_paired_hook_case "T2-F10-01" "t2_f10_01_corruptCarSuiteJson" "force_stop" "t2_f10_01_verifySafeEmptyDefaults" "Corrupt/truncated CarSuite JSON falls back safely without SerializationException" || true
    run_paired_hook_case "T2-F10-02" "t2_f10_02_rapidConcurrentMutations" "kill_iso_che1" "t2_f10_02_verifyNoTornFile" "Rapid back-to-back CarSuite mutations survive immediate :iso_che1 kill" || true
    run_paired_hook_case "T2-F10-05" "t2_f10_05_setupIsolatedChe1Data" "none" "t2_f10_05_toggleSharedAndVerifyData" "Switching che1 between :iso_che1 and shared process preserves data" || true
    run_paired_hook_case "T2-F22-03" "t2_f22_03_editNoteWithoutWait" "home_then_force_stop" "t2_f22_03_verifyLifecycleFlushSaved" "Notes onPause/onStop flush persists edit across immediate force-stop" || true
    run_paired_hook_case "T3-PW-02" "t3_pw_02_enableCameraIsolationAndLaunch" "verify_iso_camera" "t3_pw_02_captureAndHandoffToPhotos" "Isolated Camera (:iso_camera) capture & StuffHandoffs.openInPhotos" || true
    run_paired_hook_case "T3-PW-07" "t3_pw_07_setupParkingPhotoAndNote" "force_stop" "t3_pw_07_verifyParkingPhotoPersisted" "Parking FileProvider photo & note survive force-stop" || true
    run_paired_hook_case "T3-PW-17" "t3_pw_17_toggleChecklistAndSwitchEdit" "force_stop" "t3_pw_17_verifyChecklistPersisted" "Notes interactive checklist toggle persists across Edit switch & force-stop" || true
    run_paired_hook_case "T3-PW-18" "t3_pw_18_enableNotesIsoAndOpen" "verify_iso_notes" "t3_pw_18_exportMdFileProviderFromIso" "Notes .md FileProvider export from :iso_notes resolves with read grant" || true
    run_paired_hook_case "T3-PW-27" "t3_pw_27_populateNotesAndChe1" "none" "t3_pw_27_toggleIsolationCycleAndVerify" "Live isolation ON->OFF->ON cycle preserves Notes and CarSuite data" || true
    run_paired_hook_case "T4-RW-01" "t4_rw_01_setupDailyCommuteCarData" "force_stop" "t4_rw_01_verifyCommutePersistedAndCarScreen" "Daily commute Parking + OBD + EV charge + reminder survive force-stop & sync to MyCarAppScreen" || true
    run_paired_hook_case "T4-RW-10" "t4_rw_10_setupMixedIsolationAndSwitch" "kill_iso_che1_preserve_main" "t4_rw_10_verifyChe1RecoversAfterIsoKill" "Killing :iso_che1 leaves main process alive and che1 recovers persisted data" || true

    print_suite_summary "Process Kill & Isolation Persistence Suite"
}

main "$@"
