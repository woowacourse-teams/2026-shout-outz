#!/usr/bin/env bash

set -Eeuo pipefail

readonly SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# 블루그린 배포에서는 여기서 앱을 끄지 않는다. 옛 앱은 새 앱으로 nginx를 넘긴 뒤 validate.sh가 끈다.
# 사전 검사만 하고, 실패하면 앱을 건드리지 않은 채 배포를 멈춘다.
if [[ ! -f /etc/systemd/system/shout-outz-backend@.service ]]; then
  echo "[stop] 최초 배포이므로 사전 검사는 설치 전 단계에서 합니다."
  exit 0
fi

bash "${SCRIPT_DIR}/preflight.sh"
echo "[stop] 사전 검사를 통과했습니다. 기존 앱은 새 앱으로 전환한 뒤에 끕니다."
