#!/usr/bin/env bash

set -Eeuo pipefail

readonly SERVICE_USER="shoutoutz"
readonly APP_ROOT="/opt/shout-outz"
# 받아 둔 jar, 색별 설정, 색별 실행 폴더. 실행 폴더에는 start.sh가 jar를 복사한다.
readonly RELEASE_DIR="${APP_ROOT}/release"
readonly COLOR_ENV_DIR="${APP_ROOT}/colors"
readonly COLORS=(blue green)
readonly ENV_FILE="${APP_ROOT}/shout-outz.env"
readonly LOG_DIR="/var/log/shout-outz"
# 블루그린 이전에 쓰던 단일 서비스. 첫 블루그린 배포 때 직전 배포의 stop.sh가 이미 껐다.
readonly LEGACY_SERVICE="shout-outz-backend.service"
readonly SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

log() {
  printf '[before-install] %s\n' "$*"
}

if ! id "$SERVICE_USER" >/dev/null 2>&1; then
  log "서비스 사용자 ${SERVICE_USER}를 생성합니다."
  useradd \
    --system \
    --user-group \
    --home-dir "$APP_ROOT" \
    --shell /usr/sbin/nologin \
    "$SERVICE_USER"
fi

install -d -o root -g "$SERVICE_USER" -m 0750 "$APP_ROOT"
install -d -o root -g "$SERVICE_USER" -m 0750 "$RELEASE_DIR" "$COLOR_ENV_DIR"
for color in "${COLORS[@]}"; do
  install -d -o root -g "$SERVICE_USER" -m 0750 "${APP_ROOT}/${color}"
done
# 애플리케이션이 직접 로그 파일을 만들고 롤링하므로 서비스 사용자가 소유한다.
install -d -o "$SERVICE_USER" -g "$SERVICE_USER" -m 0750 "$LOG_DIR"

# 최초 배포에는 ApplicationStop이 돌지 않으므로 여기서도 사전 검사를 한다.
bash "${SCRIPT_DIR}/preflight.sh"

chown root:"$SERVICE_USER" "$ENV_FILE"
chmod 0640 "$ENV_FILE"

# 옛 단일 서비스가 남아 있으면 블루와 같은 포트(8080)를 두고 부딪히므로 내리고 부팅 때 뜨지 않게 한다.
# 유닛 파일은 이어지는 Install 단계에서 CodeDeploy가 직전 배포의 파일로 보고 지우므로, 그 전인 여기서 정리한다.
if systemctl cat "$LEGACY_SERVICE" >/dev/null 2>&1; then
  systemctl disable --now "$LEGACY_SERVICE" || true
  log "블루그린 이전의 단일 서비스(${LEGACY_SERVICE})를 끄고 부팅 시 자동 시작을 해제했습니다."
fi

log "설치 준비를 마쳤습니다."
