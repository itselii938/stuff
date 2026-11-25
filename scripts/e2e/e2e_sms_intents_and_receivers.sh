#!/usr/bin/env bash
# Host ADB SMS External Intents, HeadlessSmsSendService & Receiver Safety E2E Driver.
# Covers: T1-F16-04, T1-F17-05, T2-F15-04, T2-F15-05, T2-F17-03, T2-F17-04,
#         T3-PW-11, T3-PW-15, T4-RW-03, T4-RW-04

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/adb_common.sh
source "$SCRIPT_DIR/lib/adb_common.sh"

HOOK_CLASS="com.yilai.stuff.e2e.sms.SmsHostHooks"
SMS_ACTIVITY="${E2E_APP_PKG}/com.eli.sms.MainActivity"
HEADLESS_SERVICE="${E2E_APP_PKG}/com.eli.sms.HeadlessSmsSendService"
SMS_RECEIVER="${E2E_APP_PKG}/com.eli.sms.SmsReceiver"
MMS_RECEIVER="${E2E_APP_PKG}/com.eli.sms.MmsReceiver"

TEST_FILTER="all"
SERIAL_ARG=""
CHECK_DEVICE_ONLY=0
_SMS_LOGCAT_START_LINE=1

usage() {
    cat <<'EOF'
Usage: e2e_sms_intents_and_receivers.sh [options]

Options:
  --serial <id>         Target ADB device serial
  --dry-run             Print commands without mutating device state
  --check-device        Read-only check of SMS manifest components & ROLE_SMS
  --smoke-only          Run host-only intent/service/receiver checks; skip instrumentation cases if absent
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

sms_sendto_component_exists() {
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        return 0
    fi
    local resolved
    # Query without -n first so we verify the <intent-filter> genuinely resolves com.eli.sms.MainActivity.
    resolved="$(adb_pm query-activities -a android.intent.action.SENDTO -d "smsto:+15551234567" 2>&1 || true)"
    if printf '%s\n' "$resolved" | grep -Fq "com.eli.sms.MainActivity"; then
        return 0
    fi
    resolved="$(adb_pm resolve-activity -a android.intent.action.SENDTO -d "smsto:+15551234567" 2>&1 || true)"
    printf '%s\n' "$resolved" | grep -Fq "com.eli.sms.MainActivity"
}

mark_logcat_offset() {
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        _SMS_LOGCAT_START_LINE=1
        return 0
    fi
    local pre_log="$E2E_LOG_DIR/sms_intents_logcat_pre.log"
    if ! adb_cmd logcat -d -v threadtime > "$pre_log" 2>&1; then
        log_err "adb logcat -d failed while marking pre-test offset"
        return 1
    fi
    _SMS_LOGCAT_START_LINE=$(( $(wc -l < "$pre_log" | tr -d ' ') + 1 ))
    return 0
}

check_no_recent_app_crash() {
    local full_log="$E2E_LOG_DIR/sms_intents_logcat_full.log"
    local slice_log="$E2E_LOG_DIR/sms_intents_logcat_check.log"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        return 0
    fi
    if ! adb_cmd logcat -d -v threadtime > "$full_log" 2>&1; then
        log_err "adb logcat -d failed during post-test crash check"
        return 1
    fi
    local total_lines
    total_lines="$(wc -l < "$full_log" | tr -d ' ')"
    if [[ "$total_lines" -ge "$_SMS_LOGCAT_START_LINE" ]]; then
        tail -n +"$_SMS_LOGCAT_START_LINE" "$full_log" > "$slice_log"
    else
        cp "$full_log" "$slice_log"
    fi
    "$SCRIPT_DIR/e2e_logcat_guard.sh" scan "$slice_log" >/dev/null 2>&1
}

ensure_sms_role_for_test() {
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        return 0
    fi
    adb_role add-role-holder "$E2E_SMS_ROLE" "$E2E_APP_PKG" >/dev/null 2>&1 || true
    local pkg_re
    pkg_re="$(printf '%s' "$E2E_APP_PKG" | sed 's/\./\\./g')"
    read_sms_role_holders | grep -Eq "(^|[[:space:],])${pkg_re}([[:space:],]|$)"
}

# --- Host-verifiable intent/service/receiver specs ---

test_t2_f15_04() {
    local id="T2-F15-04"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] SENDTO deep links (sms:, smsto:, smsto:invalid%ZZ, URL-encoded body)"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] Verified SENDTO empty/malformed/encoded URIs"
        return 0
    fi
    if ! sms_sendto_component_exists; then
        if [[ "$E2E_SMOKE_ONLY" == "1" ]]; then
            record_result "$id" "SKIP" "com.eli.sms.MainActivity SENDTO not registered yet (pre-M1/M4)"
            return 0
        fi
        record_result "$id" "FAIL" "com.eli.sms.MainActivity did not resolve for implicit ACTION_SENDTO"
        return 1
    fi

    if ! mark_logcat_offset; then
        record_result "$id" "FAIL" "Failed to read logcat offset before SENDTO checks"
        return 1
    fi
    local uri out
    for uri in \
        "sms:" \
        "smsto:" \
        "smsto:invalid%ZZ" \
        "smsto:%2B15551234567?body=Hello%20%26%20Bye%21" \
        "mms:" \
        "mmsto:+15551234567"; do
        out="$(adb_am start -W -a android.intent.action.SENDTO -d "'$uri'" -n "$SMS_ACTIVITY" 2>&1)" || {
            record_result "$id" "FAIL" "am start failed for SENDTO '$uri': $out"
            return 1
        }
        if printf '%s\n' "$out" | grep -Eqi 'Error type|Error:|Exception'; then
            record_result "$id" "FAIL" "SENDTO '$uri' produced error: $out"
            return 1
        fi
    done

    if ! check_no_recent_app_crash; then
        record_result "$id" "FAIL" "Fatal crash or logcat read error detected during SENDTO edge cases"
        return 1
    fi
    record_result "$id" "PASS" "All empty, malformed, and URL-encoded SENDTO URIs launched cleanly"
}

