#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
docker compose version
docker info --format '{{.OSType}}'
if [[ ! -e .env ]]; then
  umask 077
  user_password=$(openssl rand -hex 32)
  root_password=$(openssl rand -hex 32)
  (set -C; printf 'MYSQL_PASSWORD=%s\nMYSQL_ROOT_PASSWORD=%s\n' "$user_password" "$root_password" > .env)
  echo 'Created .env for local MySQL. Keep this file private and retain it for restarts.'
fi
if grep -Eq '^MYSQL_(ROOT_)?PASSWORD=(change-me|change-root-password)[[:space:]]*$' .env; then
  echo 'Replace the example passwords in .env before starting.' >&2
  exit 1
fi
docker compose up -d --build --wait --wait-timeout 300
echo 'AICM is ready at http://127.0.0.1:8080/account'
