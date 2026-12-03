-- Same as deploy/db/00_roles.sh, for Testcontainers
CREATE ROLE musicbox_api LOGIN PASSWORD 'api_dev';
CREATE ROLE musicbox_worker LOGIN PASSWORD 'worker_dev';
