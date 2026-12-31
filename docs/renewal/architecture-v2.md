# 수집 파이프라인 v2 설계

> 작성 2026-12-29 · 상태: **승인 (2026-12-29, §7 결정 반영)**
> 근거: 2026-12-29 기준 `main`(#53 반영) 코드, `docker-compose.prod.yml`, `.github/workflows/ci.yml`, `docs/deploy/oracle-vm-runbook.md`

## 0. 한 줄 요약

수집 파이프라인의 기본 성질은 그대로 둔다. 멱등 수집, 품목별 장애 격리, 레이트리밋, 캐시가 그것이다. 그 위에 **세 가지를 바꾼다.**
1. **받은 데이터를 더 남긴다:** 거래량과 원본 응답을 저장한다.
2. **수집 목록을 명단 파일 하나로 관리한다:** 목록이 바뀔 때마다 SQL을 따로 쓰지 않아도 되게 한다.
3. **수집과 서빙을 다른 프로세스로 띄운다:** 같은 코드, 같은 이미지를 쓴다.

② 패키지 개편도 이 구조에 맞춰 한 번에 나눈다. 그래서 코드는 한 번만 옮긴다.

---

## 1. 목표와 비목표

**목표**
- Core Value 강화: 수집이 빠짐없이 돌고, 배포나 장애가 서빙 쪽에서 나도 수집은 멈추지 않는다.
- event-impact 분석의 근거 보강: 가격 변화에 **거래량**을 함께 남긴다.
- 다음 대규모 업데이트(3부 등)의 비용 축소: 수집 대상을 바꿀 때 **한 파일만** 고친다.
- 설명 가능성: 결정마다 "왜"와 "기각한 대안"을 남긴다.

**비목표 (명시적 제외)**
- MSA, Kafka, Spring Batch(프로젝트 제약), TimescaleDB 같은 새 저장소, 무중단(blue/green) 배포.
- 시계열 테이블 파티셔닝과 롤업. 규모 계산은 §2 E에 있다. 필요한 시점이 오면 다시 판단한다.

---

## 2. 현재 구조와 문제

```
┌──────────────── app (스프링 앱 1개) ─────────────────┐
│ PriceCollector      @Scheduled 10분 (fixedDelay)      │
│ DetailStatsBackfill 기동 +60s · 매일 13:30            │──┐
│ NewsPoller          @Scheduled 6시간                  │  │  로스트아크 API
│ MarketSearch        사용자 요청 시 (on-demand)          │──┤  (키당 분당 100회)
│ 조회 API · 관리자 API · 헬스                           │  │
└───────────────┬──────────────────────────────────────┘  │
                │      Redis: 토큰 버킷(90/분) · 최신가 캐시 · 뉴스 · 검색 캐시
                ▼
      PostgreSQL: tracked_item · price_snapshot · item_daily_stats · collection_run · game_event · coupon
```

| # | 현상 | 근거 | 결과 |
|---|---|---|---|
| A | 응답 중 **최저가만** 스냅샷에 남는다. 일별 통계에는 평균가만 있고 **거래량**(`TradeCount`)과 최근 거래가(`RecentPrice`)는 버린다 | `PriceSnapshot`(min_price), `item_daily_stats`(avg_price), `MarketStat.tradeCount`는 파싱하지만 저장하지 않음 | 가격 변동이 거래 10건짜리인지 1만 건짜리인지 구분할 수 없다. 상관 분석의 근거가 약하다 |
| B | 원본 응답을 보관하지 않는다 | 수집기가 DTO로 변환한 뒤 원본을 버림 | API 형식이 바뀌면(2부 주문서 `TradeRemainCount`) 지난 응답을 다시 해석할 수 없다. 원인은 스파이크로만 찾을 수 있다 |
| C | 품목별 수집 결과가 남지 않는다 | `collection_run`은 합계만 기록. 매물 없음은 로그에만 남음(#52) | "이 품목 그래프가 왜 비었나"에 데이터로 답할 수 없다 |
| D | 수집 목록이 **insert-only 시더**와 **수동 SQL**로 관리된다 | `WatchlistSeeder`(없을 때만 insert), V7(그룹 이동), V10(비활성화), V11(식별자) | 목록이 바뀔 때마다 마이그레이션을 따로 써야 하고, 그 과정에서 실수가 나기 쉽다(메모리 `watchlist-seeder-insert-only`) |
| E | 수집, 백필, 서빙이 **한 프로세스**에 있다 | compose `app` 서비스 1개. 스케줄러 스레드도 기본 1개 | UI만 고친 배포도 수집을 재시작한다. 기동 직후 수집과 백필이 예산을 두고 경쟁한다(#52에서 60초 지연으로 응급 처치) |
| F | API 예산 규칙이 소비자마다 다르다 | 수집은 즉시 포기, 백필은 최대 30초 대기, 검색은 즉시 소비, **뉴스는 버킷을 거치지 않음** | 품목이 늘면 사용자 검색이나 백필이 수집 몫을 잠식할 수 있다. 규칙이 코드 여기저기에 흩어져 있다 |
| G | 배포 실패 시 **수동 롤백** | `deploy` job은 pull, up, 스모크만 수행 | 스모크가 실패하면 운영이 깨진 상태로 남는다. #52처럼 데이터에 따라 롤백 절차가 따로 필요한 경우도 있다 |

**바꾸지 않는 것 (근거 포함)**
- **저장소:** 88품목 × 하루 144틱이면 하루 약 1.3만 행, 1년 약 460만 행이다. PostgreSQL과 `UNIQUE(tracked_item_id, collected_at)` 인덱스, 조회 시 `date_trunc` 다운샘플로 충분하다.
- **멱등 수집, 장애 격리, 재시도 상한, 인증 오류 즉시 중단, 쓰기 시 캐시 삭제 + TTL 20분, fail-open 서빙:** 그대로 유지한다.
- **단일 VM과 compose, 일일 `pg_dump` + 복원 검증 + 감시 핑:** RPO는 24시간이지만 시세는 Stats[]로 약 2주를 다시 채울 수 있어 실질 손실이 작다.

---

## 3. 목표 구조

```
                         ┌─────────────── worker (role=worker) ────────────────┐
                         │ CatalogReconciler  기동 시 카탈로그 ↔ DB 맞춤 (D4)      │
   로스트아크 API ◀──────┤ PriceCollector · DetailStatsBackfill · NewsPoller     │
        ▲                │   └ 모든 호출 → ApiCallGate(우선순위·예약) (D5)          │
        │                │   └ 원본 → api_raw_response (30일) (D2)                 │
        │                │   └ 품목별 결과 → collection_item_result (D2)            │
        │                └──────────────┬──────────────────────────────────────┘
        │                               │ write
        │                PostgreSQL ◀───┤ price_snapshot(+recent_price) · item_daily_stats(+trade_count) (D3)
        │                Redis ◀────────┘ 토큰 버킷 · 최신가 캐시 삭제 · 뉴스 스냅샷 · 공지 확인 시각
        │                               │ read
        │                ┌──────────────┴─────────── api (role=api) ─────────────┐
        └────────────────┤ 조회 · 타임라인 · event-impact · 관리자 · 헬스           │
         (사용자 검색만)   │ MarketSearch(on-demand) → ApiCallGate                  │
                         └──────────────▲──────────────────────────────────────┘
                                        │ /api/*
                                  caddy (정적 파일 + 리버스 프록시)
```

- **같은 jar, 같은 이미지**를 쓴다. 프로세스마다 켜는 빈만 다르다(D1). 마이크로서비스가 아니다. DB, 스키마, 코드베이스가 모두 하나다.
- 두 프로세스가 공유하는 상태는 이미 전부 외부에 있다. 토큰 버킷, 최신가 캐시, 뉴스, 검색 캐시, 공지 확인 시각은 Redis에, 나머지는 PostgreSQL에 있다. 그래서 분리해도 **프로세스 메모리에 있던 상태가 깨질 일이 없다**(2026-12-29 코드로 확인).

---

## 4. 설계 결정

### D1. 실행 역할 분리 — `api` / `worker`
- **결정:** `app.role` 속성(`api` | `worker` | `all`)을 둔다.
  - 스케줄러와 기동 러너(수집, 백필, 뉴스 poller, 카탈로그 정합)는 `worker`와 `all`에서만 빈으로 등록한다.
  - 조회와 관리자 컨트롤러는 `api`와 `all`에서만 등록한다.
  - compose는 같은 이미지로 `api`와 `worker` 두 서비스를 띄운다.
  - 로컬 개발과 테스트는 `all`을 기본값으로 둬서 지금과 같게 동작한다.
- **이유:**
  - 서빙 배포와 장애가 수집에 번지지 않는다(Core Value).
  - 기동 직후 예산 경쟁도 "API 배포는 수집과 무관"이 되면서 구조적으로 사라진다.
  - worker는 자주 배포하지 않아도 된다.
- **기각한 대안:**
  - (a) 별도 수집 서비스로 분리: MSA 제외 제약에 걸린다. 스키마를 공유해야 해서 이득도 없다.
  - (b) 한 프로세스에서 스케줄러 스레드풀만 늘리기: 재시작 문제가 남는다.
  - (c) ShedLock 등 분산 락: 인스턴스가 하나라 불필요하다. worker는 항상 1개만 띄운다.
- **영향과 주의:**
  - ⚠️ **메모리:** 메모리 상한이 없으면 JVM 두 개가 각자 **호스트 메모리**를 기준으로 힙을 잡아 메모리가 부족해진다. 그래서 서비스별로 `mem_limit` 768MB를 두고, 힙은 그 60%로 제한한다(P3 이전에는 상한 없이 75%였다). VM은 RAM 4GB, OCPU 1개다(§7 Q1).
  - **배포 job:** 앱이 바뀌면 둘 다 교체하고, 화면만 바뀌면 둘 다 건드리지 않는다(D6).
  - **새 worker가 못 뜨면** 이전 api는 계속 응답하지만, 이전 worker는 이미 내려가 있어 **수집은 멈춘다.** 배포 스크립트가 이전 worker로 되돌린다(D6).
  - **재부팅과 `latest`:** 재부팅하면 돌던 컨테이너가 같은 이미지로 다시 뜬다(운영 VM에는 systemd 유닛이 없다). 태그 없는 수동 명령은 VM의 `latest`를 쓰므로, 배포가 확인을 통과할 때마다 `latest`를 그 이미지로 옮긴다. 옮기지 않으면 역할을 모르는 옛 이미지가 두 컨테이너에서 모두 수집할 수 있다.
  - Flyway는 **한쪽에서만** 실행한다(worker). 두 프로세스가 동시에 기동해도 Flyway 락이 막아 주지만, 책임 주체를 하나로 둔다.
  - **배포 순서(P3 실측으로 확정):** `up --wait worker`로 worker만 교체해 정상 기동을 확인한 뒤 api를 교체한다. 처음에는 compose의 `depends_on: worker(healthy)`로 순서를 맡겼지만, compose는 바뀐 컨테이너를 모두 내린 뒤 순서대로 띄운다. 그래서 worker가 뜨는 동안 이전 api까지 꺼졌고(로컬 실측 32초), worker가 못 뜨면 api도 뜨지 못했다. 단계를 나누니 끊김이 13초로 줄었고, 새 worker가 못 떠도 이전 api가 계속 응답한다.
  - **배포 직후 수집 겹침:** 이전 worker가 1분 안에 수집을 성공으로 끝냈으면 새 worker의 첫 수집을 건너뛴다. 일부 실패했거나 중간에 끊긴 수집이면 바로 다시 수집하므로 그때는 여전히 겹칠 수 있다(다음 틱에 회복). 2026-12-29 배포 직후 첫 수집이 26품목을 놓쳤고(PARTIAL_SUCCESS), 직전 수집과 약 1분 안에 겹친 것이 원인으로 보인다(실행 시각으로 추정, 서버 로그는 확인하지 않음). 토큰 버킷은 용량 90에 분당 90개를 채우므로 1분에 최대 180회까지 내보낼 수 있어 이 경우를 막지 못한다(버킷 자체는 P6에서 다룬다). 기다렸다가 수집하는 방법은 기동 60초 뒤에 도는 백필과 다시 겹쳐서 택하지 않았다.
  - **자정 직후 한 번 더 수집:** 로스트아크는 자정부터 몇 분 동안 200에 빈 목록을 준다. 운영 기록 60일(2026-11~12)에서 0시 0~2분 수집은 한 번도 시세를 받지 못했고, 3~6분은 비거나 일부만 온 날이 있었고, 7분부터는 전부 왔다. 통째로 빈 날만 20일이다. 그래서 매일 0시 8분에 수집을 한 번 더 한다. 빈 품목만 골라 1분마다 다시 부르는 방법은 상태와 횟수를 따로 관리해야 하고, 정규 틱을 자정 뒤로 미루는 방법은 멀쩡히 받을 수 있는 5~6분대 시세까지 버려서 택하지 않았다.
  - 헬스: worker는 HTTP를 외부에 노출하지 않는다. compose healthcheck만 내부 actuator로 한다. `/api/health/collection`은 DB 기반이라 api에서 그대로 응답한다.

### D2. 원본 적재와 품목별 결과
- **결정:**
  - `api_raw_response`: 수집, 백필, 뉴스 호출 1건마다 1행(재시도도 각각 1행, 응답을 받지 못한 호출은 `http_status`가 NULL). 이용자의 실시간 검색은 남기지 않는다. 컬럼은 `id, called_at, endpoint, request_key, http_status, payload JSONB, collection_run_id NULL`. **30일 보존**이며 매일 오래된 행을 지운다.
  - `collection_item_result`: 틱 × 품목마다 1행. 컬럼은 `collection_run_id, tracked_item_id, outcome(SUCCESS|NO_LISTING|NOT_FOUND|RATE_LIMITED|TRANSIENT|AUTH|CLIENT_ERROR|TIMEOUT|ERROR), min_price NULL`. 보존 기간은 같다. `ERROR`는 응답 해석 실패처럼 나머지에 속하지 않는 예외다(P4 구현 때 추가).
  - 용량 추정: 하루 원본은 틱당 57건 × 144틱 ≈ 8,200건(건당 수 KB), 품목 결과는 하루 약 1.3만 행이다. 30일이면 수백 MB로 Always Free에 무리가 없다(§7 Q2). 비슷한 크기로 만든 30일치(원본 24.6만 행, 결과 38만 행)는 원본 202MB, 결과 47MB였다. 실제 크기는 배포 1주 뒤에 잰다.
  - **백업:** 원본의 내용은 백업에서 뺀다. 같은 30일치 덤프가 51.6MB에서 2.1MB로 준다. 품목별 결과는 작아서 그대로 둔다.
- **이유:**
  - API 형식이 바뀌어도 **지난 응답을 다시 해석할 수 있다.** 장애 분석이 "로그를 뒤지는 일"에서 "SQL 한 줄"로 바뀐다.
  - 매물 없음이 데이터로 남아 설정 오류(#52 리뷰 지적)를 잡을 수 있다.
- **기각한 대안:**
  - (a) 원본을 파일이나 오브젝트 스토리지에 저장: 조회와 조인이 어렵고 운영 요소가 하나 늘어난다.
  - (b) 원본을 영구 보존: 재해석이 필요한 기간은 길어야 수주다. 원본을 오래 쌓을 이유가 없다.
- **주의:**
  - 원본 저장 실패가 수집을 깨뜨리면 안 된다(fail-open, 기존 백필 캡처와 같은 원칙). 그래서 원본은 전용 스레드 하나가 뒤에서 저장하고, 200건 넘게 밀리면 새 원본을 버린다. 품목별 결과는 수집 실행을 마무리한 뒤에 저장한다.
  - 응답에 키가 들어 있지 않음을 확인한다. 요청 헤더는 저장하지 않는다. 실제 API 응답은 배포 후 `SELECT count(*) FROM api_raw_response WHERE payload::text ~ 'eyJ[A-Za-z0-9_-]+[.]'`가 0인지로 확인한다.

### D3. 정규화 확장 — 거래량과 최근 거래가
- **결정:** `item_daily_stats.trade_count BIGINT NULL`과 `price_snapshot.recent_price BIGINT NULL`을 추가한다(expand-only).
  - 상세 백필이 Stats[]의 `TradeCount`를 채운다.
  - 전일 평균가(`YDayAvgPrice`) 캡처에는 거래량이 없으므로 NULL로 둔다. 유니크 키가 `(품목, 날짜, source)`라 `YDAY_AVG` 행과 `DETAIL_STATS` 행은 따로 저장된다. **거래량은 `DETAIL_STATS` 행에서만 읽는다.**
- **이유:** event-impact가 "가격 변화율 + 그 기간의 거래량"을 함께 보여줄 수 있다. 거래량이 적은 변동을 걸러내는 근거가 된다.
- **⏰ 시간 민감:** Stats[]는 약 2주치만 준다. **먼저 배포할수록 과거 거래량을 더 많이 채울 수 있다.** 지금 배포하면 2부 출시일(12/23)부터의 거래량도 아직 받을 수 있다(2027-01-05 전후까지). 그래서 실행 순서상 **가장 먼저** 한다(§6 P1).
- **기각한 대안:** 거래량을 원본(D2)에서만 꺼내 쓰기. 원본은 30일 보존이고, 분석 쿼리마다 JSON을 파싱해야 한다.

### D4. 선언적 카탈로그 — 명단 파일 하나로 수집 목록 관리
- **결정:**
  - 수집할 품목은 `src/main/resources/catalog/watchlist.yml` **한 곳에서만** 정한다. 키는 `(external_item_id, trade_remain_count)`이고, 메타는 이름, 카테고리, 아이콘, 그룹, 역할군이다.
  - worker가 기동할 때 `CatalogReconciler`가 DB를 명단에 맞춘다. 규칙은 하나다: **명단에 있으면 수집하고, 없으면 멈춘다.**
    - 명단에만 있으면 insert한다.
    - 둘 다 있으면 메타를 갱신하고 `active=true`로 둔다. 뺐던 품목을 다시 넣으면 같은 행이 켜져 시세가 이어진다.
    - 명단에 없으면 `active=false`로 둔다. 행과 시세는 지우지 않는다(1부 품목도 이 상태로 보관).
  - 관리자 화면의 품목 등록, 중단, 재활성(`POST`, `DELETE /api/admin/items`)을 없애고 목록은 읽기 전용으로 남긴다. 이벤트와 쿠폰 관리는 그대로 둔다.
  - 안전장치 두 개: ① 명단이 비었거나 한 줄이라도 잘못되면 아무것도 바꾸지 않는다. ② 한 번에 `catalog.max-deactivations`(10)개보다 많이 멈추게 되면 적용하지 않는다. 두 경우 모두 오류 로그를 남기고, 수집은 DB에 있는 품목으로 계속한다.
  - 처음 배포할 때는 `catalog.apply=false`로 비교만 했다. 2026-12-29 운영 로그에서 바뀔 것이 0건임을 확인하고 켰다.
- **이유:**
  - 3부 같은 개편에서 **YAML diff 하나**로 리뷰와 반영이 끝난다.
  - V7, V10, V11 같은 데이터 마이그레이션이 필요 없어진다. 스키마 변경은 계속 마이그레이션으로 한다.
  - 써 보니 공식 API에 있는 품목 말고 관리자가 손으로 등록할 일이 없었다. 쓰는 곳이 하나면 "누가 바꾼 값이 우선인가"를 정할 필요도 없다.
- **기각한 대안:**
  - (a) 지금처럼 Java 리스트 + insert-only: 문제 D의 원인이다.
  - (b) API 카테고리 전체 크롤링으로 자동 발견: 페이지당 10건이라 호출 비용이 크다. 추적 대상은 사람의 큐레이션(인터뷰 결정)이다.
  - (c) 관리자 화면만 원본으로 삼기: 리뷰할 수 없고, 새 환경(dev, seed, 테스트)을 재현하기 어렵다.
  - (d) 명단과 관리자 등록을 함께 두고 `managed` 컬럼으로 구분하기(이 문서의 처음 결정): 쓰지 않는 기능 때문에 컬럼과 우선순위 규칙이 늘어난다. 2026-12-29에 사용자와 다시 정했다.
- **수집 현황:** 읽기 전용 목록 대신 `collection_item_result`(D2)로 "어떤 품목이 왜 비었고 마지막 시세가 언제인지"를 관리자에게 알려 준다(`CollectionStatusService`, `/api/admin/collection`).

### D5. API 호출 게이트 — 예산 규칙 한 곳에
- **결정:** 로스트아크 호출은 재시도와 소식까지 모두 `ApiCallGate`를 지난다. 공용 HTTP 클라이언트의 인터셉터(`ApiCallGateInterceptor`)가 실제 호출마다 부르므로 호출하는 쪽이 잊을 수 없고, 종류(`Priority`)를 표시하지 않은 호출은 바로 실패한다.

  | 종류 | 쓸 수 있는 토큰 | 토큰이 없으면 |
  |---|---|---|
  | `COLLECT` 시세 수집 | 남은 것 전부 | 바로 `RATE_LIMITED`. 다음 틱이 다시 받는다 |
  | `USER_SEARCH` 이용자 검색 | 수집 몫을 뺀 나머지 | 바로 429. 화면이 잠시 뒤 다시 시도한다 |
  | `BACKFILL` / `NEWS` | 수집 몫을 뺀 나머지 | 최대 30초 기다린다. 백필은 그래도 없으면 그 실행을 멈춘다. 기다리는 동안 수집이 밀리지 않게 별도 스레드에서 돈다 |

  - **수집 몫 = 다음 수집의 호출 수 − 그때까지 저절로 채워질 토큰.** 57회면 수집 38초 전부터 늘어나 수집 시각에 57개가 된다. worker가 수집을 마칠 때마다 호출 수와 다음 시각을 Redis에 적으므로 명단이 바뀌면 따라간다. 그 시각이 지났으면(수집 중이거나 늦어짐) 전부 남긴다.
  - **429를 받으면 모두 멈춘다.** `Retry-After`만큼(없으면 60초, 최대 5분) api와 worker가 함께 멈춘다. 그래서 429는 재시도하지 않는다. 전에는 수집 스레드가 기다리다 5초 제한에 걸려 `TIMEOUT`으로 잘못 기록됐다.
  - 판단은 모두 기존 Lua 스크립트 안에서 하므로 원자성이 유지된다.
- **이유:**
  - 품목이 늘어도 수집 몫을 보장한다.
  - 흩어진 예산 규칙(F)이 한 클래스로 모여 테스트하고 설명하기 쉬워진다.
  - 버킷이 Redis에 있으므로 api와 worker 두 프로세스가 같은 예산을 공정하게 나눈다(D1과 맞물림).
- **기각한 대안:**
  - (a) 소비자별로 버킷 분리: 실제 한도는 키당 하나라 합계를 보장하지 못한다.
  - (b) 큐와 단일 디스패처: 사용자 검색의 지연이 커지고 구현이 무겁다.
  - (c) 수집 몫 57개를 항상 남기기(처음 설계): 수집 직후 남은 토큰이 33개라 검색이 16초, 모험의 서(약 14회)가 25초 막힌다. 화면의 자동 재시도(약 13초)보다 길어 오류 화면이 뜬다.
- **남는 한계:**
  - 토큰 버킷은 1분 평균을 지킬 뿐이다. 가득 찬 90개를 한꺼번에 쓰고 채워지는 대로 또 쓰면 1분에 100회를 넘을 수 있다. 그때는 429를 받고 멈춘다.
  - 배포 직후 첫 수집은 이전 worker가 적어 둔 시각을 기준으로 하므로 몫을 보장하지 않는다.
  - 수집 한 번의 호출이 90회를 넘으면 버킷 크기를 넘으므로 나눠 부르는 방식이 따로 필요하다(지금 57회).

### D6. 배포 안전장치
- **결정:**
  - (a) **실패하면 스스로 되돌린다.** 교체, 확인, 롤백을 VM에서 도는 `scripts/deploy.sh` 하나가 맡는다. 새 구성과 태그는 `.new` 파일로 띄우고, 확인을 통과해야 "정상 버전" 파일(`docker-compose.prod.yml`, `.deploy-tags`)을 바꾼다. 실패하면 이 두 파일로 다시 띄우고 job을 실패로 끝낸다.
  - (b) **바뀐 것만 교체한다.** 앱과 화면의 태그를 나누고, 태그는 "그 이미지에 들어가는 파일을 마지막으로 바꾼 main 커밋"으로 정한다. 화면만 바뀌면 앱 태그가 그대로라서 compose가 앱을 건드리지 않는다.
  - (c) CI의 `deploy-files` job이 Caddyfile(`caddy validate`)과 셸 스크립트(`shellcheck`)를 검사한다.
  - (d) PR 템플릿에 마이그레이션 체크리스트를 둔다. 항목은 추가만 하는지, 새 컬럼이 비어 있어도 되는지, "데이터가 들어간 뒤 이전 버전이 안전한가"(#52 사례), 되돌리기 전에 실행할 SQL이다.
  - (e) 앱이 종료 신호를 받게 한다(Dockerfile의 `exec`). 그전에는 신호가 `sh`에서 멈춰 도커가 매번 10초를 기다렸다가 강제로 껐다.
- **기각한 대안:**
  - 롤백을 GitHub Actions 단계로 두기: 배포 도중 연결이 끊기면 되돌릴 주체가 없어진다. VM에서 돌면 연결과 상관없이 끝까지 간다.
  - 직전 push와 비교해 바뀐 쪽 정하기: 앞선 배포를 승인하지 않고 넘어가면, 그때 바뀐 앱이 다음 배포에서 조용히 빠진다.
  - 새 버전을 옆에 띄워 놓고 옮겨 타기(blue-green): 수집이 두 번 돌면 API 한도를 넘고, 4GB VM에 JVM을 하나 더 띄울 여유가 없다.
- **영향과 주의:**
  - ⚠️ 자동 롤백은 **이미지와 구성만** 되돌린다. Flyway는 내려가지 않으므로, (d)의 추가만 하는 규칙이 자동 롤백의 전제다.
  - 바깥에서 보는 공개 스모크는 마지막 확인으로만 남긴다. VM 안에서는 정상인데 바깥에서만 실패하면 DNS나 방화벽 문제라 되돌려도 낫지 않는다.
  - `postgres`와 `redis` 이미지는 배포할 때 받지 않는다. 새 패치가 나온 날의 화면 배포가 DB를 재시작시키지 않게 하기 위해서다. 올릴 때는 직접 한다(런북 §10).
  - 이미지를 매번 새로 만들지 않으므로, 베이스 이미지의 보안 패치는 그쪽 파일이 바뀔 때 함께 들어간다.

### D7. 이벤트 자동 등록 — 주간 업데이트 공지
- **결정:**
  - worker가 한 시간마다 공식 공지 목록을 훑어, 주간 업데이트 공지("○월 ○일(수) 업데이트 내역 안내", "정기 점검 완료 안내") 중 아직 없는 것을 게임 이벤트로 등록한다(`UpdateEventRegistrar`).
  - 종류와 이름은 공지 본문으로 정한다(`UpdateNoticeClassifier`). 공지가 새로 나온 것을 "○○ 추가"라는 한 줄 제목으로 알리므로 제목 줄만 본다. API는 공지의 제목과 주소만 주므로 본문은 공식 홈페이지에서 읽는다.
  - 공지 주소를 `game_event.source_url`(V15)에 남겨 같은 공지를 두 번 등록하지 않는다. 관리자가 그날의 패치를 이미 등록했으면 건너뛴다.
  - 한 번 등록한 이벤트는 다시 건드리지 않는다. 종류가 틀리면 관리자가 고치고, 고친 내용은 그대로 남는다.
  - 본문을 읽지 못하면 한 시간마다 다시 시도하고, 공지가 올라온 지 하루가 지나도 못 읽으면 일반 패치로 등록한 뒤 경고 로그를 남긴다. 날짜는 공지 목록에 있으므로 맞다.
- **이유:**
  - 손으로 등록하니 빠졌다. 2026년 12월의 수요일 다섯 번 중 세 번(9일, 16일, 30일)이 비어 있었다.
  - 규칙은 2025-07-30부터 2026-12-30까지의 주간 공지 75개로 만들었다. 직접 등록해 둔 23개(2026-07-08 이후)와 종류가 모두 같았다.
- **기각한 대안:**
  - (a) 제목만 보고 모두 일반 패치로 등록: 이벤트 전후의 가격 변화를 종류별로 볼 수 없다.
  - (b) 수요일 10시에 한 번만 확인: 점검이 길어지거나 그때 서버가 꺼져 있으면 그 주가 빠진다.
- **남는 한계:**
  - 규칙을 만든 공지로 규칙을 확인했다. 공지를 쓰는 방식이 바뀌면 틀릴 수 있고, 대규모 업데이트는 예가 하나뿐이다.
  - 여러 가지가 같은 날 나오면 하나만 등록한다. 신규 클래스, 레이드, 밸런스 패치 순으로 고른다.
  - 로아ON과 시즌 종료는 주간 공지에 나오지 않아 직접 등록한다.
  - 자동으로 등록한 이벤트를 지우면 다음 확인 때 다시 등록된다.
- **살아 있는지 확인:** 공지 목록을 마지막으로 읽은 시각을 Redis에 남겨(`NoticeCheckTime`) 관리자 화면에 보여 준다. 새 공지가 없는 주에도 멈췄는지 알 수 있다.

### D8. 방문자 수 — 하루에 숫자 하나
- **결정:** 브라우저가 그날 처음 사이트를 열면 `POST /api/visits`를 한 번 부르고, 서버는 `daily_visit`(V16)의 그날 숫자를 1 늘린다. "오늘 이미 알렸는지"는 브라우저가 날짜 하나로 기억한다.
- **이유:**
  - 누가 왔는지 알 필요가 없다. IP나 쿠키를 저장하지 않으므로 개인정보를 다루지 않는다.
  - 숫자를 읽고 쓰는 일을 DB가 한 문장(`ON CONFLICT DO UPDATE`)으로 하므로, 여러 명이 동시에 들어와도 빠지지 않는다.
- **기각한 대안:**
  - (a) 구글 애널리틱스 같은 외부 도구: 외부 스크립트를 허용하도록 보안 정책(CSP)을 넓혀야 하고, 방문자 정보가 밖으로 나간다.
  - (b) IP로 중복 제거: 휴대폰은 IP가 자주 바뀌고 한 IP를 여럿이 쓰기도 해서 정확하지 않은데, 개인정보만 다루게 된다.
- **남는 한계:**
  - 사람이 아니라 브라우저를 센다. 한 사람이 PC와 휴대폰으로 들어오면 2명이다.
  - 탭을 열어 둔 채 날이 바뀌면, 새로고침하기 전까지 다음 날 방문자로 세지 않는다.
  - 일부러 여러 번 부르면 숫자를 부풀릴 수 있다. 운영 참고용 숫자라 막지 않는다. 검색 로봇은 이름을 보고 뺀다.

---

## 5. 패키지 구조 (② 개편 목표)

원칙: **도메인 > 계층**. 각 도메인 안에 `controller/`, `service/`, `repository/`, `domain/`, `dto/`를 둔다. 외부 API 연동과 공통 관심사는 별도 최상위 패키지로 둔다. 역할 분리(D1)는 패키지가 아니라 **빈 등록 조건**으로 한다. 같은 도메인의 쓰기는 worker에서, 읽기는 api에서 쓴다.

```
com.lostark.tracker
├── item/          수집 대상(카탈로그)
│   ├── controller/   ItemController, admin/AdminItemController
│   ├── service/      AdminItemService, CatalogReconciler · WatchlistCatalog · CatalogItem(D4)
│   ├── repository/   TrackedItemRepository
│   ├── domain/       TrackedItem
│   └── dto/          TrackedItemResponse
├── price/         시계열 저장·조회
│   ├── controller/   PricesController
│   ├── service/      LatestPriceService, LatestPriceCache, WindowQueryService, DownsampleService
│   ├── repository/   PriceSnapshotRepository, PriceBucketView, ItemDailyStatRepository
│   ├── domain/       PriceSnapshot, ItemDailyStat, DailyStatSource
│   └── dto/          PricePoint, SnapshotPoint, DailyStatPoint, TimelineResponse, LatestPriceResponse
├── collection/    수집 실행 (worker)
│   ├── controller/   HealthController, admin/AdminCollectionController
│   ├── service/      PriceCollector, ItemFetchService(+ItemFetchResult), BackfillCaptureService,
│   │                 DetailStatsBackfillRunner, RawResponseRecorder · CollectionRecordCleaner(D2),
│   │                 CollectionHealthService, CollectionStatusService, CollectionHeartbeat
│   ├── repository/   CollectionRunRepository, CollectionItemResultRepository · ApiRawResponseRepository(D2), MissingPriceView
│   ├── domain/       CollectionRun, CollectionItemResult · ItemOutcome · ApiRawResponse(D2)
│   ├── dto/          CollectionHealthResponse, CollectionRunResponse, MissingPriceResponse · MissingPricesResponse
│   └── config/       CollectionConfig, MonitoringConfig
├── event/         게임 이벤트 · 이벤트 영향
│   ├── controller/   EventImpactController, admin/AdminEventController
│   ├── service/      EventImpactService, AdminEventService,
│   │                 UpdateEventRegistrar · UpdateNoticeClassifier · NoticeCheckTime(D7)
│   ├── repository/   GameEventRepository
│   ├── domain/       GameEvent, EventType
│   └── dto/          EventPoint, EventImpactItem, EventImpactResponse, EnrichedEventImpactResponse,
│                     GameEventRequest, GameEventResponse, AutoRegistrationResponse, AnchorSource
├── coupon/        controller(CouponController, admin/AdminCouponController) · service(AdminCouponService)
│                  · repository(CouponRepository) · domain(Coupon) · dto(CouponRequest, CouponResponse)
├── news/          controller(NewsController) · service(NewsService, NewsPoller) · client(LostarkNewsClient, NoticePageClient(D7)) · dto(NewsDtos)
├── visit/         방문자 수(D8) — controller(VisitController, admin/AdminVisitController) · service(VisitService)
│                  · repository(DailyVisitRepository) · domain(DailyVisit) · dto(DailyVisitResponse)
├── market/        거래소 실시간 검색 — controller(MarketController) · service(MarketSearchService)
│                  · dto(MarketOptionsResponse, MarketSearchItem, MarketSearchResponse)
├── lostark/       외부 API 연동 (도메인 아님)
│   ├── client/       LostarkApiClient, ApiClientConfig, RetryPolicy,
│   │                 RawResponseInterceptor · RawResponseSink · RecordedCall(D2), ApiCallGateInterceptor(D5)
│   ├── dto/          MarketItem, MarketItemsResponse, ItemDetailResponse, MarketStat
│   ├── error/        LostarkApiException, AuthApiException, RateLimitedApiException, TransientApiException,
│   │                 NonRetryableApiException
│   └── ratelimit/    RedisTokenBucket, RateLimiterConfig, ApiCallGate(D5)
├── common/        security(SecurityConfig, AdminSecretFilter, AdminAuthenticationEntryPoint)
│                  · web/error(ApiExceptionHandler, ApiErrorResponse, InvalidRequestException,
│                    ItemNotFoundException, ResourceNotFoundException) · config(CacheConfig, 역할 조건)
├── seed/          로컬 데모용 합성 데이터 (seed 프로필) — SeedDataRunner, SyntheticDemoData
├── spike/         API 검증용 (spike 프로필) — LostarkSpikeClient
└── LostarkPriceTrackerApplication (루트 유지)
```

- 위 배치는 2026-12-29 기준 `src/main/java`의 클래스 96개를 빠짐없이 배치한 결과다(스크립트로 대조).
- `news`만 `client/`를 따로 둔다. 뉴스 API는 거래소 API와 응답 형식이 달라서다. 공통 레이트리밋은 `lostark/ratelimit`을 쓴다.
- 프론트 페이지별 디렉터리 개편은 ② 계획서에서 따로 다룬다. 서버 설계와는 독립적이다.

---

## 6. 실행 순서 (PR 단위)

| 순서 | PR | 내용 | 마이그레이션 | 위험 | 검증 |
|---|---|---|---|---|---|
| **P1** ⏰ | 거래량·최근가 저장 (D3) | 컬럼 2개 추가, 백필과 수집기가 채움, 타임라인 API에 거래량 노출(화면은 UI 단계에서) | V12 expand | 낮음 | IT + 배포 후 12/23~ 거래량 채움 확인 |
| P2 | 패키지 이동 (동작 보존) | §5 구조로 **이동만** 한다. 로직 변경 금지, import만 바뀜 | 없음 | 중간(범위가 넓음) | 전체 테스트 무수정 통과 + 운영 응답 비교 |
| P3 | 역할 분리 (D1) | `app.role` 조건, compose `api`/`worker`, 서비스별 `mem_limit`, Flyway는 worker | 없음 | 중간(배포 구조 변경) | 로컬 compose로 두 역할 기동, 수집 중 api 재시작 테스트 |
| P4 | 원본 적재 + 품목별 결과 (D2) | 테이블 2개, 기록기, 30일 정리 작업 | V13 expand | 낮음 | IT + 용량 1주 관찰 |
| P5 | 선언적 카탈로그 (D4) | YAML 명단, `CatalogReconciler`가 시더를 대체, 관리자 품목 등록·중단 제거. 배포 두 번: ① 비교만 ② 적용 | 없음 | 중간(운영 목록 정합) | ①의 운영 로그에서 바뀔 것이 0건인지 확인한 뒤 ② |
| P6 | 호출 게이트 (D5) | `ApiCallGate`와 인터셉터, 수집이 가까울 때만 몫 남기기, 429를 받으면 모두 멈춤, 재시도·소식도 토큰 사용 | 없음 | 낮음 | 단위 테스트(종류·몫·429) + 배포 후 RATE_LIMITED 0 확인 |
| P7 | 배포 안전장치 (D6) | 자동 롤백(새 worker가 못 뜨면 이전 worker 복구 포함), 화면만 바뀐 배포는 caddy만 교체, `caddy validate`, PR 템플릿 | 없음 | 낮음 | 일부러 스모크를 실패시켜 롤백 리허설(로컬 또는 수동 실행) |

- **P1을 맨 앞에 둔 이유:** 거래량은 지나간 날짜를 약 2주까지만 소급할 수 있다. 다른 PR은 늦어져도 잃는 것이 없다.
- **P2를 P3보다 먼저 하는 이유:** 역할별 빈 조건을 새 패키지 기준으로 한 번에 붙이기 위해서다.
- 각 PR은 기존 규칙(`renewal/*` 짧은 브랜치 → PR CI → main → 배포 승인)을 따른다.

---

## 7. 결정 사항 (2026-12-29 사용자 확정)

| # | 질문 | 결정 |
|---|---|---|
| Q1 | VM 실제 RAM | **4GB, OCPU 1개**(VM.Standard.A1.Flex, OCI 콘솔에서 확인). P3을 진행한다. 메모리 상한은 api 768MB / worker 768MB로 시작하고, P3에서 실사용량을 재서 조정한다. OCPU가 1개라 두 JVM을 동시에 기동하면 느려질 수 있으므로 기동 시간도 함께 잰다 |
| Q2 | 원본과 품목별 결과의 보존 기간 | 30일 |
| Q3 | 카탈로그 파일 형식 | YAML |
| Q4 | 관리자가 끈 카탈로그 품목을 정합 작업이 다시 켜는가 | 해당 없음. 관리자 화면의 품목 등록·중단을 없애고 명단 파일만 쓴다(2026-12-29 변경, D4) |
| Q5 | `recent_price` 저장 | 거래량과 함께 추가한다 |

---

## 8. 면접에서 설명할 포인트

- **"수집은 서빙과 운명을 같이하지 않는다":** 같은 코드를 역할로 분리했다. 공유 상태는 전부 Redis와 DB에 있어서 가능했다. MSA를 택하지 않은 이유도 함께 설명한다.
- **"외부 API는 언젠가 바뀐다":** 원본을 30일 보존해 재해석할 수 있게 했다. 실제로 2부 개편 때 겪은 문제다.
- **"설정이 아니라 선언":** 수집 목록을 명단 파일로 두고 기동 시 DB를 맞춘다. 데이터 마이그레이션 3번(V7, V10, V11)을 겪은 뒤 내린 결정이다.
- **"예산은 한 곳에서":** 키당 분당 100회를 우선순위로 나누고, 수집 몫은 수집이 가까울 때만 남긴다. Redis Lua로 원자성을 지키고 두 프로세스가 공유한다.
