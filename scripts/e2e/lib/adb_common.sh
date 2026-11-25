#!/usr/bin/env bash
# Shared ADB helpers, --user 0 wrappers, device state & runtime permission snapshot/restore,
# instrumentation invocation, CLI validation, and test assertion/reporting utilities.
# Compatible with Bash 3.2+ (macOS default /bin/bash) and GNU bash.

if [[ "${E2E_ADB_COMMON_LOADED:-0}" == "1" ]]; then
    return 0
fi
E2E_ADB_COMMON_LOADED=1

E2E_APP_PKG="${E2E_APP_PKG:-com.yilai.stuff}"
E2E_TEST_PKG="${E2E_TEST_PKG:-com.yilai.stuff.test}"
E2E_TEST_RUNNER="${E2E_TEST_RUNNER:-androidx.test.runner.AndroidJUnitRunner}"
E2E_FILEPROVIDER_AUTH="${E2E_FILEPROVIDER_AUTH:-com.yilai.stuff.fileprovider}"
E2E_SMS_ROLE="android.app.role.SMS"
E2E_USER_ID="${E2E_USER_ID:-0}"

E2E_DRY_RUN="${E2E_DRY_RUN:-0}"
E2E_SMOKE_ONLY="${E2E_SMOKE_ONLY:-0}"
E2E_TIER_FILTER="${E2E_TIER_FILTER:-all}"
E2E_LOG_DIR="${E2E_LOG_DIR:-/tmp/stuff_e2e}"
E2E_RESULTS_FILE="${E2E_RESULTS_FILE:-$E2E_LOG_DIR/results.tsv}"
E2E_SNAPSHOT_FILE="${E2E_SNAPSHOT_FILE:-$E2E_LOG_DIR/device_state.snapshot}"
E2E_PERM_SNAPSHOT_FILE="${E2E_PERM_SNAPSHOT_FILE:-}"
E2E_LOGCAT_GUARD_SCRIPT="${E2E_LOGCAT_GUARD_SCRIPT:-}"
E2E_LOGCAT_PID_FILE="${E2E_LOGCAT_PID_FILE:-}"
E2E_LOGCAT_LOG_FILE="${E2E_LOGCAT_LOG_FILE:-}"

E2E_PASS_COUNT="${E2E_PASS_COUNT:-0}"
E2E_FAIL_COUNT="${E2E_FAIL_COUNT:-0}"
E2E_SKIP_COUNT="${E2E_SKIP_COUNT:-0}"
E2E_RESTORE_REGISTERED=0
_E2E_CLEANUP_DONE=0

E2E_TRACKED_PERMS=(
    "android.permission.CAMERA"
    "android.permission.RECORD_AUDIO"
    "android.permission.ACCESS_FINE_LOCATION"
    "android.permission.ACCESS_COARSE_LOCATION"
    "android.permission.BLUETOOTH_SCAN"
    "android.permission.BLUETOOTH_CONNECT"
    "android.permission.READ_SMS"
    "android.permission.SEND_SMS"
    "android.permission.RECEIVE_SMS"
    "android.permission.READ_CONTACTS"
    "android.permission.POST_NOTIFICATIONS"
)

# --- Logging helpers ---

_e2e_ts() {
    date -u +"%Y-%m-%dT%H:%M:%SZ"
}

log_info() {
    printf '[%s] [INFO] %s\n' "$(_e2e_ts)" "$*"
}

log_warn() {
    printf '[%s] [WARN] %s\n' "$(_e2e_ts)" "$*" >&2
}

log_err() {
    printf '[%s] [ERROR] %s\n' "$(_e2e_ts)" "$*" >&2
}

log_step() {
    printf '[%s] [STEP] %s\n' "$(_e2e_ts)" "$*"
}

require_arg_val() {
    local flag="$1"
    local argc="$2"
    local val="${3:-}"
    if [[ "$argc" -lt 2 || -z "$val" || "$val" == --* ]]; then
        log_err "Option '$flag' requires a non-empty value"
        exit 2
    fi
}

