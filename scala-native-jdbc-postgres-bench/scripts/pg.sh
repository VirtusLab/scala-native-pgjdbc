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
#   ssl = on (self-signed cert)       SSL benchmarks; clients that do not ask for SSL get none
#                                      (the benchmarks connect with sslmode=disable unless they measure SSL)
# Authentication over TCP (pg_hba.conf is rewritten on every start, see ensure_config):
#   test / test          scram-sha-256, like the test server (the default benchmark user)
#   bench_md5 / test     md5           connection benchmarks: md5 authentication
#   bench_trust          trust         connection benchmarks: no authentication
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

# Settings and auth that must hold on every start, also for data directories created before they existed:
# the SSL certificate, ssl = on, and pg_hba.conf.
ensure_config() {
  if [ ! -f "$DATA/server.key" ]; then
    openssl req -new -x509 -days 3650 -nodes -subj "/CN=localhost" \
      -keyout "$DATA/server.key" -out "$DATA/server.crt" >/dev/null 2>&1
    chmod 600 "$DATA/server.key"
  fi
  grep -q "^ssl = on" "$DATA/postgresql.conf" || echo "ssl = on" >>"$DATA/postgresql.conf"
  cat >"$DATA/pg_hba.conf" <<HBA
# Managed by scala-native-jdbc-postgres-bench/scripts/pg.sh: rewritten on every start.
local all all                 trust
host  all bench_trust 127.0.0.1/32 trust
host  all bench_trust ::1/128      trust
host  all bench_md5   127.0.0.1/32 md5
host  all bench_md5   ::1/128      md5
host  all all         127.0.0.1/32 scram-sha-256
host  all all         ::1/128      scram-sha-256
HBA
}

# The connection-benchmark roles. bench_md5's password is stored as an md5 hash ('md5' || md5(password || user)),
# whatever password_encryption says.
ensure_roles() {
  "$PG_BIN/psql" -h /tmp -p "$PORT" -U test postgres -q <<'SQL'
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'bench_trust') THEN CREATE ROLE bench_trust LOGIN; END IF;
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'bench_md5') THEN
    EXECUTE 'CREATE ROLE bench_md5 LOGIN PASSWORD ' || quote_literal('md5' || md5('test' || 'bench_md5'));
  END IF;
END $$;
SQL
}

ensure_db() {
  "$PG_BIN/psql" -h /tmp -p "$PORT" -U test postgres -tAc "select 1 from pg_database where datname = 'test'" | grep -q 1 ||
    "$PG_BIN/createdb" -h /tmp -p "$PORT" -U test test
}

case "${1:-}" in
  start)
    init
    ensure_config
    if "$PG_BIN/pg_ctl" -D "$DATA" status >/dev/null 2>&1; then
      # pick up pg_hba.conf changes; a first-time `ssl = on` needs a restart
      if [ "$("$PG_BIN/psql" -h /tmp -p "$PORT" -U test postgres -tAc 'show ssl')" != "on" ]; then
        "$PG_BIN/pg_ctl" -D "$DATA" -l "$DATA/server.log" -w restart >/dev/null && echo "restarted on $PORT"
      else
        "$PG_BIN/pg_ctl" -D "$DATA" reload >/dev/null && echo "already running on $PORT"
      fi
    else "$PG_BIN/pg_ctl" -D "$DATA" -l "$DATA/server.log" -w start >/dev/null && echo "started on $PORT"; fi
    ensure_db
    ensure_roles ;;
  stop) "$PG_BIN/pg_ctl" -D "$DATA" -w stop ;;
  status) "$PG_BIN/pg_ctl" -D "$DATA" status ;;
  psql) shift; "$PG_BIN/psql" -h /tmp -p "$PORT" -U test test "$@" ;;
  *) echo "usage: $0 start|stop|status|psql [args]" >&2; exit 2 ;;
esac
