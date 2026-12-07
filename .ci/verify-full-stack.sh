#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
test "${GITHUB_ACTIONS:-}" = true
test "${RUNNER_ENVIRONMENT:-}" = github-hosted
test "$(git -C "$root" rev-parse HEAD)" = "${EXPECTED_SHA:?}"
tmp="$(mktemp -d "${RUNNER_TEMP:-/tmp}/ec-full-stack.XXXXXXXX")"
cid=""
cleanup() { if [[ -n "$cid" ]]; then docker rm -f -v "$cid" >/dev/null 2>&1 || true; fi; rm -rf "$tmp"; }
trap cleanup EXIT
umask 077
mkdir -p "$tmp/home" "$tmp/repo" "$tmp/jvm-tmp" "$tmp/jars"
export MAVEN_OPTS="-Duser.home=$tmp/home -Djava.io.tmpdir=$tmp/jvm-tmp"
args=(-B -ntp -s "$root/.ci/maven-settings.xml" "-Dmaven.repo.local=$tmp/repo")
clean_env=(env -i "HOME=$tmp/home" "JAVA_HOME=$JAVA_HOME" "PATH=$PATH" "MAVEN_OPTS=$MAVEN_OPTS" LANG=C.UTF-8)
for module in eurekaserver authserver userapi produtoapi pedidoapi cloudgateway; do
  (cd "$root/$module"; "${clean_env[@]}" mvn "${args[@]}" -DskipTests clean package)
  mapfile -t jars < <(find "$root/$module/target" -maxdepth 1 -type f -name '*-SNAPSHOT.jar')
  test "${#jars[@]}" = 1
  cp "${jars[0]}" "$tmp/jars/$module.jar"
done
image='mysql:8.4.8@sha256:4fc4bca5a26c5aa2246a92779d238bc2d34f0373e65dc083d7b635b02780dd3d'
docker pull "$image"
cid="$(docker run -d --pull never --network none --tmpfs /var/lib/mysql:rw,size=1024m -e MYSQL_ALLOW_EMPTY_PASSWORD=yes "$image" --bind-address=127.0.0.1 --port=33306 --mysqlx=OFF)"
test "$(docker inspect --format '{{.HostConfig.NetworkMode}}' "$cid")" = none
test "$(docker inspect --format '{{len .HostConfig.PortBindings}}' "$cid")" = 0
ready=0
for i in $(seq 1 90); do
  if docker logs "$cid" 2>&1 | grep -F 'MySQL init process done' >/dev/null && docker exec "$cid" mysqladmin --protocol=socket -uroot ping >/dev/null 2>&1; then ready=1; break; fi
  sleep 2
done
test "$ready" = 1
sql() { docker exec -i "$cid" mysql --protocol=socket -uroot --batch --skip-column-names --raw "$@"; }
sql -e 'CREATE DATABASE ec_fixture; CREATE DATABASE ec_accounts'
sql --database=ec_fixture < "$root/migrations/mysql/test/compatible_fixture.sql"
sql --database=ec_fixture < "$root/migrations/mysql/V001__order_stock_contract.sql"
sql --database=ec_fixture < "$root/migrations/mysql/test/jpa_fixture.sql"
sql --database=ec_accounts < "$root/migrations/mysql/test/e2e_accounts_fixture.sql"
# Simulate a crashed checkout after the committed stock reservation. Only synthetic disposable data.
sql --database=ec_fixture <<'SQL'
INSERT INTO pedido(id_pedido,id_usuario,data_criacao,status_pedido,total_pedido,request_key,request_fingerprint)
 VALUES (9000,9000,UTC_TIMESTAMP(6)-INTERVAL 10 MINUTE,6,25.00,'00000000-0000-4000-8000-000000000901',SHA2('100:2;',256));
INSERT INTO detalhes_pedido(id_pedido,id_produto,quantidade,sub_total,stock_operation_id)
 VALUES (9000,100,2,25.00,'00000000-0000-4000-8000-000000000902');
INSERT INTO stock_movement(operation_id,product_id,quantity,result_status)
 VALUES ('00000000-0000-4000-8000-000000000902',100,2,204);
UPDATE produto SET estoque=8 WHERE id_produto=100;
SQL
sql -e "CREATE USER 'fixture'@'127.0.0.1' IDENTIFIED BY 'fixture-only-not-a-secret'; GRANT SELECT,INSERT,UPDATE,DELETE ON ec_fixture.* TO 'fixture'@'127.0.0.1'; GRANT SELECT,INSERT,UPDATE,DELETE ON ec_accounts.* TO 'fixture'@'127.0.0.1';"
pid="$(docker inspect --format '{{.State.Pid}}' "$cid")"
[[ "$pid" =~ ^[1-9][0-9]*$ ]]
sudo nsenter -t "$pid" -n -- bash -c 'set -e; ip -brief link; test "$(ip -o link show | wc -l)" -eq 1; ip -o link show lo; test -z "$(ip route show default)"'
sudo nsenter -t "$pid" -n -- runuser -u "$(id -un)" -- "${clean_env[@]}" python3 "$root/.ci/full-stack-e2e.py" "$tmp"
# Independent database assertions after all application processes have exited.
test "$(sql --database=ec_accounts -e "SELECT count(*) FROM usuario WHERE role='user' AND ativo=1 AND password LIKE '\$2%'")" = 2
test "$(sql --database=ec_fixture -e 'SELECT estoque FROM produto WHERE id_produto=100')" = 10
test "$(sql --database=ec_fixture -e 'SELECT count(*) FROM pedido WHERE request_key IS NOT NULL AND status_pedido=5 AND total_pedido=37.50')" = 1
test "$(sql --database=ec_fixture -e 'SELECT count(*) FROM pedido WHERE request_key IS NOT NULL AND status_pedido=8 AND id_pedido<>9000')" = 1
test "$(sql --database=ec_fixture -e 'SELECT count(*) FROM pedido WHERE request_key IS NOT NULL AND id_pedido<>9000')" = 2
test "$(sql --database=ec_fixture -e 'SELECT count(*) FROM pedido WHERE id_pedido=9000 AND status_pedido=8 AND recovery_attempt_at IS NOT NULL AND total_pedido=25.00')" = 1
test "$(sql --database=ec_fixture -e \"SELECT count(*) FROM stock_movement WHERE operation_id='00000000-0000-4000-8000-000000000902' AND product_id=100 AND quantity=2 AND result_status=410\")" = 1
echo 'PASS independent MySQL final balances, exact amount, idempotent cancellation, failure compensation, account rows and autonomous recovery ledger'
