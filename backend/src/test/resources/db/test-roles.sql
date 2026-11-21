-- Giống deploy/db/00_roles.sh, dùng cho Testcontainers
CREATE ROLE musicbox_api LOGIN PASSWORD 'api_dev';
CREATE ROLE musicbox_worker LOGIN PASSWORD 'worker_dev';
