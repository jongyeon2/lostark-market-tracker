-- 로스트아크 2부(2026-12-23) 개편으로 1부 재련 계열 품목이 게임에서 제거·교체되었다
-- (공지 「12월 23일(수) 업데이트 내역 안내」 — 운명의 파괴석/수호석/돌파석/파편, 아비도스 융화 재료,
-- 숨결, 야금술·재봉술, 상급 재련 재료). 운영 실측: 이 29품목은 2026-12-22 17:59 UTC 이후 수집 0건,
-- 매 수집이 PARTIAL_SUCCESS(24/53). docs/renewal/part2-domain.md §2.
--
-- 왜 DELETE가 아니라 active=false인가: price_snapshot·item_daily_stat의 1부 시세 기록(2026-07 ~ 12-23)은
-- '1부 시세 기록' 아카이브로 노출할 자산이다. 비활성화하면 수집 대상(findByActiveTrue)과 /api/items 목록에서
-- 빠지지만, id 기반 조회(/api/items/{id}/prices 등)와 이력 행은 그대로 남는다.
--
-- 왜 그룹 기준인가(V7 선례): 대상은 '1부 재련 그룹' 자체다. 세 그룹은 2부 품목을 담지 않으며(2부 재련 재료는
-- 스파이크 후 새 그룹으로 추가), 그룹 기준이라 dev DB의 레거시 행까지 함께 비활성화되고 재실행해도 멱등하다.
-- WatchlistSeeder는 insert-only라 시더 소스에서 빼는 것만으로는 기존 행이 바뀌지 않는다 — 이 마이그레이션이 유일한 경로.
UPDATE tracked_item
SET active = false
WHERE item_group IN ('재련재료', '상급재련', '재련보조');
