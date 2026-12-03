#!/bin/bash
# Creates the API and worker login roles before Flyway runs V1.
# Runs once when the PostgreSQL container initializes (docker-entrypoint-initdb.d).
# Passwords come from environment variables, see .env.example.
set -euo pipefail

: "${MUSICBOX_API_PASSWORD:?Thiếu MUSICBOX_API_PASSWORD}"
: "${MUSICBOX_WORKER_PASSWORD:?Thiếu MUSICBOX_WORKER_PASSWORD}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
     -v api_pw="$MUSICBOX_API_PASSWORD" -v worker_pw="$MUSICBOX_WORKER_PASSWORD" <<-'EOSQL'
    SELECT format('CREATE ROLE musicbox_api LOGIN PASSWORD %L', :'api_pw')
    WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'musicbox_api') \gexec
    SELECT format('CREATE ROLE musicbox_worker LOGIN PASSWORD %L', :'worker_pw')
    WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'musicbox_worker') \gexec
EOSQL
