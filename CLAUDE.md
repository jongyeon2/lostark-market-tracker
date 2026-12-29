## Project

**로스트아크 거래소 시세 수집·분석 파이프라인 (Lostark Price Tracker)**

레이트리밋이 걸린 로스트아크 거래소(MARKETS) Open API에서 시세를 주기적으로 수집해 시계열로 적재하고, Redis 캐시 계층으로 서빙하며, 관리자가 등록한 주요 게임 이벤트와 가격 변동을 시점 상관시키는 백엔드 데이터 파이프라인이다. 신입 백엔드 개발자의 **설명 가능한 엔지니어링 실력**을 증명하기 위한 포트폴리오 프로젝트로, 도메인은 게임이지만 구조는 금융 마켓 데이터 파이프라인과 동일하다. 대상 청중은 신입 백엔드 채용 면접관과 본인(로아 유저)이다.

**Core Value:** **레이트리밋이 걸린 외부 마켓 API에서 시세를 빠짐없이 수집해 시계열로 쌓고, 캐시로 안정적으로 서빙한다.** 다른 모든 게 실패해도 이 수집·저장·서빙 파이프라인은 동작해야 한다. event-impact(이벤트 상관)는 그 위에 얹는 헤드라인 기능이며, 수집 신뢰성이 흔들리면 상관 분석은 나쁜 데이터 위 장식 수학이 된다.

### Constraints

- **Timeline**: 약 1개월 (단일 개발자)
- **Tech stack**: Java / Spring Boot / JPA / Redis / **PostgreSQL** — MySQL 전용 SQL·타입 미사용
- **DB 환경**: 개발 = docker-compose `postgres` 컨테이너, 테스트 = Testcontainers PostgreSQL (로컬·CI 동일 메커니즘)
- **제외 기술**: MSA · Kafka · Spring Batch (명시적 제외)
- **API**: 로스트아크 개발자 포털 JWT 키(재발급 가능), `Authorization: bearer {token}`, 레이트리밋 키당 분당 100회(정확 수치 Task 0 확인)
- **데이터 소스**: 거래소(MARKETS)만. 경매장/보석은 v2
- **착수 게이트**: Task 0(API 검증 스파이크) 전엔 데이터 모델 미확정 — 특히 avg_price/trade_count 실제 제공 여부

## Technology Stack

- **Backend**: Java 21, Spring Boot 3.4 (web · data-jpa · data-redis · security · actuator · validation), Flyway (`src/main/resources/db/migration`)
- **DB / Cache**: PostgreSQL 16, Redis 7 (레이트리밋 토큰버킷 Lua: `src/main/resources/redis/token_bucket.lua`)
- **Test**: JUnit 5, Testcontainers (PostgreSQL · Redis) — `./gradlew build`
- **Frontend** (`frontend/`): React 19, TypeScript, Vite 6, Tailwind v4, shadcn 스타일 UI, TanStack Query, zod, Recharts — `npm run build` (= `tsc -b && vite build`)
- **Infra**: Docker Compose, Caddy, GitHub Actions, GHCR, Oracle Cloud ARM VM, Tailscale

## Architecture

- 백엔드 패키지 `com.lostark.tracker`는 도메인 우선: `item`(수집 대상) · `price`(시세 저장·조회·캐시) · `collection`(수집·백필·수집 상태) · `event`(이벤트·전후 비교) · `coupon` · `news` · `market`(실시간 검색). 각 도메인 안은 `controller/`(관리자용은 `controller/admin/`) · `service/` · `repository/` · `domain/` · `dto/`. 도메인이 아닌 것은 `lostark`(외부 API 클라이언트·레이트리밋) · `common`(보안·예외·설정·실행 역할) · `seed` · `spike`. 설계 근거: `docs/renewal/architecture-v2.md`
- 실행 역할(`app.role`): 운영은 같은 이미지를 `worker`(수집·백필·소식·시드·Flyway)와 `api`(조회·관리자) 두 컨테이너로 띄운다. 로컬·테스트는 `all`. 새 컨트롤러에는 `@RunsOn(AppRole.API)`, 새 예약 작업·기동 러너에는 `@RunsOn(AppRole.WORKER)`를 붙인다(빠뜨리면 `AppRoleTest`가 실패). worker는 항상 1개만.
- 프론트: 공용(`src/lib`, `src/components`) + 화면별 `src/features/*`
- `.planning/`은 과거 개발 과정·의사결정 기록(아카이브, README에서 참조). 새 작업 흐름의 필수 경로가 아니다.

## Deployment

**`main`에 머지하면 테스트·이미지 빌드까지 자동, 운영 배포(`deploy` job)는 GitHub environment `production`의 필수 승인(jongyeon2) 후 실행된다** (`.github/workflows/ci.yml`, 저장소 변수 `DEPLOY_ENABLED=true`). 승인은 Actions 실행 화면의 Review deployments.

- 문서·기록만 바뀐 push(`docs/`, `.planning/`, `frontend/docs/`, `*.md`, `.gitignore`, `.github/dependabot.yml`)는 `changes` job이 판정해 `images`·`deploy`를 skip한다. 이 목록 밖 파일이 하나라도 바뀌면 배포된다.
- 흐름: `backend` + `frontend` 테스트 → `changes`(경로 판정) → `images`(arm64 이미지를 GHCR에 push, 태그 `sha-<7자리>`·`latest`) → `deploy`(Tailscale SSH → VM에서 `docker compose pull` → worker 교체·헬스 대기 → api·caddy 교체 → `https://loaket.kr` 스모크)
- Flyway 마이그레이션은 앱 기동 시 운영 DB에 자동 적용된다 — 마이그레이션 포함 변경은 특히 신중히.
- Caddyfile 변경은 CI가 검증하지 않는다(배포 스모크가 유일 게이트) — 머지 전 로컬 검증.
- 작업은 브랜치 → PR(CI 그린) → main 머지 순서. main에 직접 push하지 않는다.