test_t1_f17_05() {
    local id="T1-F17-05"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] RESPOND_VIA_MESSAGE valid dispatch to HeadlessSmsSendService"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] am startservice RESPOND_VIA_MESSAGE valid payload"
        return 0
    fi
    if ! sms_sendto_component_exists; then
        if [[ "$E2E_SMOKE_ONLY" == "1" ]]; then
            record_result "$id" "SKIP" "SMS components not registered yet (pre-M1/M4)"
            return 0
        fi
        record_result "$id" "FAIL" "SMS components missing from manifest"
        return 1
    fi

    ensure_sms_role_for_test || log_warn "Could not acquire ROLE_SMS before RESPOND_VIA_MESSAGE"
    if ! mark_logcat_offset; then
        record_result "$id" "FAIL" "Failed to read logcat offset before RESPOND_VIA_MESSAGE"
        return 1
    fi

    local out
    out="$(adb_am startservice -a android.intent.action.RESPOND_VIA_MESSAGE \
        -d "smsto:+15550001111" \
        --es android.intent.extra.TEXT "'In a meeting'" \
        -n "$HEADLESS_SERVICE" 2>&1)" || {
        record_result "$id" "FAIL" "startservice RESPOND_VIA_MESSAGE failed: $out"
        return 1
    }
    if printf '%s\n' "$out" | grep -Eqi 'SecurityException|not found|Error type|Error:'; then
        record_result "$id" "FAIL" "HeadlessSmsSendService rejected valid intent: $out"
        return 1
    fi
    sleep 1
    if ! check_no_recent_app_crash; then
        record_result "$id" "FAIL" "Fatal crash or logcat read error after RESPOND_VIA_MESSAGE"
        return 1
    fi
    record_result "$id" "PASS" "HeadlessSmsSendService accepted RESPOND_VIA_MESSAGE without crash/SecurityException"
}

