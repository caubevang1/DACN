#!/bin/bash
# Tạo hai role đăng nhập cho API Server và Worker trước khi Flyway chạy V1.
# Chạy một lần khi container PostgreSQL khởi tạo dữ liệu lần đầu (docker-entrypoint-initdb.d).
# Mật khẩu lấy từ biến môi trường, xem .env.example.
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
