#!/usr/bin/env bash
#
# 배포 — 새 버전으로 교체하고, 확인에 실패하면 직전 정상 버전으로 되돌린다. VM에서 실행한다.
#
# 사용법: scripts/deploy.sh <앱 태그> <화면 태그> [새 구성 파일]
#   자동 배포: CI가 새 구성 파일을 올려 두고 부른다(.github/workflows/ci.yml).
#   수동 롤백: scripts/deploy.sh sha-2f317e2 sha-2f317e2   (구성 파일은 지금 것을 그대로 쓴다)
#
# 태그가 지금과 같은 컨테이너는 건드리지 않는다. 그래서 화면만 바뀐 배포는 caddy만 교체되고 수집과 조회는 이어진다.
#
# "정상 버전"은 파일 두 개로 기억한다. 확인을 통과하기 전에는 고치지 않으므로, 도중에 멈춰도 되돌아갈 곳이 남는다.
#   docker-compose.prod.yml   컨테이너 구성
#   .deploy-tags              이미지 태그(APP_TAG, WEB_TAG)
# 실패한 배포의 .new 파일은 남겨 둔다. 다음 배포가 덮어쓴다.
#
# ⚠️ 되돌리는 것은 이미지와 구성뿐이다. DB 변경은 그대로 남으므로, 이전 버전이 새 DB에서도 돌아야 한다.
#    그래서 DB 변경은 추가만 한다(런북 §10).
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."

COMPOSE=docker-compose.prod.yml
NEW_COMPOSE=docker-compose.prod.yml.new
TAGS=.deploy-tags
NEW_TAGS=.deploy-tags.new
FAILED_LOG=deploy-failed.log
IMAGE=ghcr.io/jongyeon2/lostark

log() { printf '[deploy] %s\n' "$1"; }
die() {
	printf '[deploy] ERROR: %s\n' "$1" >&2
	exit 1
}

[ $# -ge 2 ] || die "사용법: scripts/deploy.sh <앱 태그> <화면 태그> [새 구성 파일]"
# compose는 셸에 있는 값을 태그 파일보다 먼저 쓴다. 남아 있으면 되돌릴 때도 새 버전이 뜬다.
unset APP_TAG WEB_TAG IMAGE_TAG
app="$1"
web="$2"
source_compose="${3:-$COMPOSE}"
[ -f "$source_compose" ] || die "구성 파일이 없다: ${source_compose}"

# source로 읽지 않는 이유는 backup-db.sh의 read_env와 같다(값이 셸에서 해석되면 키가 샌다).
SITE="$(sed -n 's/^SITE_ADDRESS=//p' .env.prod | tr -d "\r\"'" | head -1)"
[ -n "$SITE" ] || die "SITE_ADDRESS가 비어 있다 (.env.prod 확인)"

# 연결이 끊긴 배포가 아직 도는 중에 다시 실행할 수 있다. 로그와 .new 파일은 앞선 배포의 것이므로 잠금부터 잡는다.
exec 9>.deploy.lock
flock -n 9 || die "다른 배포가 진행 중이다. 진행 상황은 ${PWD}/deploy.log에 있다"

# CI와의 연결이 끊겨도 배포나 롤백은 끝까지 간다. tee -p가 끊긴 화면 대신 파일에 계속 쓴다.
trap '' HUP
exec > >(tee -p deploy.log) 2>&1

if [ "$source_compose" -ef "$COMPOSE" ]; then
	cp "$COMPOSE" "$NEW_COMPOSE"
else
	mv -f "$source_compose" "$NEW_COMPOSE"
fi

# compose <구성 파일> <태그 파일> <명령...>
compose() {
	local file="$1" tags="$2"
	shift 2
	docker compose -f "$file" --env-file .env.prod --env-file "$tags" "$@"
}

# 이용자와 같은 주소·인증서로 보되, 요청은 이 서버로 바로 보낸다(DNS와 외부 네트워크를 타지 않는다).
fetch() {
	curl -fsS -m 10 --resolve "${SITE}:443:127.0.0.1" "https://${SITE}$1" 2>/dev/null
}

# 조회 서버, 수집 데이터, 화면이 모두 응답하는지 이용자가 지나는 길(caddy)로 본다.
site_works() {
	local deadline=$((SECONDS + 60))
	while [ "$SECONDS" -lt "$deadline" ]; do
		if [[ "$(fetch /actuator/health)" == *'"status":"UP"'* ]] &&
			fetch /api/health/collection >/dev/null &&
			fetch / >/dev/null; then
			return 0
		fi
		sleep 3
	done
	log "확인 실패: https://${SITE} 가 1분 안에 정상으로 응답하지 않는다"
	return 1
}

