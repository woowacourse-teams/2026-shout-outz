#!/usr/bin/env bash

set -Eeuo pipefail

readonly SERVICE_USER="shoutoutz"
readonly APP_ROOT="/opt/shout-outz"
readonly RELEASE_JAR="${APP_ROOT}/release/app.jar"
readonly ENV_FILE="${APP_ROOT}/shout-outz.env"
readonly COLOR_ENV_DIR="${APP_ROOT}/colors"
readonly COLORS=(blue green)
readonly SERVICE_FILE="/etc/systemd/system/shout-outz-backend@.service"

log() {
  printf '[after-install] %s\n' "$*"
}

fail() {
  printf '[after-install] ERROR: %s\n' "$*" >&2
  exit 1
}

[[ -f "$RELEASE_JAR" ]] || fail "애플리케이션 JAR이 없습니다: ${RELEASE_JAR}"
[[ -f "$SERVICE_FILE" ]] || fail "systemd 서비스 파일이 없습니다: ${SERVICE_FILE}"
for color in "${COLORS[@]}"; do
  [[ -f "${COLOR_ENV_DIR}/${color}.env" ]] || fail "색별 설정 파일이 없습니다: ${COLOR_ENV_DIR}/${color}.env"
done

chown root:"$SERVICE_USER" "$RELEASE_JAR" "$ENV_FILE" "${COLOR_ENV_DIR}"/*.env
chmod 0640 "$RELEASE_JAR" "$ENV_FILE" "${COLOR_ENV_DIR}"/*.env

chown root:root "$SERVICE_FILE"
chmod 0644 "$SERVICE_FILE"

systemctl daemon-reload

log "애플리케이션 파일과 systemd 서비스를 설치했습니다."