validate_tier_filter() {
    local tier="${1:-$E2E_TIER_FILTER}"
    case "$tier" in
        1|2|3|4|all) return 0 ;;
        *)
            log_err "Invalid --tier '$tier' (expected 1|2|3|4|all)"
            exit 2
            ;;
    esac
}

ensure_log_dir() {
    mkdir -p "$E2E_LOG_DIR"
    if [[ ! -f "$E2E_RESULTS_FILE" ]]; then
        printf 'test_id\tstatus\tchannel\tmessage\ttimestamp\n' > "$E2E_RESULTS_FILE"
    fi
}

# --- Device selection ---

select_adb_device() {
    local requested_serial="${1:-${ANDROID_SERIAL:-}}"

    if ! command -v adb >/dev/null 2>&1; then
        log_err "adb binary not found in PATH"
        return 1
    fi

    local devices_raw
    devices_raw="$(adb devices | tail -n +2 | tr -d '\r' | awk '$2 == "device" {print $1}')"

    if [[ -n "$requested_serial" ]]; then
        if [[ "$E2E_DRY_RUN" == "1" ]]; then
            export ANDROID_SERIAL="$requested_serial"
            log_info "Selected target device (dry-run): $ANDROID_SERIAL"
            return 0
        fi
        if ! printf '%s\n' "$devices_raw" | grep -Fxq "$requested_serial"; then
            log_err "Requested ADB device '$requested_serial' is not online. Connected devices:"
            adb devices -l >&2 || true
            return 1
        fi
        export ANDROID_SERIAL="$requested_serial"
        log_info "Selected target device: $ANDROID_SERIAL"
        return 0
    fi

    local count=0
    local single_serial=""
    local line
    while IFS= read -r line; do
        [[ -z "$line" ]] && continue
        count=$((count + 1))
        single_serial="$line"
    done <<EOF
$devices_raw
EOF

    if [[ "$count" -eq 0 ]]; then
        if [[ "$E2E_DRY_RUN" == "1" ]]; then
            export ANDROID_SERIAL="DRY_RUN_DEVICE"
            log_warn "No connected ADB device; using placeholder '$ANDROID_SERIAL' for dry-run"
            return 0
        fi
        log_err "No online ADB devices found. Connect a device or check 'adb devices -l'."
        return 1
    elif [[ "$count" -gt 1 ]]; then
        log_err "Multiple ADB devices connected ($count). Pass --serial <id> or export ANDROID_SERIAL:"
        adb devices -l >&2 || true
        return 1
    fi

    export ANDROID_SERIAL="$single_serial"
    log_info "Auto-selected single ADB device: $ANDROID_SERIAL"
    return 0
}

# --- Core ADB and --user 0 wrappers ---

adb_cmd() {
    if [[ -z "${ANDROID_SERIAL:-}" ]]; then
        log_err "ANDROID_SERIAL is unset; call select_adb_device first"
        return 1
    fi
    adb -s "$ANDROID_SERIAL" "$@"
}

adb_shell() {
    adb_cmd shell "$@"
}

adb_shell_clean() {
    adb_shell "$@" | tr -d '\r'
}

adb_pm() {
    local subcmd="${1:-}"
    if [[ -z "$subcmd" ]]; then
        log_err "adb_pm requires a subcommand"
        return 1
    fi
    shift

    case "$subcmd" in
        grant|revoke|clear|enable|disable|disable-user|uninstall|install)
            adb_shell pm "$subcmd" --user "$E2E_USER_ID" "$@" | tr -d '\r'
            ;;
        list)
            local list_type="${1:-}"
            if [[ "$list_type" == "packages" ]]; then
                shift
                adb_shell pm list packages --user "$E2E_USER_ID" "$@" | tr -d '\r'
            else
                adb_shell pm list "$@" | tr -d '\r'
            fi
            ;;
        resolve-activity|query-activities)
            adb_shell pm "$subcmd" --user "$E2E_USER_ID" "$@" | tr -d '\r'
            ;;
        *)
            adb_shell pm "$subcmd" "$@" | tr -d '\r'
            ;;
    esac
}

