#!/usr/bin/env bash
# The benchmark PostgreSQL server: Homebrew postgresql@16, run natively on the host (no Docker VM in the path),
# separate from the Docker test server. Data lives in scala-native-jdbc-postgres-bench/target/pgdata (ignored).
#
#   scripts/pg.sh start | stop | status | psql [args]
#
# Settings that differ from the defaults, and why:
#   port 5440, localhost only        does not clash with the Docker test server (5432-5434)
#   synchronous_commit = off         write benchmarks measure the driver, not the disk's fsync latency
#   max_connections = 200            concurrency benchmarks (up to 16 threads, plus pools)
#   max_prepared_transactions = 64   XA benchmarks, as on the test server
#   shared_buffers = 512MB           the benchmark tables stay in memory
#   unix_socket_directories = /tmp   a socket under the project exceeds macOS's 103-byte socket path limit
# Authentication: scram-sha-256 over TCP (user test / password test), like the test server.
set -euo pipefail
PG_BIN="${PG_BIN:-/opt/homebrew/opt/postgresql@16/bin}"
HERE="$(cd "$(dirname "$0")/.." && pwd)"
DATA="$HERE/target/pgdata"
PORT="${BENCH_PG_PORT:-5440}"

init() {
  [ -f "$DATA/PG_VERSION" ] && return
  mkdir -p "$DATA"
  local pw; pw="$(mktemp)"; echo test > "$pw"
  "$PG_BIN/initdb" -D "$DATA" -U test --pwfile="$pw" --auth-local=trust --auth-host=scram-sha-256 \
    --encoding=UTF8 --locale=C >/dev/null
  rm "$pw"
  cat >>"$DATA/postgresql.conf" <<CONF
port = $PORT
listen_addresses = 'localhost'
unix_socket_directories = '/tmp'
synchronous_commit = off
max_connections = 200
max_prepared_transactions = 64
shared_buffers = 512MB
CONF
}

ensure_db() {
  "$PG_BIN/psql" -h /tmp -p "$PORT" -U test postgres -tAc "select 1 from pg_database where datname = 'test'" | grep -q 1 ||
    "$PG_BIN/createdb" -h /tmp -p "$PORT" -U test test
}

case "${1:-}" in
  start)
    init
    if "$PG_BIN/pg_ctl" -D "$DATA" status >/dev/null 2>&1; then echo "already running on $PORT"
    else "$PG_BIN/pg_ctl" -D "$DATA" -l "$DATA/server.log" -w start >/dev/null && echo "started on $PORT"; fi
    ensure_db ;;
  stop) "$PG_BIN/pg_ctl" -D "$DATA" -w stop ;;
  status) "$PG_BIN/pg_ctl" -D "$DATA" status ;;
  psql) shift; "$PG_BIN/psql" -h /tmp -p "$PORT" -U test test "$@" ;;
  *) echo "usage: $0 start|stop|status|psql [args]" >&2; exit 2 ;;
esac
