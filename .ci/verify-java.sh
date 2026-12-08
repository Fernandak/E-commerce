#!/usr/bin/env bash
set -euo pipefail
module="$1"
surefire="$2"
launcher="$3"
selected="$4"
root="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d "${RUNNER_TEMP:-/tmp}/java-ci.XXXXXXXX")"
umask 077
trap 'rm -rf -- "$tmp"' EXIT
mkdir -p "$tmp/home" "$tmp/repo" "$tmp/jvm-tmp"
export MAVEN_OPTS="-Duser.home=$tmp/home -Djava.io.tmpdir=$tmp/jvm-tmp"
cd "$root/$module"
args=(-B -ntp -s "$root/.ci/maven-settings.xml" "-Dmaven.repo.local=$tmp/repo" "-DargLine=-Duser.home=$tmp/home -Djava.io.tmpdir=$tmp/jvm-tmp")
clean_env=(env -i "HOME=$tmp/home" "JAVA_HOME=$JAVA_HOME" "PATH=$PATH" "MAVEN_OPTS=$MAVEN_OPTS" LANG=C.UTF-8)
# Retry only Maven Central rate limiting during online dependency preparation.
# Never retry the offline test suite or ignore a non-429 failure.
prepare() {
  local attempt log
  local -a status
  log="$tmp/preparation.log"
  for attempt in 1 2 3; do
    if "${clean_env[@]}" mvn "${args[@]}" -U "$@" 2>&1 | tee "$log"; then
      return 0
    else
      status=("${PIPESTATUS[@]}")
    fi
    if [[ "${status[1]}" != 0 ]]; then return 1; fi
    if [[ "$attempt" == 3 ]] || ! grep -Eiq 'status code: 429|HTTP[^[:alnum:]]+429|returned error: 429|429 Too Many Requests' "$log"; then
      return "${status[0]}"
    fi
    echo "Maven Central HTTP 429 during preparation; retry $attempt/2 after $((attempt * 15))s" >&2
    sleep "$((attempt * 15))"
  done
  return 1
}
echo "Resolving dependencies and compiling without executing tests"
prepare -DskipTests clean test
prepare dependency:get "-Dartifact=org.apache.maven.surefire:surefire-junit-platform:$surefire"
prepare dependency:get "-Dartifact=org.junit.platform:junit-platform-launcher:$launcher"
echo "Dependency inventory (not a vulnerability verdict)"
prepare dependency:tree
tests=(mvn "${args[@]}" -o clean test)
if [[ "$selected" != all ]]; then tests+=("-Dtest=$selected"); fi
echo "Executing tests offline in loopback-only network namespace"
if unshare -Urn true 2>/dev/null; then
  unshare -Urn bash -c 'set -eu; ip link set lo up; ip -brief link; exec "$@"' -- "${clean_env[@]}" "${tests[@]}"
elif [[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]; then
  # Only the disposable hosted runner may use elevated namespace creation.
  # The actual project tests execute as the unprivileged runner user.
  sudo unshare --net -- bash -c 'set -eu; ip link set lo up; ip -brief link; exec runuser -u "$1" -- "${@:2}"' -- "$(id -un)" "${clean_env[@]}" "${tests[@]}"
else
  echo "Network isolation unavailable; refusing to run tests" >&2
  exit 1
fi
