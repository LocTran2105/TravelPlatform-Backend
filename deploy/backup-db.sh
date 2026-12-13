#!/usr/bin/env sh
# Sao luu CSDL moi ngay, giu 7 ban gan nhat. Cai lich (crontab -e):
#   30 3 * * * /home/ubuntu/TravelPlatform-Backend/deploy/backup-db.sh >> /home/ubuntu/backup.log 2>&1
set -eu
cd "$(dirname "$0")"
mkdir -p backups
FILE="backups/travel_platform_db-$(date +%Y%m%d-%H%M).sql.gz"
docker compose exec -T mysql sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --databases travel_platform_db --routines --triggers --single-transaction --set-gtid-purged=OFF' | gzip > "$FILE"
ls -1t backups/*.sql.gz | tail -n +8 | xargs -r rm --
echo "$(date '+%F %T') da sao luu $FILE"