adb_am() {
    local subcmd="${1:-}"
    if [[ -z "$subcmd" ]]; then
        log_err "adb_am requires a subcommand"
        return 1
    fi
    shift

    local has_user=0
    local arg
    for arg in "$@"; do
        if [[ "$arg" == "--user" ]]; then
            has_user=1
            break
        fi
    done

    case "$subcmd" in
        start|startservice|start-service|broadcast|force-stop|kill|profile|get-current-user)
            if [[ "$subcmd" == "get-current-user" || "$has_user" -eq 1 ]]; then
                adb_shell am "$subcmd" "$@" | tr -d '\r'
            else
                adb_shell am "$subcmd" --user "$E2E_USER_ID" "$@" | tr -d '\r'
            fi
            ;;
        *)
            adb_shell am "$subcmd" "$@" | tr -d '\r'
            ;;
    esac
}

adb_role() {
    local subcmd="${1:-}"
    if [[ -z "$subcmd" ]]; then
        log_err "adb_role requires a subcommand"
        return 1
    fi
    shift

    case "$subcmd" in
        get-role-holders|add-role-holder|remove-role-holder|clear-role-holders)
            adb_shell cmd role "$subcmd" --user "$E2E_USER_ID" "$@" | tr -d '\r'
            ;;
        *)
            adb_shell cmd role "$subcmd" "$@" | tr -d '\r'
            ;;
    esac
}

adb_settings() {
    local op="${1:-}"
    if [[ -z "$op" ]]; then
        log_err "adb_settings requires an operation (get|put|delete|list)"
        return 1
    fi
    shift
    adb_shell settings --user "$E2E_USER_ID" "$op" "$@" | tr -d '\r'
}

# --- Device state readers ---

read_sms_role_holders() {
    adb_role get-role-holders "$E2E_SMS_ROLE" | tr '\n' ',' | sed 's/,$//'
}

read_airplane_mode() {
    adb_settings get global airplane_mode_on | head -n 1
}

read_wifi_on() {
    adb_settings get global wifi_on | head -n 1
}

read_bluetooth_on() {
    adb_settings get global bluetooth_on | head -n 1
}

read_location_mode() {
    adb_settings get secure location_mode | head -n 1
}

read_uimode_night() {
    local raw val
    raw="$(adb_shell_clean cmd uimode night | head -n 1)"
    # Output format on Android: "Night mode: yes" | "Night mode: no" | "Night mode: auto" | "Night mode: unknown"
    val="$(printf '%s' "$raw" | sed -n 's/.*:[[:space:]]*\([A-Za-z0-9_-]*\).*/\1/p' | tr '[:upper:]' '[:lower:]')"
    if [[ -z "$val" ]]; then
        val="$(printf '%s' "$raw" | awk '{print tolower($NF)}')"
    fi
    case "$val" in
        yes|no|auto|custom) printf '%s\n' "$val" ;;
        *) printf 'unknown\n' ;;
    esac
}

# --- Runtime permission snapshot & restore (scoped to User 0) ---

get_perm_granted() {
    local perm="$1"
    local dump_out="$2"
    printf '%s\n' "$dump_out" | awk -v p="$perm:" -v uid="$E2E_USER_ID" '
        BEGIN {
            has_user_header = 0
            in_target_user = 0
        }
        /^[[:space:]]*User [0-9]+:/ {
            has_user_header = 1
            if ($0 ~ ("^[[:space:]]*User " uid ":")) {
                in_target_user = 1
            } else {
                in_target_user = 0
            }
            next
        }
        {
            if ((!has_user_header || in_target_user) && $1 == p) {
                for (i = 2; i <= NF; i++) {
                    if ($i ~ /^granted=/) {
                        sub(/^granted=/, "", $i)
                        sub(/,$/, "", $i)
                        print $i
                        exit
                    }
                }
            }
        }
    '
}

