-- 거래가 없던 날이 "평균 0골드"로 저장된 행을 지운다.
--
-- 거래소는 어제 거래가 없던 품목의 YDayAvgPrice를 0으로 주는데, 수집기가 null만 거르고 0은 그대로 저장했다. 그래서
-- 차트가 그날 바닥으로 떨어졌다. 앞으로는 BackfillCaptureService가 저장하지 않는다.
--
-- 시세 기록이 아니라 잘못된 값이라 지운다. 행이 없는 날은 화면이 원래 "값 없음"으로 다루므로 이전 버전 앱도 그대로 돈다.
DELETE FROM item_daily_stats WHERE avg_price <= 0;
