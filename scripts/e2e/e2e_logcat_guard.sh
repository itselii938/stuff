#!/usr/bin/env bash
# Logcat crash & ANR guard for Stuff (com.yilai.stuff) E2E runs.
# Usage:
#   e2e_logcat_guard.sh start <log_file> [pid_file] [--no-clear] [--serial <id>]
#   e2e_logcat_guard.sh stop  <pid_file> [log_file]
#   e2e_logcat_guard.sh scan  <log_file>

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/adb_common.sh
source "$SCRIPT_DIR/lib/adb_common.sh"

usage() {
    cat <<'EOF'
Usage:
  e2e_logcat_guard.sh start <log_file> [pid_file] [--no-clear] [--serial <id>]
  e2e_logcat_guard.sh stop  <pid_file> [log_file]
  e2e_logcat_guard.sh scan  <log_file>

Fatal scan scope (com.yilai.stuff, :iso_*, com.eli.*):
  - FATAL EXCEPTION followed by Process: com.yilai.stuff / com.eli.*
  - AndroidRuntime.*(com.yilai.stuff|com.eli.*)
  - ANR in (com.yilai.stuff|com.eli.*)
  - App-side SecurityException (excluding UID 2000 shell non-exported denials)
EOF
}

cmd_start() {
    local log_file=""
    local pid_file=""
    local clear_buffer=1
    local serial=""

    while [[ $# -gt 0 ]]; do
        case "$1" in
            --no-clear)
                clear_buffer=0
                shift
                ;;
            --serial)
                require_arg_val "--serial" "$#" "${2:-}"
                serial="$2"
                shift 2
                ;;
            -h|--help)
                usage
                return 0
                ;;
            -*)
                log_err "Unknown option for start: $1"
                return 2
                ;;
            *)
                if [[ -z "$log_file" ]]; then
                    log_file="$1"
                elif [[ -z "$pid_file" ]]; then
                    pid_file="$1"
                else
                    log_err "Unexpected extra argument: $1"
                    return 2
                fi
                shift
                ;;
        esac
    done

    if [[ -z "$log_file" ]]; then
        log_err "start requires <log_file>"
        return 2
    fi
    [[ -z "$pid_file" ]] && pid_file="${log_file}.pid"

    mkdir -p "$(dirname "$log_file")" "$(dirname "$pid_file")"
    select_adb_device "$serial"
    E2E_ADB_SERIAL="${ANDROID_SERIAL:-}"

    if [[ "$E2E_DRY_RUN" == "1" ]]; then
        log_info "[DRY-RUN] Would start logcat guard -> $log_file (pid: $pid_file)"
        printf '0\n' > "$pid_file"
        : > "$log_file"
        return 0
    fi

    if [[ "$clear_buffer" -eq 1 ]]; then
        adb_cmd logcat -c >/dev/null 2>&1 || true
    fi

    local adb_bin
    adb_bin="$(command -v adb)"
    local adb_cmd_arr=("$adb_bin")
    if [[ -n "$E2E_ADB_SERIAL" ]]; then
        adb_cmd_arr+=(-s "$E2E_ADB_SERIAL")
    fi
    adb_cmd_arr+=(logcat -v threadtime)

    : > "$log_file"
    # Background the external adb binary directly (never a shell function) so $! is the adb PID.
    "${adb_cmd_arr[@]}" > "$log_file" 2>&1 &
    local bg_pid=$!
    printf '%s\n' "$bg_pid" > "$pid_file"
    sleep 0.3

    if ! kill -0 "$bg_pid" 2>/dev/null; then
        log_err "Failed to start logcat background capture (pid $bg_pid)"
        rm -f "$pid_file"
        return 1
    fi

    log_info "Logcat guard started (pid=$bg_pid, log=$log_file)"
    return 0
}