# worker를 먼저 바꿔 정상 기동(DB 변경 포함)을 확인한 뒤 나머지를 바꾼다. 한 번에 바꾸면 worker가 뜨는 동안
# api도 꺼져 있다(런북 §10). 앱이 죽으면 --wait가 바로 실패하고, 멈춰 있으면 제한 시간까지 기다린다. api를 더 짧게
# 기다리는 이유는 그동안 조회가 끊겨 있기 때문이다.
switch_to_new() {
	compose "$NEW_COMPOSE" "$NEW_TAGS" up -d --wait --wait-timeout 300 worker &&
		compose "$NEW_COMPOSE" "$NEW_TAGS" up -d --wait --wait-timeout 120 --remove-orphans &&
		site_works
}

# 되돌릴 때는 새로 적용할 DB 변경이 없으므로 worker를 기다리지 않고 끊긴 조회부터 살린다. 하나가 실패해도 나머지는
# 끝까지 되돌린다. 첫 줄의 실패는 세지 않는다. 다음 줄이 api와 caddy까지 다시 확인한다.
switch_back() {
	local result=0
	compose "$COMPOSE" "$TAGS" up -d --wait --wait-timeout 120 --no-deps api caddy || true
	compose "$COMPOSE" "$TAGS" up -d --wait --wait-timeout 300 --remove-orphans || result=1
	site_works || result=1
	return "$result"
}

# 기록이 없으면(이 스크립트로 처음 배포할 때) 지금 떠 있는 컨테이너에서 읽는다.
# IMAGE_TAG는 태그가 하나뿐이던 이전 구성 파일로 되돌아갈 때 쓰인다.
running_tag() {
	local id
	id="$(docker compose -f "$COMPOSE" --env-file .env.prod ps -q "$1")"
	[ -n "$id" ] || die "정상 버전 기록도, 떠 있는 $1 컨테이너도 없다. 되돌아갈 버전이 없어 멈춘다"
	docker inspect -f '{{.Config.Image}}' "$id" | sed 's/.*://'
}
if [ ! -f "$TAGS" ]; then
	old_app="$(running_tag api)"
	old_web="$(running_tag caddy)"
	printf 'APP_TAG=%s\nWEB_TAG=%s\nIMAGE_TAG=%s\n' "$old_app" "$old_web" "$old_app" >"$TAGS"
fi
log "지금: $(grep -v IMAGE_TAG "$TAGS" | tr '\n' ' ')"
log "새로: APP_TAG=${app} WEB_TAG=${web}"
printf 'APP_TAG=%s\nWEB_TAG=%s\n' "$app" "$web" >"$NEW_TAGS"

# 태그를 나누기 전의 구성 파일은 요청한 태그를 무시하고 latest를 띄운다. 그대로 두면 엉뚱한 버전이 정상으로 기록된다.
images="$(compose "$NEW_COMPOSE" "$NEW_TAGS" config --images)" ||
	die "새 구성 파일을 읽지 못했다. 컨테이너는 바뀌지 않았다"
for image in "${IMAGE}-app:${app}" "${IMAGE}-web:${web}"; do
	grep -qxF "$image" <<<"$images" ||
		die "구성 파일이 요청한 이미지(${image})를 쓰지 않는다. 컨테이너는 바뀌지 않았다"
done

# 우리 이미지만 받는다. postgres·redis까지 받으면 새 패치가 나온 날의 배포가 DB를 재시작시킨다.
compose "$NEW_COMPOSE" "$NEW_TAGS" pull --quiet worker api caddy ||
	die "이미지를 받지 못했다. 컨테이너는 바뀌지 않았다"

if switch_to_new; then
	mv -f "$NEW_COMPOSE" "$COMPOSE"
	mv -f "$NEW_TAGS" "$TAGS"
	# 태그 없이 실행하는 수동 명령은 :latest를 쓴다. 확인을 통과한 이미지로만 옮긴다.
	if ! { docker tag "${IMAGE}-app:${app}" "${IMAGE}-app:latest" &&
		docker tag "${IMAGE}-web:${web}" "${IMAGE}-web:latest"; }; then
		log "경고: latest를 옮기지 못했다. 태그 없이 실행하는 명령은 이전 버전을 띄운다"
	fi
	log "배포 완료"
	exit 0
fi

# 컨테이너를 되돌리면 실패한 버전의 로그가 함께 사라지므로 먼저 남긴다. CI 로그는 공개라 화면에는 찍지 않는다.
log "새 버전이 정상으로 뜨지 않았다. 직전 버전으로 되돌린다"
compose "$NEW_COMPOSE" "$NEW_TAGS" ps -a || true
compose "$NEW_COMPOSE" "$NEW_TAGS" logs --tail 300 worker api caddy >"$FAILED_LOG" 2>&1 || true

if switch_back; then
	die "배포에 실패해 직전 버전으로 되돌렸다. 서비스는 정상이다. 원인은 VM의 ${PWD}/${FAILED_LOG}에 있다"
fi
die "직전 버전으로 다 되돌리지 못했다. 조회나 수집이 멈춰 있을 수 있으니 바로 확인한다(런북 §10.5)"