snapshot_runtime_perms() {
    local out_file="${1:-${E2E_PERM_SNAPSHOT_FILE:-${E2E_SNAPSHOT_FILE}.perms}}"
    E2E_PERM_SNAPSHOT_FILE="$out_file"
    mkdir -p "$(dirname "$out_file")"

    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] Would snapshot runtime permissions to $out_file"
        return 0
    fi

    local dump_out
    dump_out="$(adb_shell_clean dumpsys package "$E2E_APP_PKG" || true)"
    : > "$out_file"
    local perm state
    for perm in "${E2E_TRACKED_PERMS[@]}"; do
        state="$(get_perm_granted "$perm" "$dump_out" || true)"
        [[ -z "$state" ]] && state="absent"
        printf '%s=%s\n' "$perm" "$state" >> "$out_file"
    done
    log_info "Saved runtime permission snapshot to $out_file"
}

restore_runtime_perms() {
    local in_file="${1:-${E2E_PERM_SNAPSHOT_FILE:-${E2E_SNAPSHOT_FILE}.perms}}"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] Would restore runtime permissions from $in_file"
        return 0
    fi
    if [[ -z "$in_file" || ! -f "$in_file" ]]; then
        return 0
    fi

    local dump_now perm orig cur
    dump_now="$(adb_shell_clean dumpsys package "$E2E_APP_PKG" || true)"
    while IFS='=' read -r perm orig; do
        [[ -z "$perm" || "$orig" == "absent" ]] && continue
        cur="$(get_perm_granted "$perm" "$dump_now" || true)"
        if [[ "$cur" != "$orig" ]]; then
            if [[ "$orig" == "true" ]]; then
                adb_pm grant "$E2E_APP_PKG" "$perm" >/dev/null 2>&1 || true
            elif [[ "$orig" == "false" ]]; then
                adb_pm revoke "$E2E_APP_PKG" "$perm" >/dev/null 2>&1 || true
            fi
            log_info "Restored permission $perm=$orig (was $cur)"
        fi
    done < "$in_file"
}

# --- State snapshot & restore ---

snapshot_device_state() {
    local out_file="${1:-$E2E_SNAPSHOT_FILE}"
    mkdir -p "$(dirname "$out_file")"

    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] Would snapshot device state to $out_file"
        return 0
    fi

    local sms_holders airplane wifi bt location night
    sms_holders="$(read_sms_role_holders || true)"
    airplane="$(read_airplane_mode || true)"
    wifi="$(read_wifi_on || true)"
    bt="$(read_bluetooth_on || true)"
    location="$(read_location_mode || true)"
    night="$(read_uimode_night || true)"

    {
        printf 'SNAPSHOT_TS=%s\n' "$(_e2e_ts)"
        printf 'DEVICE_SERIAL=%s\n' "$ANDROID_SERIAL"
        printf 'SMS_ROLE_HOLDERS=%s\n' "$sms_holders"
        printf 'AIRPLANE_MODE=%s\n' "$airplane"
        printf 'WIFI_ON=%s\n' "$wifi"
        printf 'BLUETOOTH_ON=%s\n' "$bt"
        printf 'LOCATION_MODE=%s\n' "$location"
        printf 'UIMODE_NIGHT=%s\n' "$night"
    } > "$out_file"

    log_info "Saved device snapshot to $out_file (ROLE_SMS='$sms_holders', airplane='$airplane', wifi='$wifi', bt='$bt', location='$location', night='$night')"
}