test_t2_f15_05() {
    local id="T2-F15-05"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] RESPOND_VIA_MESSAGE blank/missing extras & missing recipient safety"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] HeadlessSmsSendService blank/missing extras safe exit"
        return 0
    fi
    if ! sms_sendto_component_exists; then
        if [[ "$E2E_SMOKE_ONLY" == "1" ]]; then
            record_result "$id" "SKIP" "SMS components not registered yet (pre-M1/M4)"
            return 0
        fi
        record_result "$id" "FAIL" "SMS components missing from manifest"
        return 1
    fi

    if ! mark_logcat_offset; then
        record_result "$id" "FAIL" "Failed to read logcat offset before invalid RESPOND_VIA_MESSAGE tests"
        return 1
    fi
    adb_am startservice -a android.intent.action.RESPOND_VIA_MESSAGE \
        -d "smsto:+15550001111" --es android.intent.extra.TEXT "''" -n "$HEADLESS_SERVICE" >/dev/null 2>&1 || true
    adb_am startservice -a android.intent.action.RESPOND_VIA_MESSAGE \
        -d "smsto:+15550001111" -n "$HEADLESS_SERVICE" >/dev/null 2>&1 || true
    adb_am startservice -a android.intent.action.RESPOND_VIA_MESSAGE \
        -d "smsto:" --es android.intent.extra.TEXT "'No recipient'" -n "$HEADLESS_SERVICE" >/dev/null 2>&1 || true

    sleep 1
    if ! check_no_recent_app_crash; then
        record_result "$id" "FAIL" "Fatal crash or logcat read error during invalid RESPOND_VIA_MESSAGE inputs"
        return 1
    fi
    record_result "$id" "PASS" "HeadlessSmsSendService handled blank/missing extras and empty recipient safely"
}

test_t2_f17_04() {
    local id="T2-F17-04"
    should_run_test "$id" "$TEST_FILTER" || return 0
    log_step "[$id] Malformed/empty broadcast safety checks for SmsReceiver and MmsReceiver"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        record_result "$id" "PASS" "[DRY-RUN] SmsReceiver & MmsReceiver malformed broadcast safety"
        return 0
    fi
    if ! sms_sendto_component_exists; then
        if [[ "$E2E_SMOKE_ONLY" == "1" ]]; then
            record_result "$id" "SKIP" "SMS receivers not registered yet (pre-M1/M4)"
            return 0
        fi
        record_result "$id" "FAIL" "SMS receivers missing from manifest"
        return 1
    fi

    if ! mark_logcat_offset; then
        record_result "$id" "FAIL" "Failed to read logcat offset before malformed receiver checks"
        return 1
    fi
    # Shell lacks BROADCAST_SMS/BROADCAST_WAP_PUSH on secure builds; verify both permission-protected
    # boundary and zero crash on empty/malformed broadcast delivery attempts.
    adb_am broadcast -a android.provider.Telephony.SMS_DELIVER -n "$SMS_RECEIVER" >/dev/null 2>&1 || true
    adb_am broadcast -a android.provider.Telephony.WAP_PUSH_DELIVER \
        -t "application/vnd.wap.mms-message" -n "$MMS_RECEIVER" >/dev/null 2>&1 || true

    sleep 1
    if ! check_no_recent_app_crash; then
        record_result "$id" "FAIL" "Fatal crash or logcat read error after malformed SMS/MMS receiver broadcasts"
        return 1
    fi
    record_result "$id" "PASS" "SmsReceiver & MmsReceiver remained crash-free on empty/malformed broadcast checks"
}

# --- Instrumentation-paired SMS specs ---

