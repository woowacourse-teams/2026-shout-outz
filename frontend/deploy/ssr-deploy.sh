#!/usr/bin/env bash
# SSR 서버(EC2)에서 실행하는 배포 스크립트.
#
# frontend-deploy.yml이 이 파일을 S3에 올리고 SSM Run Command로 실행한다.
#   bash ssr-deploy.sh <prod|staging> <s3://버킷/deploy/<환경>/<커밋>>
#
# SSM은 root로 실행한다. 파일은 ec2-user 소유로 두고, pm2는 ec2-user의 pm2 데몬에서 돌린다.
# (pm2는 사용자마다 데몬이 따로 떠서, root로 부르면 서비스 중인 프로세스를 찾지 못한다.)
#
# 서버에 미리 있어야 하는 것: Node, pm2(ec2-user), /srv/shout-outz/ecosystem.config.cjs,
# /srv/shout-outz/<환경>/ 폴더, S3 deploy/ 경로를 읽을 수 있는 인스턴스 역할

set -euo pipefail

ENVIRONMENT="${1:?환경(prod|staging)을 넘겨 주세요}"
ARTIFACT_URI="${2:?배포 파일 S3 경로를 넘겨 주세요}"

case "$ENVIRONMENT" in
  prod) PORT=8080 ;;
  staging) PORT=8081 ;;
  *) echo "지원하지 않는 환경: $ENVIRONMENT" >&2; exit 1 ;;
esac

BASE_DIR=/srv/shout-outz
TARGET_DIR="$BASE_DIR/$ENVIRONMENT"
APP_NAME="ssr-$ENVIRONMENT"
APP_USER=ec2-user
export AWS_DEFAULT_REGION=ap-northeast-2

as_app_user() {
  runuser -l "$APP_USER" -c "$1"
}

# /tmp는 메모리(tmpfs)라 같은 디스크의 작업 폴더를 쓴다. 이름 바꾸기(mv)도 같은 디스크라 바로 끝난다.
WORK_DIR=$(mktemp -d "$BASE_DIR/.deploy-$ENVIRONMENT-XXXXXX")
trap 'rm -rf "$WORK_DIR"' EXIT

echo "[1/4] 배포 파일 받기: $ARTIFACT_URI"
aws s3 cp --only-show-errors "$ARTIFACT_URI/dist.tar.gz" "$WORK_DIR/dist.tar.gz"
aws s3 cp --only-show-errors "$ARTIFACT_URI/server.cjs" "$WORK_DIR/server.cjs"
mkdir "$WORK_DIR/dist"
tar -xzf "$WORK_DIR/dist.tar.gz" -C "$WORK_DIR/dist"
test -f "$WORK_DIR/dist/index.html" || { echo "dist/index.html이 없습니다" >&2; exit 1; }
chown -R "$APP_USER:$APP_USER" "$WORK_DIR"

echo "[2/4] dist와 server.cjs 교체"
# 지우고 옮기면 그 사이에 파일이 없는 순간이 생긴다. 이름만 바꿔서 그 순간을 줄인다.
rm -rf "$TARGET_DIR/dist.old"
if [ -d "$TARGET_DIR/dist" ]; then
  mv "$TARGET_DIR/dist" "$TARGET_DIR/dist.old"
fi
mv "$WORK_DIR/dist" "$TARGET_DIR/dist"
mv "$WORK_DIR/server.cjs" "$TARGET_DIR/server.cjs"
rm -rf "$TARGET_DIR/dist.old"

echo "[3/4] $APP_NAME 재시작"
# 처음이면 띄우고, 떠 있으면 새 프로세스를 먼저 띄운 뒤 옛 프로세스를 끈다(클러스터 모드 reload).
# --update-env: ecosystem.config.cjs의 env를 바꿨을 때도 반영한다.
as_app_user "pm2 startOrReload $BASE_DIR/ecosystem.config.cjs --only $APP_NAME --update-env"

echo "[4/4] 헬스 체크 (포트 $PORT)"
for attempt in $(seq 1 20); do
  # 새 프로세스가 포트를 열기 전의 연결 실패는 정상이라 에러 출력을 끈다(-s, -S 없음).
  if curl -fs "http://127.0.0.1:$PORT/health" > /dev/null; then
    # 재부팅해도 pm2가 지금 목록으로 다시 띄우게 저장한다.
    as_app_user "pm2 save"
    echo "$APP_NAME 배포 완료 (포트 $PORT)"
    exit 0
  fi
  sleep 1
done

echo "$APP_NAME이 $PORT 포트에서 응답하지 않습니다" >&2
as_app_user "pm2 logs $APP_NAME --lines 50 --nostream" || true
exit 1
