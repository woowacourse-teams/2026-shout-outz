#!/usr/bin/env bash

set -Eeuo pipefail

readonly SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=color.sh
source "${SCRIPT_DIR}/color.sh"

log() {
  printf '[start] %s\n' "$*"
}

target="$(idle_color)"
service="$(service_of "$target")"
target_jar="${APP_ROOT}/${target}/app.jar"

# 지난 배포가 실패해 쉬는 색이 떠 있을 수 있다. 요청을 받지 않는 쪽이므로 끄고 새로 띄운다.
if systemctl is-active --quiet "$service"; then
  log "쉬는 쪽(${target})에 남아 있던 앱을 끕니다."
  systemctl stop "$service"
fi

# 돌고 있는 앱의 jar를 덮어쓰지 않도록, 쉬는 색의 폴더에만 복사한다.
install -o root -g "$SERVICE_USER" -m 0640 "$RELEASE_JAR" "$target_jar"

systemctl daemon-reload
if ! systemctl start "$service"; then
  echo "[start] ERROR: ${service}를 시작하지 못했습니다." >&2
  journalctl -u "$service" -n 100 --no-pager >&2 || true
  exit 1
fi

log "새 앱을 ${target}(포트 $(port_of "$target"))에 띄웠습니다. 요청은 아직 기존 앱이 받습니다."
