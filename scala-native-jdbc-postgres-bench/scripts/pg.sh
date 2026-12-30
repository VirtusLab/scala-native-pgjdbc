#!/usr/bin/env bash
# The benchmark PostgreSQL server, PostgreSQL 16, separate from the Docker test server. Data lives in
# scala-native-jdbc-postgres-bench/target/pgdata (ignored).
#   macOS: Homebrew postgresql@16, run natively on the host (Docker would put a VM in the path).
#   Linux: the postgres:16 image's binaries in a container with host networking (no VM, no NAT: the same
#          loopback as a native server), running as the calling user, with the data directory and /tmp mounted
#          at the same paths. PG_BIN set to a directory of PostgreSQL 16 binaries runs those instead.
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
HERE="$(cd "$(dirname "$0")/.." && pwd)"
DATA="$HERE/target/pgdata"
PORT="${BENCH_PG_PORT:-5440}"
if [ -z "${PG_BIN:-}" ] && [ "$(uname -s)" = Darwin ]; then PG_BIN=/opt/homebrew/opt/postgresql@16/bin; fi
PG_BIN="${PG_BIN:-}"
CONTAINER=scala-native-jdbc-bench-pg
PG_IMAGE="${BENCH_PG_IMAGE:-postgres:16}"

# Runs a PostgreSQL tool (initdb, pg_ctl, psql, createdb): from PG_BIN, or in the container.
pgtool() {
  local tool="$1"; shift
  if [ -n "$PG_BIN" ]; then "$PG_BIN/$tool" "$@"
  else docker exec -i "$CONTAINER" "/usr/lib/postgresql/16/bin/$tool" "$@"; fi
}

# Linux without PG_BIN: a long-lived container (tini as PID 1 reaps the server's children); pg_ctl starts the
# server inside it. /etc/passwd is mounted so the server can look up the calling user, as initdb requires.
ensure_container() {
  [ -n "$PG_BIN" ] && return
  [ "$(docker inspect -f '{{.State.Running}}' "$CONTAINER" 2>/dev/null)" = true ] && return
  docker rm -f "$CONTAINER" >/dev/null 2>&1 || true
  mkdir -p "$DATA"
  docker run -d --init --name "$CONTAINER" --network host --user "$(id -u):$(id -g)" \
    -v /etc/passwd:/etc/passwd:ro -v /etc/group:/etc/group:ro -v "$DATA:$DATA" -v /tmp:/tmp \
    --entrypoint sleep "$PG_IMAGE" infinity >/dev/null
}

init() {
  [ -f "$DATA/PG_VERSION" ] && return
  mkdir -p "$DATA"
  local pw; pw="$(mktemp /tmp/bench-pw.XXXXXX)"; echo test > "$pw"
  pgtool initdb -D "$DATA" -U test --pwfile="$pw" --auth-local=trust --auth-host=scram-sha-256 \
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
  pgtool psql -h /tmp -p "$PORT" -U test postgres -q <<'SQL'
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
  pgtool psql -h /tmp -p "$PORT" -U test postgres -tAc "select 1 from pg_database where datname = 'test'" | grep -q 1 ||
    pgtool createdb -h /tmp -p "$PORT" -U test test
}

case "${1:-}" in
  start)
    ensure_container
    init
    ensure_config
    if pgtool pg_ctl -D "$DATA" status >/dev/null 2>&1; then
      # pick up pg_hba.conf changes; a first-time `ssl = on` needs a restart
      if [ "$(pgtool psql -h /tmp -p "$PORT" -U test postgres -tAc 'show ssl')" != "on" ]; then
        pgtool pg_ctl -D "$DATA" -l "$DATA/server.log" -w restart >/dev/null && echo "restarted on $PORT"
      else
        pgtool pg_ctl -D "$DATA" reload >/dev/null && echo "already running on $PORT"
      fi
    else pgtool pg_ctl -D "$DATA" -l "$DATA/server.log" -w start >/dev/null && echo "started on $PORT"; fi
    ensure_db
    ensure_roles ;;
  stop) pgtool pg_ctl -D "$DATA" -w stop; if [ -z "$PG_BIN" ]; then docker rm -f "$CONTAINER" >/dev/null; fi ;;
  status) pgtool pg_ctl -D "$DATA" status ;;
  psql) shift; pgtool psql -h /tmp -p "$PORT" -U test test "$@" ;;
  *) echo "usage: $0 start|stop|status|psql [args]" >&2; exit 2 ;;
esac