restore_device_state() {
    local in_file="${1:-$E2E_SNAPSHOT_FILE}"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] Would restore device state from $in_file"
        return 0
    fi
    if [[ ! -f "$in_file" ]]; then
        log_warn "Snapshot file not found at $in_file; skipping restore"
        return 0
    fi

    local orig_sms="" orig_airplane="" orig_wifi="" orig_bt="" orig_location="" orig_night=""
    local key val
    while IFS='=' read -r key val; do
        case "$key" in
            SMS_ROLE_HOLDERS) orig_sms="$val" ;;
            AIRPLANE_MODE) orig_airplane="$val" ;;
            WIFI_ON) orig_wifi="$val" ;;
            BLUETOOTH_ON) orig_bt="$val" ;;
            LOCATION_MODE) orig_location="$val" ;;
            UIMODE_NIGHT) orig_night="$val" ;;
        esac
    done < "$in_file"

    log_step "Restoring Galaxy A16 state from $in_file"

    # 1. Restore android.app.role.SMS holders only if changed
    local cur_sms
    cur_sms="$(read_sms_role_holders || true)"
    if [[ "$cur_sms" != "$orig_sms" ]]; then
        adb_role clear-role-holders "$E2E_SMS_ROLE" >/dev/null 2>&1 || true
        if [[ -n "$orig_sms" ]]; then
            local old_ifs="$IFS"
            local holder
            IFS=','
            for holder in $orig_sms; do
                if [[ -n "$holder" ]]; then
                    adb_role add-role-holder "$E2E_SMS_ROLE" "$holder" >/dev/null 2>&1 || \
                        log_warn "Failed to restore ROLE_SMS holder '$holder'"
                fi
            done
            IFS="$old_ifs"
        fi
        log_info "Restored ROLE_SMS holders: '$orig_sms' (was '$cur_sms')"
    fi

    # 2. Restore airplane_mode_on only if changed
    if [[ "$orig_airplane" == "0" || "$orig_airplane" == "1" ]]; then
        local cur_airplane
        cur_airplane="$(read_airplane_mode || true)"
        if [[ "$cur_airplane" != "$orig_airplane" ]]; then
            adb_settings put global airplane_mode_on "$orig_airplane" >/dev/null 2>&1 || true
            local air_bool="false"
            [[ "$orig_airplane" == "1" ]] && air_bool="true"
            adb_am broadcast -a android.intent.action.AIRPLANE_MODE --ez state "$air_bool" >/dev/null 2>&1 || true
            log_info "Restored airplane_mode_on=$orig_airplane (was $cur_airplane)"
        fi
    fi

    # 3. Restore wifi_on only if changed
    if [[ "$orig_wifi" == "0" || "$orig_wifi" == "1" ]]; then
        local cur_wifi
        cur_wifi="$(read_wifi_on || true)"
        if [[ "$cur_wifi" != "$orig_wifi" ]]; then
            if [[ "$orig_wifi" == "1" ]]; then
                adb_shell svc wifi enable >/dev/null 2>&1 || true
            else
                adb_shell svc wifi disable >/dev/null 2>&1 || true
            fi
            log_info "Restored wifi_on=$orig_wifi (was $cur_wifi)"
        fi
    fi

    # 4. Restore bluetooth_on only if changed
    if [[ "$orig_bt" == "0" || "$orig_bt" == "1" ]]; then
        local cur_bt
        cur_bt="$(read_bluetooth_on || true)"
        if [[ "$cur_bt" != "$orig_bt" ]]; then
            if [[ "$orig_bt" == "1" ]]; then
                adb_shell svc bluetooth enable >/dev/null 2>&1 || true
            else
                adb_shell svc bluetooth disable >/dev/null 2>&1 || true
            fi
            log_info "Restored bluetooth_on=$orig_bt (was $cur_bt)"
        fi
    fi

    # 5. Restore location_mode only if changed
    if [[ -n "$orig_location" && "$orig_location" != "null" ]]; then
        local cur_location
        cur_location="$(read_location_mode || true)"
        if [[ "$cur_location" != "$orig_location" ]]; then
            adb_settings put secure location_mode "$orig_location" >/dev/null 2>&1 || true
            log_info "Restored location_mode=$orig_location (was $cur_location)"
        fi
    fi

    # 6. Restore uimode night only if changed
    if [[ "$orig_night" == "yes" || "$orig_night" == "no" || "$orig_night" == "auto" ]]; then
        local cur_night
        cur_night="$(read_uimode_night || true)"
        if [[ "$cur_night" != "$orig_night" ]]; then
            adb_shell cmd uimode night "$orig_night" >/dev/null 2>&1 || true
            log_info "Restored uimode night=$orig_night (was $cur_night)"
        fi
    fi
}

