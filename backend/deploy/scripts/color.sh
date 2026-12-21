#!/usr/bin/env bash
# 블루그린 배포 스크립트가 함께 쓰는 값과 함수. 직접 실행하지 않고 source로 읽는다.
#
# 지금 요청을 받는 쪽(활성 색)은 nginx가 보는 upstream 파일의 포트로 판단한다.
# 이 파일만 바꾸고 reload하면 nginx가 요청을 넘길 앱이 바뀐다.
# 경로는 테스트에서 바꿔 쓸 수 있게 환경 변수로 덮을 수 있다. 서버에서는 기본값을 쓴다.

: "${APP_ROOT:=/opt/shout-outz}"
: "${NGINX_UPSTREAM_FILE:=/etc/nginx/shout-outz-upstream.conf}"

readonly SERVICE_USER="shoutoutz"
readonly RELEASE_JAR="${APP_ROOT}/release/app.jar"
readonly UPSTREAM_NAME="shout_outz_backend"

service_of() {
  printf 'shout-outz-backend@%s.service' "$1"
}

port_of() {
  case "$1" in
    blue) echo 8080 ;;
    green) echo 8082 ;;
    *) return 1 ;;
  esac
}

management_port_of() {
  case "$1" in
    blue) echo 8081 ;;
    green) echo 8083 ;;
    *) return 1 ;;
  esac
}

other_color() {
  case "$1" in
    blue) echo green ;;
    green) echo blue ;;
    *) return 1 ;;
  esac
}

# upstream 파일이 가리키는 색. 파일이 없으면(블루그린 이전 서버) 빈 문자열.
# 파일이 있는데 알아볼 수 없으면 실패한다. 잘못 읽고 지금 요청을 받는 앱을 끄지 않기 위해서다.
active_color() {
  [[ -f "$NGINX_UPSTREAM_FILE" ]] || return 0
  if grep -Eq '^[[:space:]]*server[[:space:]]+127\.0\.0\.1:8080;' "$NGINX_UPSTREAM_FILE"; then
    echo blue
  elif grep -Eq '^[[:space:]]*server[[:space:]]+127\.0\.0\.1:8082;' "$NGINX_UPSTREAM_FILE"; then
    echo green
  else
    echo "[color] ERROR: ${NGINX_UPSTREAM_FILE}에서 요청을 받는 포트(8080 또는 8082)를 알아볼 수 없습니다. 배포를 멈춥니다." >&2
    return 1
  fi
}

# 새 앱을 띄울 색. 활성 색이 없으면 블루.
idle_color() {
  local active
  active="$(active_color)" || return 1
  if [[ -z "$active" ]]; then
    echo blue
  else
    other_color "$active"
  fi
}

# 같은 폴더의 임시 파일에 다 쓴 뒤 한 번에 바꿔치기한다. 쓰다 만 파일이 남거나 nginx가 반쯤 쓴 파일을 읽지 않게 한다.
write_upstream() {
  # 변수 이름을 호출하는 쪽(validate.sh의 target)과 겹치지 않게 둔다. 오류 처리에서 바깥 값을 읽기 때문이다.
  local color="$1" upstream_file="$2" tmp
  tmp="$(mktemp "${upstream_file}.XXXXXX")"
  cat >"$tmp" <<UPSTREAM
# 배포 스크립트(validate.sh)가 덮어쓴다. 직접 고치지 않는다.
upstream ${UPSTREAM_NAME} {
    server 127.0.0.1:$(port_of "$color");
}
UPSTREAM
  chmod 0644 "$tmp"
  mv -f "$tmp" "$upstream_file"
}