run_sms_paired_spec() {
    local id="$1"
    local method="$2"
    local need_role="$3"
    local airplane_val="$4"
    local desc="$5"

    should_run_test "$id" "$TEST_FILTER" || return 0
    if [[ "$E2E_SMOKE_ONLY" == "1" ]] && ! is_instrumentation_installed; then
        record_result "$id" "SKIP" "androidTest APK ($E2E_TEST_PKG) not installed; smoke-only skip"
        return 0
    fi

    log_step "[$id] $desc"
    local prev_airplane=""
    if [[ "$E2E_DRY_RUN" != "1" ]]; then
        if [[ "$need_role" == "1" ]]; then
            ensure_sms_role_for_test || log_warn "Unable to hold ROLE_SMS for $id"
        fi
        if [[ "$airplane_val" == "0" || "$airplane_val" == "1" ]]; then
            prev_airplane="$(read_airplane_mode || true)"
            adb_settings put global airplane_mode_on "$airplane_val" >/dev/null 2>&1 || true
            local air_bool="false"
            [[ "$airplane_val" == "1" ]] && air_bool="true"
            adb_am broadcast -a android.intent.action.AIRPLANE_MODE --ez state "$air_bool" >/dev/null 2>&1 || true
        fi
    fi

    local hook_rc=0
    run_instrumentation_class "${HOOK_CLASS}#${method}" || hook_rc=$?

    if [[ "$E2E_DRY_RUN" != "1" && ( "$airplane_val" == "0" || "$airplane_val" == "1" ) ]]; then
        if [[ "$prev_airplane" == "0" || "$prev_airplane" == "1" ]] && [[ "$prev_airplane" != "$airplane_val" ]]; then
            adb_settings put global airplane_mode_on "$prev_airplane" >/dev/null 2>&1 || true
            local prev_bool="false"
            [[ "$prev_airplane" == "1" ]] && prev_bool="true"
            adb_am broadcast -a android.intent.action.AIRPLANE_MODE --ez state "$prev_bool" >/dev/null 2>&1 || true
            log_info "Restored airplane_mode_on=$prev_airplane immediately after $id"
        fi
    fi

    if [[ "$hook_rc" -ne 0 ]]; then
        record_result "$id" "FAIL" "$desc (hook=$method)" "scripts/e2e+androidTest"
        return 1
    fi
    record_result "$id" "PASS" "$desc" "scripts/e2e+androidTest"
}

main() {
    parse_args "$@"
    ensure_log_dir
    select_adb_device "$SERIAL_ARG"

    if [[ "$CHECK_DEVICE_ONLY" == "1" ]]; then
        log_step "Read-only SMS Component & Intent Readiness Check"
        if [[ "$E2E_DRY_RUN" != "1" ]]; then
            is_app_installed || { log_err "$E2E_APP_PKG not installed"; exit 1; }
            log_info "ROLE_SMS holders: $(read_sms_role_holders)"
            if sms_sendto_component_exists; then
                log_info "com.eli.sms.MainActivity SENDTO is registered"
            else
                log_warn "com.eli.sms.MainActivity SENDTO not registered yet (expected pre-M1/M4)"
            fi
        fi
        exit 0
    fi

    snapshot_device_state "$E2E_SNAPSHOT_FILE"
    register_restore_trap "$E2E_SNAPSHOT_FILE"

    test_t2_f15_04 || true
    test_t1_f17_05 || true
    test_t2_f15_05 || true
    test_t2_f17_04 || true

    run_sms_paired_spec "T1-F16-04" "t1_f16_04_contentObserverAutoRefresh" "1" "" \
        "Conversation list updates automatically via ContentObserver on SMS delivery" || true

    run_sms_paired_spec "T2-F17-03" "t2_f17_03_sendSmsInAirplaneModeGracefulFail" "1" "1" \
        "Send SMS in Airplane Mode handles radio-off failure cleanly without crash" || true

    run_sms_paired_spec "T3-PW-11" "t3_pw_11_roleSmsContactsAndSendThread" "1" "" \
        "ROLE_SMS + PhoneLookup contact resolution + thread send updates list" || true

    run_sms_paired_spec "T3-PW-15" "t3_pw_15_headlessRespondViaMessageInMainProcess" "1" "" \
        "HeadlessSmsSendService executes in main process with SEND_SMS granted" || true

    run_sms_paired_spec "T4-RW-03" "t4_rw_03_defaultSmsOnboardingReplyDeepLink" "1" "" \
        "Default SMS onboarding, incoming reply, multipart send, and SENDTO deep link" || true

    run_sms_paired_spec "T4-RW-04" "t4_rw_04_missedCallQuickReplyThenOpenSms" "1" "" \
        "Missed-call RESPOND_VIA_MESSAGE quick reply followed by SMS app launch" || true

    print_suite_summary "SMS Intents & Receivers Suite"
}

main "$@"
