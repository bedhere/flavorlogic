#!/bin/bash
# Offline restore: gzip -dc BACKUP | /opt/flavorlogic/tools/mysql/bin/mysql --defaults-file=/etc/flavorlogic/root.cnf flavor_logic
set -euo pipefail
umask 077
dest=/var/backups/flavorlogic
install -dm700 "$dest"
file="$dest/food-$(date -u +%Y%m%dT%H%M%SZ)-$$.sql.gz"
/opt/flavorlogic/tools/mysql/bin/mysqldump --defaults-file=/etc/flavorlogic/root.cnf \
  --default-character-set=utf8mb4 --single-transaction --quick --skip-lock-tables \
  --set-gtid-purged=OFF --no-tablespaces --hex-blob --routines --triggers --events flavor_logic \
  | gzip -6 > "$file.part"
gzip -t "$file.part"
mv -T "$file.part" "$file"
sha256sum "$file" > "$file.sha256"
printf 'Backup verified: %s\n' "$file"
