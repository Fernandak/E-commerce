#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
image='mysql:8.4.8@sha256:4fc4bca5a26c5aa2246a92779d238bc2d34f0373e65dc083d7b635b02780dd3d'
# Only a disposable, GitHub-hosted runner is supported. Never use a local/remote existing DB.
test "${GITHUB_ACTIONS:-}" = true
test "${RUNNER_ENVIRONMENT:-}" = github-hosted
docker pull "$image"
cid="$(docker run -d --pull never --network none --tmpfs /var/lib/mysql:rw,size=1024m   -e MYSQL_ALLOW_EMPTY_PASSWORD=yes "$image" --skip-networking)"
cleanup() { docker rm -f -v "$cid" >/dev/null 2>&1 || true; }
trap cleanup EXIT
test "$(docker inspect --format '{{.HostConfig.NetworkMode}}' "$cid")" = none
# No port publishing, host mounts or real credentials. Root is only available via the isolated socket.
ready=0
for i in $(seq 1 90); do
  if docker logs "$cid" 2>&1 | grep -F 'MySQL init process done' >/dev/null &&      docker exec "$cid" mysqladmin --protocol=socket -uroot ping >/dev/null 2>&1; then
    ready=1; break
  fi
  sleep 2
done
test "$ready" = 1
sql() { docker exec -i "$cid" mysql --protocol=socket -uroot --batch --skip-column-names --raw "$@"; }
sql -e 'SELECT VERSION(), @@skip_networking;'
test "$(sql -e 'SELECT @@skip_networking')" = 1
fixture="$root/migrations/mysql/test/compatible_fixture.sql"
migration="$root/migrations/mysql/V001__order_stock_contract.sql"
preflight="$root/migrations/mysql/00_preflight.sql"
new_schema() {
  local db="$1"
  sql -e "CREATE DATABASE $db"
  sql --database="$db" < "$fixture"
}
assert_eq() {
  local expected="$1" actual="$2"
  if [[ "$actual" != "$expected" ]]; then
    printf 'Assertion failed: expected %s, got %s\n' "$expected" "$actual" >&2
    exit 1
  fi
}
expect_failure() {
  local label="$1" pattern="$2"; shift 2
  local log
  if log=$("$@" 2>&1); then
    echo "Expected rejection: $label" >&2; exit 1
  fi
  if ! printf '%s\n' "$log" | grep -F "$pattern"; then
    printf 'Unexpected rejection: %s\n%s\n' "$label" "$log" >&2; exit 1
  fi
  echo "PASS $label"
}
untouched() {
  local db="$1"
  assert_eq 0 "$(sql -e "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA='$db' AND COLUMN_NAME IN ('request_key','request_fingerprint','recovery_attempt_at','stock_operation_id')")"
  assert_eq 0 "$(sql -e "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='$db' AND TABLE_NAME='stock_movement'")"
}
apply() { sql --database="$1" < "$migration"; }
new_schema ec_compatible
sql --database=ec_compatible < "$preflight"
apply ec_compatible
assert_eq '50:10:25.00:1,51:10:12.50:5' "$(sql --database=ec_compatible -e "SELECT GROUP_CONCAT(CONCAT(id_pedido,':',id_usuario,':',total_pedido,':',status_pedido) ORDER BY id_pedido) FROM pedido")"
assert_eq '80:50:25.00,81:51:12.50' "$(sql --database=ec_compatible -e "SELECT GROUP_CONCAT(CONCAT(id_detalhes_pedido,':',id_pedido,':',sub_total) ORDER BY id_detalhes_pedido) FROM detalhes_pedido")"
assert_eq 2 "$(sql --database=ec_compatible -e 'SELECT COUNT(*) FROM pedido WHERE request_key IS NULL AND request_fingerprint IS NULL AND recovery_attempt_at IS NULL')"
assert_eq 2 "$(sql --database=ec_compatible -e 'SELECT COUNT(*) FROM detalhes_pedido WHERE stock_operation_id IS NULL')"
assert_eq 3 "$(sql -e "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA='ec_compatible' AND DATA_TYPE='decimal' AND NUMERIC_PRECISION=19 AND NUMERIC_SCALE=2 AND COLUMN_NAME IN ('total_pedido','sub_total','valor_unitario')")"
assert_eq InnoDB "$(sql -e "SELECT ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA='ec_compatible' AND TABLE_NAME='stock_movement'")"
echo 'PASS compatible migration preserves legacy amounts and leaves keys null'
sql --database=ec_compatible -e "UPDATE pedido SET request_key='00000000-0000-0000-0000-000000000001' WHERE id_pedido=50"
expect_failure duplicate_owner_key 'Duplicate entry' sql --database=ec_compatible -e "UPDATE pedido SET request_key='00000000-0000-0000-0000-000000000001' WHERE id_pedido=51"
sql --database=ec_compatible -e "UPDATE pedido SET id_usuario=20,request_key='00000000-0000-0000-0000-000000000001' WHERE id_pedido=51"
echo 'PASS owner-scoped key uniqueness'
sql --database=ec_compatible -e "UPDATE detalhes_pedido SET stock_operation_id='00000000-0000-0000-0000-000000000002' WHERE id_detalhes_pedido=80"
expect_failure duplicate_line_key 'Duplicate entry' sql --database=ec_compatible -e "UPDATE detalhes_pedido SET stock_operation_id='00000000-0000-0000-0000-000000000002' WHERE id_detalhes_pedido=81"
sql --database=ec_compatible -e 'UPDATE produto SET estoque=estoque-10 WHERE id_produto=100 AND estoque>=10'
assert_eq 0 "$(sql --database=ec_compatible -e 'SELECT estoque FROM produto WHERE id_produto=100')"
expect_failure negative_stock 'ck_ec_stock_nonnegative' sql --database=ec_compatible -e 'UPDATE produto SET estoque=-1 WHERE id_produto=100'
sql --database=ec_compatible -e 'UPDATE produto SET estoque=10 WHERE id_produto=100'
sql --database=ec_compatible -e "START TRANSACTION; INSERT INTO stock_movement VALUES ('00000000-0000-0000-0000-000000000003',100,4,0); UPDATE produto SET estoque=estoque-4 WHERE id_produto=100 AND estoque>=4; UPDATE stock_movement SET result_status=204 WHERE operation_id='00000000-0000-0000-0000-000000000003'; ROLLBACK;"
assert_eq 10 "$(sql --database=ec_compatible -e 'SELECT estoque FROM produto WHERE id_produto=100')"
assert_eq 0 "$(sql --database=ec_compatible -e 'SELECT COUNT(*) FROM stock_movement')"
echo 'PASS transaction rollback preserves inventory and ledger'
expect_failure invalid_ledger_quantity 'ck_ec_movement_quantity' sql --database=ec_compatible -e "INSERT INTO stock_movement VALUES ('00000000-0000-0000-0000-000000000003',100,0,204)"
expect_failure invalid_ledger_status 'ck_ec_movement_status' sql --database=ec_compatible -e "INSERT INTO stock_movement VALUES ('00000000-0000-0000-0000-000000000003',100,4,999)"
expect_failure repeat_migration 'target objects already exist' apply ec_compatible
new_schema ec_bad_pk
sql --database=ec_bad_pk -e 'ALTER TABLE pedido DROP PRIMARY KEY, ADD PRIMARY KEY(id_pedido,id_usuario)'
expect_failure incompatible_primary_key 'incompatible legacy primary keys' apply ec_bad_pk
untouched ec_bad_pk
new_schema ec_fraction
sql --database=ec_fraction -e 'UPDATE produto SET valor_unitario=12.501 WHERE id_produto=100'
expect_failure fractional_cent 'invalid legacy values' apply ec_fraction
untouched ec_fraction
assert_eq 12.5010 "$(sql --database=ec_fraction -e 'SELECT valor_unitario FROM produto WHERE id_produto=100')"
new_schema ec_mismatch
sql --database=ec_mismatch -e 'UPDATE pedido SET total_pedido=25.01 WHERE id_pedido=50'
expect_failure inconsistent_total 'totals or references do not reconcile' apply ec_mismatch
untouched ec_mismatch
new_schema ec_check
sql --database=ec_check -e 'ALTER TABLE produto ADD CONSTRAINT old_minimum CHECK (estoque>=1)'
expect_failure existing_stock_constraint 'review existing stock and price checks' apply ec_check
untouched ec_check
new_schema ec_attributes
sql --database=ec_attributes -e 'ALTER TABLE pedido MODIFY COLUMN total_pedido DECIMAL(22,4) NOT NULL DEFAULT 0.0'
expect_failure existing_amount_attributes 'review existing monetary and inventory column attributes' apply ec_attributes
untouched ec_attributes
assert_eq NO "$(sql -e "SELECT IS_NULLABLE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA='ec_attributes' AND TABLE_NAME='pedido' AND COLUMN_NAME='total_pedido'")"
echo 'MYSQL MIGRATION VALIDATION PASSED'
