-- 2부 주문서(마력 주입 주문서)·에스더의 기운은 Id 하나에 거래 조건별 품목이 묶여 있다 — 같은 Id가
-- TradeRemainCount(0 = 구매 후 거래 불가, 1 = 구매 시 1회 가능, 2 = 구매 시 2회 가능)로만 구분되고,
-- 시세도 조건마다 다르다(docs/renewal/part2-domain.md §6.3). 그래서 추적 품목의 식별자를
-- external_item_id 하나에서 (external_item_id, trade_remain_count)로 넓힌다.
--
-- expand-only: 컬럼은 nullable이고 기존 41품목은 NULL(= 거래 조건 구분 없는 일반 품목)로 남아 동작이 그대로다.
--
-- 왜 NULLS NOT DISTINCT인가(PostgreSQL 15+, 운영·테스트 모두 postgres:16): 기본 UNIQUE는 NULL끼리를 서로 다르다고
-- 봐서, 일반 품목(trade_remain_count NULL)의 같은 external_item_id 중복을 더 이상 막지 못한다. V3가 지키던 불변식
-- "일반 품목은 Id당 하나"를 유지하려면 NULL도 같은 값으로 취급해야 한다.
ALTER TABLE tracked_item ADD COLUMN trade_remain_count INTEGER;

ALTER TABLE tracked_item DROP CONSTRAINT uq_tracked_item_external_id;

ALTER TABLE tracked_item
    ADD CONSTRAINT uq_tracked_item_external_id_trade_remain
        UNIQUE NULLS NOT DISTINCT (external_item_id, trade_remain_count);
