package com.lostark.tracker.collection.service;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.price.domain.DailyStatSource;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 수집 틱에 얹혀, 이미 받아 온 목록 응답에 들어 있는 전일 체결 평균가({@code YDayAvgPrice})를
 * {@code item_daily_stats}에 저장한다(source=YDAY_AVG, D-01 소스 ①, BACKFILL-01). 각인서를 포함한 모든 품목의 일별
 * 평균 시계열을 추가 API 호출 없이 앞으로 쌓아 간다.
 *
 * <p><b>Fail-open (BACKFILL-04):</b> 스냅샷이 저장된 뒤에 실행되고 런타임 오류는 모두 삼킨다. 백필 문제가 시세
 * 수집을 깨뜨려서는 안 된다. 수집 로그 규칙에 맞춰 품목 id 외에는 아무것도 기록하지 않는다(API 키·요청 본문 없음).
 */
@Service
public class BackfillCaptureService {

    private static final Logger log = LoggerFactory.getLogger(BackfillCaptureService.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final ItemDailyStatRepository repository;
    private final Clock clock;

    public BackfillCaptureService(ItemDailyStatRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * 이 품목의 {@code YDayAvgPrice}를 KST 기준 전날 값으로 멱등 upsert한다. API가 값을 주지 않았거나 0이면 아무
     * 일도 하지 않는다. 0은 평균이 0골드라는 뜻이 아니라 어제 거래가 없었다는 뜻이다. 예외를 던지지 않으며, 실패는
     * 로그만 남기고 삼킨다(fail-open).
     */
    public void captureYDayAvg(TrackedItem item, ItemFetchResult result) {
        if (result.yDayAvgPrice() == null || result.yDayAvgPrice() <= 0) {
            return;
        }
        // YDayAvgPrice는 전날의 평균이므로 KST 기준 어제 날짜로 기록한다.
        LocalDate statDate = LocalDate.ofInstant(clock.instant(), KST).minusDays(1);
        try {
            repository.upsertDailyStat(item.getId(), statDate,
                    BigDecimal.valueOf(result.yDayAvgPrice()), DailyStatSource.YDAY_AVG.name());
        } catch (RuntimeException e) {
            log.warn("YDayAvgPrice backfill capture failed for item {}", item.getId(), e);
        }
    }
}
