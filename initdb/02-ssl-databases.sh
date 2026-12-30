#!/bin/bash
# Databases for pgjdbc's SSL tests (SslTests and friends), as pgjdbc's docker/postgres-server creates
# them: each with the sslinfo extension, whose ssl_is_used() the tests call.
set -e
for db in hostdb hostssldb hostnossldb certdb hostsslcertdb; do
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" -c "CREATE DATABASE $db"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$db" -c "CREATE EXTENSION sslinfo"
done
