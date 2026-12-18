#!/usr/bin/env bash

set -Eeuo pipefail

readonly SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=color.sh
source "${SCRIPT_DIR}/color.sh"

: "${TIMEOUT_SECONDS:=180}"
: "${RETRY_INTERVAL_SECONDS:=5}"
# nginx reload 직후에도 옛 nginx 작업자가 옛 앱으로 보낸 요청이 남아 있을 수 있어, 잠시 기다린 뒤 옛 앱을 끈다.
: "${DRAIN_WAIT_SECONDS:=5}"
# DB를 거치는 가벼운 공개 API. health만 UP이고 실제 요청을 못 받는 경우를 걸러 낸다.
# kind는 필수 값이라 빠지면 400이 나 확인이 늘 실패한다.
readonly SMOKE_PATH="/api/v1/resources/recent?kind=BLOG"

log() {
  printf '[validate] %s\n' "$*"
}

# start.sh가 띄운 쪽. upstream을 바꾸기 전이므로 쉬는 색이 곧 새 앱이다.
target="$(idle_color)"
previous="$(active_color)"
service="$(service_of "$target")"
health_url="http://127.0.0.1:$(management_port_of "$target")/actuator/health"
smoke_url="http://127.0.0.1:$(port_of "$target")${SMOKE_PATH}"

# 새 앱을 끄고 실패로 끝낸다. nginx는 아직 기존 앱을 보고 있으므로 서비스는 계속된다.
abort() {
  echo "[validate] ERROR: $*" >&2
  journalctl -u "$service" -n 100 --no-pager >&2 || true
  systemctl stop "$service" || true
  echo "[validate] 새 앱(${target})을 끄고 배포를 멈춥니다. 요청은 기존 앱이 계속 받습니다." >&2
  exit 1
}

# 전환하기 전에는 예상 못 한 오류로 멈춰도 새 앱을 끄고 끝낸다. 켜진 채 남으면 다음 배포까지 메모리를 차지한다.
trap 'abort "예상하지 못한 오류로 멈췄습니다(validate.sh ${LINENO}행)."' ERR

# 1. 새 앱이 준비됐는지 확인한다: health UP, 그다음 서비스 포트로 실제 요청 한 번.
deadline=$((SECONDS + TIMEOUT_SECONDS))
ready=false
while (( SECONDS < deadline )); do
  systemctl is-active --quiet "$service" || abort "새 앱(${service})이 실행 중이 아닙니다."

  response="$(curl --silent --show-error --fail --max-time 3 "$health_url" 2>/dev/null || true)"
  if grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"' <<<"$response" \
    && curl --silent --fail --output /dev/null --max-time 5 "$smoke_url"; then
    ready=true
    break
  fi
  sleep "$RETRY_INTERVAL_SECONDS"
done
[[ "$ready" == true ]] || abort "${TIMEOUT_SECONDS}초 안에 새 앱이 준비되지 않았습니다. (health: ${health_url}, API: ${smoke_url})"
log "새 앱(${target})이 health UP이고 실제 요청에 응답합니다."

# 2. nginx가 upstream 파일을 읽고(include) 그 upstream으로 요청을 넘기는지(proxy_pass) 확인한다.
#    둘 중 하나라도 빠지면 파일을 바꿔도 요청이 넘어가지 않고, 옛 앱을 끄는 순간 502가 나므로 전환하지 않는다.
#    출력을 파이프로 바로 grep -q에 넘기면 pipefail 아래에서 nginx가 SIGPIPE로 실패할 수 있어 한 번 받아 둔다.
nginx_config="$(nginx -T 2>/dev/null)" || abort "nginx -T로 설정을 읽지 못했습니다."
has_directive() {
  # 주석이 아닌 줄에서 '지시어 값;' 형태를 찾는다. 칸 수와 들여쓰기는 상관없다.
  awk -v key="$1" -v value="$2;" '
    { sub(/#.*/, "") }
    $1 == key && $2 == value { found = 1 }
    END { exit found ? 0 : 1 }
  ' <<<"$nginx_config"
}
has_directive include "$NGINX_UPSTREAM_FILE" \
  || abort "nginx 설정에 'include ${NGINX_UPSTREAM_FILE};'이 없습니다. 배포 README의 서버 설정을 먼저 적용하세요."
has_directive proxy_pass "http://${UPSTREAM_NAME}" \
  || abort "nginx 설정에 'proxy_pass http://${UPSTREAM_NAME};'이 없습니다. 배포 README의 서버 설정을 먼저 적용하세요."

# 3. upstream 파일을 새 색으로 바꾸고 nginx를 reload한다. 설정 검사에 실패하면 원래 파일로 되돌린다.
backup="$(mktemp)"
cp "$NGINX_UPSTREAM_FILE" "$backup"
write_upstream "$target" "$NGINX_UPSTREAM_FILE"
if ! nginx -t >/dev/null 2>&1; then
  cp "$backup" "$NGINX_UPSTREAM_FILE"
  rm -f "$backup"
  abort "새 upstream 설정이 nginx 검사를 통과하지 못해 원래대로 되돌렸습니다."
fi
if ! systemctl reload nginx; then
  cp "$backup" "$NGINX_UPSTREAM_FILE"
  rm -f "$backup"
  systemctl reload nginx || true
  abort "nginx reload에 실패해 upstream을 원래대로 되돌렸습니다."
fi
rm -f "$backup"
# 요청이 이미 새 앱으로 넘어갔다. 여기부터는 실패해도 경고만 남기고 배포를 성공으로 끝낸다.
# 실패로 끝나면 CodeDeploy가 옛 리비전을 다시 깔아 더 꼬인다.
trap - ERR
log "nginx가 이제 ${target}(포트 $(port_of "$target"))로 요청을 보냅니다."

# 4. 서버가 다시 켜져도 지금 요청을 받는 쪽만 뜨도록 자동 시작을 맞춘다.
systemctl enable --quiet "$service" \
  || echo "[validate] WARN: ${service}의 부팅 시 자동 시작을 켜지 못했습니다. 서버에서 확인이 필요합니다." >&2

# 5. 옛 앱을 끈다. 처리 중인 요청은 마치고 꺼진다(graceful).
if [[ -n "$previous" ]]; then
  previous_service="$(service_of "$previous")"
  systemctl disable --quiet "$previous_service" || true
  if systemctl is-active --quiet "$previous_service"; then
    sleep "$DRAIN_WAIT_SECONDS"
    if systemctl stop "$previous_service"; then
      log "옛 앱(${previous})이 처리 중인 요청을 마치고 꺼졌습니다."
    else
      echo "[validate] WARN: 옛 앱(${previous_service})을 끄지 못했습니다. 서버에서 확인이 필요합니다." >&2
    fi
  fi
fi

log "배포를 마쳤습니다. 활성: ${target}"
