-- API가 이미 주는데 버리던 두 값을 저장한다(docs/renewal/architecture-v2.md D3). 추가 API 호출은 없다.
--
-- trade_count: 상세 Stats[]의 일별 거래량(TradeCount). source = DETAIL_STATS 행에만 있고, YDAY_AVG 행은 API가
--   거래량을 주지 않아 NULL이다. Stats[]가 최근 약 2주만 주므로 그보다 오래된 기존 행도 NULL로 남는다.
-- recent_price: 검색 응답의 최근 거래가(RecentPrice). 이 컬럼이 생기기 전 스냅샷은 NULL이다.
--
-- expand-only: 둘 다 nullable이라 이전 이미지로 되돌려도 읽기·쓰기가 그대로 동작한다.
ALTER TABLE item_daily_stats ADD COLUMN trade_count BIGINT;

ALTER TABLE price_snapshot ADD COLUMN recent_price BIGINT;
