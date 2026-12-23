#!/usr/bin/env bash
# Linux only: runs a command (normally bench.sh) with CPU frequency scaling fixed, and restores the previous
# settings when it ends: on success, on failure, on Ctrl-C and on SIGTERM/SIGHUP. Needs sudo.
#
#   scripts/tuned.sh scripts/bench.sh --gc "immix commix"
#   scripts/tuned.sh --restore     restore the saved settings by hand, e.g. after a kill -9 or a crash
#   scripts/tuned.sh --status      print the current settings
#
# What it changes for the duration of the command:
#   scaling_governor = performance on every CPU   no ramp-up delay after idle periods (between forks, during I/O)
#   cpufreq boost = 0                             no turbo: the clock no longer depends on temperature and on how
#                                                 many cores are busy, so long sessions do not drift as the
#                                                 machine warms up
# The previous settings are saved to target/tuned-saved before anything changes and that file is removed once they
# are restored; while it exists (an earlier run did not restore), a new run refuses to start. A reboot also resets
# both settings. Results are comparable only between sessions with the same settings; bench.sh records both.
set -uo pipefail
[ "$(uname -s)" = Linux ] || { echo "tuned.sh is for Linux" >&2; exit 2; }
HERE="$(cd "$(dirname "$0")/.." && pwd)"
SAVED="$HERE/target/tuned-saved"
CPU=/sys/devices/system/cpu
BOOST="$CPU/cpufreq/boost"

status() {
  echo "governors: $(cat "$CPU"/cpu[0-9]*/cpufreq/scaling_governor | sort | uniq -c | xargs)"
  echo "boost: $(cat "$BOOST" 2>/dev/null || echo n/a)"
}

# writes "<path> <value>" lines from the saved file back; returns non-zero if any write failed
restore() {
  [ -f "$SAVED" ] || return 0
  local failed=0 path value
  while read -r path value; do
    echo "$value" | sudo tee "$path" >/dev/null || failed=1
  done < "$SAVED"
  if [ "$failed" -eq 0 ]; then
    rm -f "$SAVED"
    echo "tuned.sh: restored ($(status | xargs))" >&2
  else
    echo "tuned.sh: RESTORE FAILED, saved settings kept in $SAVED; run $0 --restore" >&2
    return 1
  fi
}

case "${1:-}" in
  --restore) restore; status; exit ;;
  --status) status; exit ;;
  "") echo "usage: $0 <command> [args...] | --restore | --status" >&2; exit 2 ;;
esac

if [ -f "$SAVED" ]; then
  echo "tuned.sh: $SAVED exists (an earlier run did not restore); run $0 --restore first" >&2
  exit 1
fi
mkdir -p "$(dirname "$SAVED")"
{
  for g in "$CPU"/cpu[0-9]*/cpufreq/scaling_governor; do echo "$g $(cat "$g")"; done
  if [ -f "$BOOST" ]; then echo "$BOOST $(cat "$BOOST")"; fi
} > "$SAVED.tmp" && mv "$SAVED.tmp" "$SAVED"

# From here on, every exit path restores. The command runs in the foreground, so Ctrl-C reaches it (and its
# children) directly, and bash runs the EXIT trap once it has ended.
trap 'restore' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
trap 'exit 129' HUP

ok=1
for g in "$CPU"/cpu[0-9]*/cpufreq/scaling_governor; do echo performance | sudo tee "$g" >/dev/null || ok=0; done
if [ -f "$BOOST" ]; then echo 0 | sudo tee "$BOOST" >/dev/null || ok=0; fi
[ "$ok" -eq 1 ] || { echo "tuned.sh: could not apply the settings" >&2; exit 1; }
echo "tuned.sh: applied ($(status | xargs))" >&2

"$@"
