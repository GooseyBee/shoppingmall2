#!/bin/bash
# DB 계정 나누기(5-7, 조건 259·263). docker compose up -d 뒤에 한 번 실행한다. 여러 번 실행해도 된다.
#   shop          평소 서버. 표마다 권한을 받는다(서버가 켜질 때 TableGrants가 줌). 기록 표 2개는 더하기·보기만
#   shop_migrate  서버가 켜질 때 Flyway가 표를 만들고 shop에게 권한을 줌
#   shop_cleaner  매일 새벽 보관 기한이 지난 기록 삭제만
set -euo pipefail
cd "$(dirname "$0")/.."
DB=${1:-shoppingmall}
touch .env && chmod 600 .env
for k in DB_MIGRATE_PASSWORD DB_CLEANER_PASSWORD; do
  grep -q "^$k=." .env || { [ -z "$(tail -c1 .env)" ] || echo >> .env; echo "$k=$(openssl rand -hex 24)" >> .env; echo "$k 를 .env에 만들었습니다"; }
done
set -a; . ./.env; set +a
for v in "$DB_PASSWORD" "$DB_MIGRATE_PASSWORD" "$DB_CLEANER_PASSWORD"; do
  case "$v" in *[\'\\]*) echo "DB 비밀번호에 ' 나 \\ 를 쓸 수 없습니다"; exit 1;; esac
done
docker exec -i -e MYSQL_PWD="$DB_ROOT_PASSWORD" shoppingmall2-impl-mysql mysql -uroot <<SQL
CREATE USER IF NOT EXISTS 'shop'@'%' IDENTIFIED BY '$DB_PASSWORD';
CREATE USER IF NOT EXISTS 'shop_migrate'@'%' IDENTIFIED BY '$DB_MIGRATE_PASSWORD';
CREATE USER IF NOT EXISTS 'shop_cleaner'@'%' IDENTIFIED BY '$DB_CLEANER_PASSWORD';
ALTER USER 'shop_migrate'@'%' IDENTIFIED BY '$DB_MIGRATE_PASSWORD';
ALTER USER 'shop_cleaner'@'%' IDENTIFIED BY '$DB_CLEANER_PASSWORD';
GRANT ALL PRIVILEGES ON \`$DB\`.* TO 'shop_migrate'@'%' WITH GRANT OPTION;
REVOKE IF EXISTS ALL PRIVILEGES ON \`$DB\`.* FROM 'shop'@'%' IGNORE UNKNOWN USER;
SQL
echo "DB 계정 준비 끝: $DB"
