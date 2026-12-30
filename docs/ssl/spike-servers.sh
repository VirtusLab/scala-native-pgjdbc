#!/usr/bin/env bash
# Starts the throwaway SSL servers the SSL spikes ran against (docs/SSL.md section 9):
#   snjdbc-ssl-spike    postgres:16 on localhost:5433
#   snjdbc-ssl17-spike  postgres:17 on localhost:5435 (direct SSL negotiation needs 17+)
# Configured like pgjdbc's docker/postgres-server: ssl=on with vendor/pgjdbc/certdir/server, pgjdbc's
# pg_hba.conf (plus a local trust line so the init script can run as POSTGRES_USER), and the five SSL test
# databases with the sslinfo extension. Files are copied in with `docker cp` because Colima does not share
# temp directories with its VM. Remove with: docker rm -f snjdbc-ssl-spike snjdbc-ssl17-spike
set -euo pipefail
repo="$(cd "$(dirname "$0")/../.." && pwd)"
work="$(mktemp -d)"
mkdir -p "$work/certs" "$work/initdb"
cp "$repo"/vendor/pgjdbc/certdir/server/* "$work/certs/"
printf '\nlocal   all         all                               trust\n' >> "$work/certs/pg_hba.conf"
cat > "$work/initdb/10-ssl-dbs.sh" <<'INIT'
#!/bin/bash
set -e
for db in hostdb hostssldb hostnossldb certdb hostsslcertdb; do
  psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres -c "create database $db"
  psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d $db -c "create extension sslinfo"
done
INIT
chmod +x "$work/initdb/10-ssl-dbs.sh"
start() { # name image port
  docker create --name "$1" -p "$3:5432" -e POSTGRES_USER=test -e POSTGRES_PASSWORD=test -e POSTGRES_DB=test "$2" \
    bash -c 'mkdir -p /ssl && cp /certs/* /ssl/ && chown -R postgres:postgres /ssl && chmod 600 /ssl/* && exec docker-entrypoint.sh postgres -c ssl=on -c ssl_cert_file=/ssl/server.crt -c ssl_key_file=/ssl/server.key -c ssl_ca_file=/ssl/root.crt -c hba_file=/ssl/pg_hba.conf' >/dev/null
  docker cp "$work/certs" "$1:/certs"
  docker cp "$work/initdb/." "$1:/docker-entrypoint-initdb.d/"
  docker start "$1" >/dev/null
}
start snjdbc-ssl-spike postgres:16 5433
start snjdbc-ssl17-spike postgres:17 5435
echo "started; wait for 'ready to accept connections' twice in: docker logs snjdbc-ssl-spike"
