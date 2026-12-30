package com.lostark.tracker.price.service;

import com.lostark.tracker.price.dto.PriceSummaryResponse;
import com.lostark.tracker.price.dto.SnapshotPoint;
import com.lostark.tracker.price.repository.DailyPriceView;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 시세 표에 보여 줄 모든 품목의 가격, 24시간 전 대비 변동률, 최근 7일 흐름을 쿼리 한 번으로 만든다.
 *
 * <p><b>왜 24시간 전 가격과 비교하는가.</b> 어제 마지막 가격과 비교하면 자정 직후에는 비교할 시간이 몇 분뿐이라 대부분
 * 0%가 된다. 24시간 전과 비교하면 몇 시에 보아도 하루 동안의 변화다. 흐름의 점도 같은 간격으로 고르므로 선의 마지막
 * 구간과 변동률이 서로 어긋나지 않는다.
 *
 * <p>결과를 캐시하지 않는다. 품목마다 인덱스로 한 행씩만 찾아서 시세 200만 건에서도 몇 ms면 끝난다(2026-12-30 측정).
 */
@Service
public class PriceSummaryService {

    private static final int TREND_DAYS = 7;

    /**
     * 정확히 24시간 전에 모은 값이 없을 때 얼마나 더 앞까지 찾을지. 수요일 정기 점검으로 4시간 넘게 비는 때가 있어 그보다
     * 넉넉하게 둔다.
     */
    private static final int LOOKBACK_HOURS = 6;

    private static final int CHANGE_RATE_SCALE = 4;

    private final PriceSnapshotRepository priceSnapshotRepository;

    public PriceSummaryService(PriceSnapshotRepository priceSnapshotRepository) {
        this.priceSnapshotRepository = priceSnapshotRepository;
    }

    /** 모으고 있는 품목의 요약. 가격이 한 번도 없었던 품목은 빠진다. */
    public List<PriceSummaryResponse> summaries() {
        Map<Long, List<DailyPriceView>> byItem = priceSnapshotRepository
                .findDailyPricesOfActiveItems(TREND_DAYS, LOOKBACK_HOURS).stream()
                .collect(Collectors.groupingBy(DailyPriceView::getItemId, LinkedHashMap::new, Collectors.toList()));
        return byItem.values().stream().map(PriceSummaryService::toSummary).toList();
    }

    /** @param prices 한 품목의 가격(오래된 순). 마지막이 가장 최근 가격이다. */
    private static PriceSummaryResponse toSummary(List<DailyPriceView> prices) {
        List<SnapshotPoint> trend = prices.stream().map(SnapshotPoint::from).toList();
        SnapshotPoint latest = trend.getLast();
        Long dayAgoPrice = prices.stream()
                .filter(price -> price.getDaysAgo() == 1)
                .map(DailyPriceView::getMinPrice)
                .findFirst().orElse(null);
        return new PriceSummaryResponse(
                prices.getLast().getItemId(), latest.minPrice(), latest.collectedAt(),
                dayAgoPrice, changeRate(latest.minPrice(), dayAgoPrice), trend);
    }

    private static BigDecimal changeRate(long now, Long before) {
        if (before == null) {
            return null;
        }
        return BigDecimal.valueOf(now)
                .divide(BigDecimal.valueOf(before), CHANGE_RATE_SCALE, RoundingMode.HALF_UP)
                .subtract(BigDecimal.ONE);
    }
}
