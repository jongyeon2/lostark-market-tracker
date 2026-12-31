-- 공식 공지를 보고 자동으로 등록한 이벤트에 그 공지의 주소를 남긴다(UpdateEventRegistrar).
-- 같은 공지를 두 번 등록하지 않는 기준이다. 관리자가 직접 등록한 이벤트는 NULL이고, NULL은 여러 개여도 된다.
--
-- expand-only: 칸만 추가하므로 이전 이미지로 되돌려도 영향이 없다.
ALTER TABLE game_event
    ADD COLUMN source_url VARCHAR(500);

CREATE UNIQUE INDEX uq_game_event_source_url ON game_event (source_url);
