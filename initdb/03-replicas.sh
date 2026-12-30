#!/bin/bash
# Two streaming replicas (hot standbys) on ports 5433/5434 in the same container, as pgjdbc's
# docker/postgres-server post-startup.sh does with CREATE_REPLICAS=yes (MultiHostsConnectionTests;
# pgjdbc's build.properties: secondaryServer1/2 = localhost:5433/5434).
# Differences from pgjdbc: the superuser "test" (POSTGRES_USER) replicates over the Unix socket instead
# of a per-replica REPLICATION user nothing else uses. max_prepared_transactions is set as pgjdbc does:
# a hot standby refuses to start with a lower value than the primary's (64, docker-compose.yml), and
# pg_basebackup does not copy the primary's command-line options.
# The standbys live in /tmp and are started only here: `docker compose restart` loses them (the suite
# then skips); recreate the container with `docker compose up -d --force-recreate --renew-anon-volumes` (a fresh data directory, so initdb runs again).
set -e
create_replica () {
  local name="$1" port="$2"
  local full_name="replica_${name}" dir="/tmp/replica_${name}"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<SQL
checkpoint;
SELECT pg_drop_replication_slot(slot_name) FROM pg_replication_slots WHERE slot_name = '${full_name}';
SELECT * FROM pg_create_physical_replication_slot('${full_name}');
SQL
  pg_basebackup -U "$POSTGRES_USER" -D "$dir" -S "$full_name" -X stream -P -Fp -R
  cat >>"$dir/postgresql.conf" <<CONF
port = ${port}
max_prepared_transactions = 64
hba_file = '/home/certdir/pg_hba.conf'
log_line_prefix = 'REPLICA<${name}>: %m [%p]'
CONF
  pg_ctl start -D "$dir" -l "$dir/server.log"
}
create_replica one 5433
create_replica two 5434
