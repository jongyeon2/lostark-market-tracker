-- 하루에 몇 명이 다녀갔는지 센다(docs/renewal/architecture-v2.md D8). 하루에 한 행이고 숫자만 저장한다.
-- IP나 브라우저 정보처럼 누구인지 알 수 있는 값은 저장하지 않는다.
--
-- expand-only: 새 테이블만 추가하므로 이전 이미지로 되돌려도 영향이 없다.
CREATE TABLE daily_visit (
    visit_date DATE    PRIMARY KEY,
    visitors   INTEGER NOT NULL
);