cmd_scan() {
    local log_file="${1:-}"
    if [[ -z "$log_file" ]]; then
        log_err "scan requires <log_file>"
        return 2
    fi
    if [[ ! -f "$log_file" || ! -r "$log_file" ]]; then
        log_err "Logcat file missing or unreadable: $log_file"
        return 1
    fi

    local matches="" scan_rc=0
    matches="$(awk '
        BEGIN {
            app_re = "(com\\.yilai\\.stuff(:iso_[A-Za-z0-9_]+)?|com\\.eli\\.[A-Za-z0-9_.]+)"
            fatal_pending = 0
            fatal_line = 0
            fatal_text = ""
            sec_pending = 0
            sec_line = 0
            sec_text = ""
            hits = 0
        }
        {
            line = $0
            sub(/\r$/, "", line)

            if (fatal_pending && NR > fatal_line + 6) {
                fatal_pending = 0
            }
            if (sec_pending && NR > sec_line + 12) {
                sec_pending = 0
            }

            # Exclude expected T2-F03-02 UID 2000 shell Permission Denial / non-exported checks
            if (line ~ /not exported from uid/ || (line ~ /Permission Denial:/ && line ~ /uid=2000/)) {
                sec_pending = 0
                next
            }

            # Resolve pending FATAL EXCEPTION block via Process: line
            if (fatal_pending) {
                if (line ~ ("Process:[[:space:]]*" app_re "([[:space:],]|$)")) {
                    hits++
                    printf "%d: %s\n%d: %s\n", fatal_line, fatal_text, NR, line
                    fatal_pending = 0
                    next
                } else if (line ~ /Process:[[:space:]]*[^[:space:]]+/) {
                    fatal_pending = 0
                }
            }

            # Resolve pending SecurityException stacktrace block
            if (sec_pending) {
                if (line ~ ("([[:space:]]at[[:space:]]+|Caused by:.*|Process:[[:space:]]*)" app_re)) {
                    hits++
                    printf "%d: %s\n%d: %s\n", sec_line, sec_text, NR, line
                    sec_pending = 0
                    next
                } else if (line ~ /Process:[[:space:]]*[^[:space:]]+/ || line ~ /FATAL EXCEPTION/) {
                    sec_pending = 0
                }
            }

            # Direct single-line matches scoped to Stuff / mini-apps
            if (line ~ ("FATAL EXCEPTION.*" app_re)) {
                hits++
                printf "%d: %s\n", NR, line
                next
            }
            if (line ~ ("AndroidRuntime:.*" app_re)) {
                hits++
                printf "%d: %s\n", NR, line
                next
            }
            if (line ~ ("ANR in[[:space:]]+" app_re "([[:space:],(]|$)")) {
                hits++
                printf "%d: %s\n", NR, line
                next
            }
            if (line ~ ("SecurityException.*" app_re) || line ~ (app_re ".*SecurityException")) {
                hits++
                printf "%d: %s\n", NR, line
                next
            }

            # Start pending multi-line blocks
            if (line ~ /FATAL EXCEPTION/) {
                fatal_pending = 1
                fatal_line = NR
                fatal_text = line
                next
            }
            if (line ~ /SecurityException/) {
                sec_pending = 1
                sec_line = NR
                sec_text = line
                next
            }
        }
        END {
            if (hits > 0) {
                exit 1
            }
            exit 0
        }
    ' "$log_file")" || scan_rc=$?

    if [[ "$scan_rc" -ne 0 || -n "$matches" ]]; then
        local count
        count="$(printf '%s\n' "$matches" | grep -c . || true)"
        log_err "Logcat guard detected fatal app match(es) in $log_file ($count lines):"
        printf '%s\n' "$matches" | head -n 30 >&2
        return 1
    fi

    local total_lines
    total_lines="$(wc -l < "$log_file" | tr -d ' ')"
    log_info "Logcat guard clean: 0 fatal matches across $total_lines lines ($log_file)"
    return 0
}

cmd_stop() {
    local pid_file="${1:-}"
    local log_file="${2:-}"

    if [[ -z "$pid_file" ]]; then
        log_err "stop requires <pid_file>"
        return 2
    fi

    if [[ -z "$log_file" ]]; then
        if [[ "$pid_file" == *.pid ]]; then
            log_file="${pid_file%.pid}"
        fi
    fi

    local stop_rc=0
    if [[ -f "$pid_file" ]]; then
        local bg_pid
        bg_pid="$(tr -d ' \n\r' < "$pid_file")"
        if [[ -n "$bg_pid" && "$bg_pid" != "0" ]] && kill -0 "$bg_pid" 2>/dev/null; then
            kill "$bg_pid" 2>/dev/null || true
            local wait_i=0
            while kill -0 "$bg_pid" 2>/dev/null && [[ "$wait_i" -lt 10 ]]; do
                sleep 0.1
                wait_i=$((wait_i + 1))
            done
            if kill -0 "$bg_pid" 2>/dev/null; then
                kill -9 "$bg_pid" 2>/dev/null || true
                sleep 0.2
            fi
            wait "$bg_pid" 2>/dev/null || true
            if kill -0 "$bg_pid" 2>/dev/null; then
                log_err "Failed to terminate logcat process (pid=$bg_pid)"
                stop_rc=1
            fi
        fi
        rm -f "$pid_file"
        log_info "Logcat guard stopped (pid=${bg_pid:-unknown})"
    else
        log_warn "PID file not found: $pid_file"
    fi

    if [[ -z "$log_file" || ! -f "$log_file" || ! -r "$log_file" ]]; then
        log_err "Logcat file missing or unreadable during stop: '${log_file:-<empty>}'"
        return 1
    fi

    cmd_scan "$log_file" || return $?
    return "$stop_rc"
}

main() {
    local subcmd="${1:-}"
    if [[ -z "$subcmd" ]]; then
        usage
        return 2
    fi
    shift

    case "$subcmd" in
        start) cmd_start "$@" ;;
        stop) cmd_stop "$@" ;;
        scan) cmd_scan "$@" ;;
        -h|--help) usage ;;
        *)
            log_err "Unknown subcommand: $subcmd"
            usage
            return 2
            ;;
    esac
}

main "$@"
