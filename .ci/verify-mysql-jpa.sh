#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
test "${GITHUB_ACTIONS:-}" = true
test "${RUNNER_ENVIRONMENT:-}" = github-hosted
test "$(git -C "$root" rev-parse HEAD)" = "${EXPECTED_SHA:?}"
tmp="$(mktemp -d "${RUNNER_TEMP:-/tmp}/mysql-jpa.XXXXXXXX")"
cid=""
cleanup() { if [[ -n "$cid" ]]; then docker rm -f -v "$cid" >/dev/null 2>&1 || true; fi; rm -rf "$tmp"; }
trap cleanup EXIT
umask 077
mkdir -p "$tmp/home" "$tmp/repo" "$tmp/jvm-tmp"
export MAVEN_OPTS="-Duser.home=$tmp/home -Djava.io.tmpdir=$tmp/jvm-tmp"
args=(-B -ntp -s "$root/.ci/maven-settings.xml" "-Dmaven.repo.local=$tmp/repo" "-DargLine=-Duser.home=$tmp/home -Djava.io.tmpdir=$tmp/jvm-tmp")
clean_env=(env -i "HOME=$tmp/home" "JAVA_HOME=$JAVA_HOME" "PATH=$PATH" "MAVEN_OPTS=$MAVEN_OPTS" LANG=C.UTF-8)
for module in pedidoapi produtoapi; do
  (cd "$root/$module"; "${clean_env[@]}" mvn "${args[@]}" -DskipTests clean test; "${clean_env[@]}" mvn "${args[@]}" dependency:get -Dartifact=org.apache.maven.surefire:surefire-junit-platform:2.22.2; "${clean_env[@]}" mvn "${args[@]}" dependency:get -Dartifact=org.junit.platform:junit-platform-launcher:1.9.1)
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
sql -e 'CREATE DATABASE ec_fixture'
sql --database=ec_fixture < "$root/migrations/mysql/test/compatible_fixture.sql"
sql --database=ec_fixture < "$root/migrations/mysql/V001__order_stock_contract.sql"
sql --database=ec_fixture < "$root/migrations/mysql/test/jpa_fixture.sql"
sql -e "CREATE USER 'fixture'@'localhost' IDENTIFIED BY 'fixture-only-not-a-secret'; GRANT SELECT,INSERT,UPDATE,DELETE ON ec_fixture.* TO 'fixture'@'localhost';"
pid="$(docker inspect --format '{{.State.Pid}}' "$cid")"
[[ "$pid" =~ ^[1-9][0-9]*$ ]]
# Enter only this disposable container's network namespace. Host files remain available for Maven.
# No network interface other than loopback is permitted, and no port is exposed.
sudo nsenter -t "$pid" -n -- bash -c 'set -e; ip -brief link; test "$(ip -o link show | wc -l)" -eq 1; ip -o link show lo; test -z "$(ip route show default)"'
for spec in pedidoapi:MySqlOrderPersistenceIT produtoapi:MySqlProductPersistenceIT; do
  module="${spec%%:*}"; selected="${spec#*:}"
  (cd "$root/$module"; sudo nsenter -t "$pid" -n -- runuser -u "$(id -un)" -- "${clean_env[@]}" EC_DISPOSABLE_MYSQL=true mvn "${args[@]}" -o -Dtest="$selected" clean test)
  # Fail closed if the requested integration test was skipped.
  python3 - "$root/$module/target/surefire-reports" "$selected" <<'PY'
import pathlib, sys, xml.etree.ElementTree as ET
reports=list(pathlib.Path(sys.argv[1]).glob("TEST-*."+sys.argv[2]+".xml"))
assert len(reports)==1, reports
suite=ET.parse(reports[0]).getroot()
assert int(suite.attrib["tests"])>0
assert all(int(suite.attrib.get(k,0))==0 for k in ("failures","errors","skipped")),suite.attrib
print("PASS",sys.argv[2],suite.attrib["tests"],"tests against disposable MySQL")
PY
done
