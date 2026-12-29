# Loaket: 로스트아크 거래소 시세 서비스

로스트아크 거래소의 시세를 10분마다 모아 저장하고, 가격 흐름과 게임 이벤트 전후의 변화를 보여 준다. <https://loaket.kr>에서 운영 중이다.

- **가장 중요한 것은 시세를 빠짐없이 모으는 일이다.** 다른 기능이 고장 나도 수집은 계속되어야 한다.
- 신입 백엔드 개발자의 포트폴리오다. 면접에서 **왜 이렇게 만들었는지 설명할 수 있는 코드**를 쓴다.
- 서버 1대로 운영하는 작은 서비스라 MSA, Kafka, Spring Batch는 쓰지 않기로 했다.

## 확인 방법

- **서버:** `./gradlew build` (Docker가 켜져 있어야 한다)
- **화면:** `frontend/`에서 `npm run build`. 화면에는 자동 테스트가 없으므로 바꾼 화면은 직접 띄워서 본다.

## 코드를 둘 곳

- **서버:** 기능별 폴더(`item`, `price`, `collection` 등) 안에서 `controller`, `service`, `repository`, `domain`, `dto`로 나눈다.
- **화면:** 한 화면에서만 쓰면 `frontend/src/features/`, 여러 화면이 함께 쓰면 `components/`나 `lib/`에 둔다.

## 지켜야 할 규칙

- **수집 품목은 `src/main/resources/catalog/watchlist.yml`에서만 바꾼다.** 서버가 켜질 때 DB를 이 명단에 맞추므로 DB를 직접 고치거나 Flyway 파일을 만들지 않는다.
- **로스트아크 API는 `lostarkRestClientBuilder`로만 부르고, 호출마다 종류(`Priority`)를 표시한다.** 1분에 100번까지만 부를 수 있어서 `ApiCallGate` 한 곳에서 횟수를 센다.
- **새 컨트롤러에는 `@RunsOn(AppRole.API)`, 새 예약 작업에는 `@RunsOn(AppRole.WORKER)`를 붙인다.** 운영에서는 조회(`api`)와 수집(`worker`)을 따로 띄운다. `worker`가 둘이면 같은 시세를 두 번 모으므로 항상 1개만 띄운다.
- **DB 변경은 추가만 한다.** 배포 중에는 이전 버전이 새 DB를 함께 쓰고, 배포에 실패하면 DB는 둔 채 앱만 이전 버전으로 돌아간다. 컬럼을 지우거나 이름을 바꾸는 일은 그 컬럼을 쓰지 않는 버전을 배포한 뒤에 따로 한다.
- **이미 적용된 Flyway 파일은 고치지 않는다.** 고치면 서버가 켜지지 않는다.
- **게임 내용은 추측하지 않는다.** 모르면 물어본다.
- **주석과 문서는 쉬운 한국어로 쓴다.**

## 놓치기 쉬운 것

- 명단에 새 `group`을 만들면 `frontend/src/features/_shared/categories.ts`에도 더한다. 빠뜨리면 오류 없이 화면에서만 안 보인다.
- 브라우저 보안 정책(CSP)은 운영에만 있어 내 컴퓨터에서는 문제가 드러나지 않는다. 인라인 스크립트, 외부 주소, 글꼴을 더할 때는 `frontend/Caddyfile`의 정책과 맞는지 본다.
- `.env`는 `source`로 읽지 않는다. API 키에 공백이 있어 키 일부가 화면에 찍힌다.

## 배포

1. 브랜치에서 작업하고 PR을 올린다. `main`에 직접 올리지 않는다.
2. 머지하면 테스트와 이미지 만들기까지 자동으로 진행된다. 문서나 테스트만 바뀌었으면 여기서 끝난다.
3. GitHub Actions에서 승인해야 운영에 반영된다. DB 변경도 이때 자동으로 적용된다.
4. 바뀐 쪽만 교체하고(화면만 바뀌면 서버는 그대로), 확인에 실패하면 `scripts/deploy.sh`가 직전 버전으로 되돌린다.

## 필요할 때 볼 문서

- **구조를 바꿀 때:** `docs/renewal/architecture-v2.md` (그렇게 정한 이유)
- **품목이나 게임 데이터를 다룰 때:** `docs/renewal/part2-domain.md`
- **서버 운영과 장애 대응:** `docs/deploy/oracle-vm-runbook.md`
- **로컬 실행과 전체 폴더 설명:** `README.md`
- **지난 기록:** `.planning/`, `docs/specs/` (지금과 다를 수 있다)
