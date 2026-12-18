#!/usr/bin/env bash
set -euo pipefail
[[ "$1" == seed || "$1" == restore ]]
[[ "$GITHUB_ACTIONS" == true ]]
export MYSQL_PWD=root
sudo systemctl start mysql
mysql -uroot -e 'CREATE DATABASE aicm_restore'
if [[ "$1" == restore ]]; then
  [[ "$(cat fixture/host)" != "$(cat /proc/sys/kernel/random/boot_id)" ]]
  (cd fixture && sha256sum --check dump.sha256)
  mysql -uroot aicm_restore < fixture/backup.sql
fi
export DB_USERNAME=root DB_PASSWORD=root
export DB_URL='jdbc:mysql://127.0.0.1:3306/aicm_restore?allowPublicKeyRetrieval=true&useSSL=false&serverTimezone=Asia/Shanghai&characterEncoding=UTF-8'
java -jar fixture/app.jar --server.address=127.0.0.1 --server.port=18080 > app.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
if ! python3 scripts/restore-acceptance.py "$1"; then
  tail -n 35 app.log
  exit 1
fi
if [[ "$1" == seed ]]; then
  cat /proc/sys/kernel/random/boot_id > fixture/host
  mysqldump -uroot --hex-blob --single-transaction --no-tablespaces --set-gtid-purged=OFF --skip-add-drop-table aicm_restore > fixture/backup.sql
  (cd fixture && sha256sum backup.sql > dump.sha256)
else
  node scripts/restore-browser.mjs
fi