_e2e_cleanup_trap() {
    local rc=$?
    trap - EXIT INT TERM
    if [[ "${_E2E_CLEANUP_DONE:-0}" == "1" ]]; then
        exit "$rc"
    fi
    _E2E_CLEANUP_DONE=1

    if [[ -n "${E2E_LOGCAT_PID_FILE:-}" && -f "${E2E_LOGCAT_PID_FILE}" ]]; then
        if [[ -n "${E2E_LOGCAT_GUARD_SCRIPT:-}" && -x "${E2E_LOGCAT_GUARD_SCRIPT}" ]]; then
            "${E2E_LOGCAT_GUARD_SCRIPT}" stop "${E2E_LOGCAT_PID_FILE}" "${E2E_LOGCAT_LOG_FILE:-}" >/dev/null 2>&1 || true
        else
            local lg_pid
            lg_pid="$(tr -d ' \n\r' < "${E2E_LOGCAT_PID_FILE}" 2>/dev/null || true)"
            if [[ -n "$lg_pid" && "$lg_pid" != "0" ]] && kill -0 "$lg_pid" 2>/dev/null; then
                kill "$lg_pid" 2>/dev/null || true
            fi
            rm -f "${E2E_LOGCAT_PID_FILE}"
        fi
    fi

    if [[ -n "${E2E_PERM_SNAPSHOT_FILE:-}" && -f "${E2E_PERM_SNAPSHOT_FILE}" ]]; then
        restore_runtime_perms "${E2E_PERM_SNAPSHOT_FILE}" || true
    fi
    restore_device_state "$E2E_SNAPSHOT_FILE" || true
    exit "$rc"
}

register_restore_trap() {
    local snap_file="${1:-$E2E_SNAPSHOT_FILE}"
    local perm_file="${2:-$E2E_PERM_SNAPSHOT_FILE}"
    E2E_SNAPSHOT_FILE="$snap_file"
    if [[ -n "$perm_file" ]]; then
        E2E_PERM_SNAPSHOT_FILE="$perm_file"
    fi
    if [[ "$E2E_RESTORE_REGISTERED" == "0" ]]; then
        E2E_RESTORE_REGISTERED=1
        trap '_e2e_cleanup_trap' EXIT INT TERM
    fi
}

# --- Package, process, and instrumentation helpers ---

is_app_installed() {
    adb_pm list packages "$E2E_APP_PKG" | grep -Fxq "package:$E2E_APP_PKG"
}

is_instrumentation_installed() {
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        return 0
    fi
    adb_shell_clean pm list instrumentation | grep -q "${E2E_TEST_PKG}/${E2E_TEST_RUNNER}"
}

get_process_pid() {
    local proc_name="$1"
    adb_shell_clean ps -A | awk -v target="$proc_name" '$NF == target {print $2; exit}'
}

kill_process_by_name() {
    local proc_name="$1"
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] Would kill process $proc_name"
        return 0
    fi
    local pid
    pid="$(get_process_pid "$proc_name")"
    if [[ -z "$pid" ]]; then
        log_warn "Process '$proc_name' is not running"
        return 1
    fi
    adb_shell "run-as $E2E_APP_PKG kill -9 $pid" >/dev/null 2>&1 || \
        adb_shell "kill -9 $pid" >/dev/null 2>&1 || \
        adb_am kill "$E2E_APP_PKG" >/dev/null 2>&1 || true
    sleep 1
    local after_pid
    after_pid="$(get_process_pid "$proc_name")"
    if [[ -n "$after_pid" && "$after_pid" == "$pid" ]]; then
        log_warn "PID $pid for '$proc_name' survived run-as kill"
        return 1
    fi
    log_info "Killed process '$proc_name' (PID $pid)"
    return 0
}

run_instrumentation_class() {
    local target_class="$1"
    shift || true
    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] adb shell am instrument -w -r -e class $target_class $* $E2E_TEST_PKG/$E2E_TEST_RUNNER"
        return 0
    fi
    if ! is_instrumentation_installed; then
        log_err "Instrumentation runner $E2E_TEST_PKG/$E2E_TEST_RUNNER is not installed on $ANDROID_SERIAL"
        return 2
    fi

    local out
    out="$(adb_shell_clean am instrument -w -r -e class "$target_class" "$@" "${E2E_TEST_PKG}/${E2E_TEST_RUNNER}" 2>&1)" || {
        printf '%s\n' "$out" >&2
        return 1
    }
    if printf '%s\n' "$out" | grep -Eq 'FAILURES!!!|Process crashed|INSTRUMENTATION_FAILED|Error type'; then
        printf '%s\n' "$out" >&2
        return 1
    fi
    if ! printf '%s\n' "$out" | grep -Eq 'OK \([0-9]+ test'; then
        printf '%s\n' "$out" >&2
        return 1
    fi
    return 0
}

# --- Test filtering, assertions, and reporting ---

should_run_test() {
    local test_id="$1"
    local filter="${2:-all}"
    if [[ -n "$filter" && "$filter" != "all" ]]; then
        [[ ",$filter," == *",$test_id,"* ]] || return 1
    fi
    case "$E2E_TIER_FILTER" in
        all|"") return 0 ;;
        1) [[ "$test_id" == T1-* ]] ;;
        2) [[ "$test_id" == T2-* ]] ;;
        3) [[ "$test_id" == T3-* ]] ;;
        4) [[ "$test_id" == T4-* ]] ;;
        *) return 1 ;;
    esac
}

assert_eq() {
    local expected="$1"
    local actual="$2"
    local msg="${3:-Values should be equal}"
    if [[ "$expected" == "$actual" ]]; then
        return 0
    fi
    log_err "ASSERT_EQ FAILED ($msg): expected='$expected' actual='$actual'"
    return 1
}

assert_ne() {
    local unexpected="$1"
    local actual="$2"
    local msg="${3:-Values should differ}"
    if [[ "$unexpected" != "$actual" ]]; then
        return 0
    fi
    log_err "ASSERT_NE FAILED ($msg): unexpected='$unexpected' actual='$actual'"
    return 1
}

assert_contains() {
    local haystack="$1"
    local needle="$2"
    local msg="${3:-Output should contain substring}"
    if printf '%s' "$haystack" | grep -Fq -- "$needle"; then
        return 0
    fi
    log_err "ASSERT_CONTAINS FAILED ($msg): needle='$needle' not found"
    return 1
}

assert_not_contains() {
    local haystack="$1"
    local needle="$2"
    local msg="${3:-Output should not contain substring}"
    if ! printf '%s' "$haystack" | grep -Fq -- "$needle"; then
        return 0
    fi
    log_err "ASSERT_NOT_CONTAINS FAILED ($msg): unexpected needle='$needle' found"
    return 1
}

record_result() {
    local test_id="$1"
    local status="$2"
    local message="$3"
    local channel="${4:-scripts/e2e}"

    ensure_log_dir
    local clean_msg
    clean_msg="$(printf '%s' "$message" | tr '\t\n\r\000' '    ')"
    printf '%s\t%s\t%s\t%s\t%s\n' "$test_id" "$status" "$channel" "$clean_msg" "$(_e2e_ts)" >> "$E2E_RESULTS_FILE"

    case "$status" in
        PASS)
            E2E_PASS_COUNT=$((E2E_PASS_COUNT + 1))
            printf '  [PASS] %-12s %s\n' "$test_id" "$clean_msg"
            ;;
        FAIL)
            E2E_FAIL_COUNT=$((E2E_FAIL_COUNT + 1))
            printf '  [FAIL] %-12s %s\n' "$test_id" "$clean_msg" >&2
            ;;
        SKIP)
            E2E_SKIP_COUNT=$((E2E_SKIP_COUNT + 1))
            printf '  [SKIP] %-12s %s\n' "$test_id" "$clean_msg"
            ;;
        *)
            log_warn "Unknown status '$status' for $test_id"
            ;;
    esac
}

print_suite_summary() {
    local suite_name="$1"
    printf '\n=== %s Summary ===\n' "$suite_name"
    printf 'PASS: %d | FAIL: %d | SKIP: %d\n' "$E2E_PASS_COUNT" "$E2E_FAIL_COUNT" "$E2E_SKIP_COUNT"
    [[ "$E2E_FAIL_COUNT" -eq 0 ]]
}
