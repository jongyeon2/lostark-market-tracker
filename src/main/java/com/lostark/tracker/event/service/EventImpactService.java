package com.lostark.tracker.event.service;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.dto.AnchorSource;
import com.lostark.tracker.event.dto.EventImpactItem;
import com.lostark.tracker.event.dto.EventImpactResponse;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.price.domain.DailyStatSource;
import com.lostark.tracker.price.domain.ItemDailyStat;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 한 품목에 대해 게임 이벤트별 v1 이벤트 영향 지표를 계산한다(IMPACT-01, 설계 §79).
 *
 * <p>이벤트별 지표는 {@code min_price}의 기준점 단일 스냅샷 변동률 {@code changeRate = post / pre - 1}이다.
 * {@code pre}는 {@code [occurredAt - Nh, occurredAt]}의 마지막 스냅샷, {@code post}는
 * {@code [occurredAt, occurredAt + Nh]}의 첫 스냅샷이다. 기간 평균이 아니라 기준점 스냅샷의 가격이다(D-01).
 *
 * <p>핵심 엔지니어링 특성은 N+1 회피다(D-09 / 설계 T7). 이벤트는 한 번만 조회하고, 전체
 * 구간 {@code [min(occurredAt) - Nh, max(occurredAt) + Nh]}의 품목 스냅샷도 범위 조회 한 번으로 가져온 뒤, 모든
 * 이벤트의 기준점을 메모리에서 구한다. 스냅샷 조회는 이벤트 수와 관계없이 정확히 한 번 실행되며 이벤트마다 호출하지
 * 않는다.
 *
 * <p><b>필터 + 페이지 (2026-07-20).</b> 이벤트 조회는 이제 종류 필터, 정렬 방향, limit을 받는다. 위의 두 특성은
 * 그대로이고 오히려 더 좋아졌다. 계산 전에 필터와 limit을 적용하면 {@code [min, max]}가 좁아져 한 번뿐인 스냅샷
 * 범위 조회가 작아지고, 아래 루프도 등록된 모든 이벤트가 아니라 최대 {@code limit}개만 돈다. 응답은
 * {@code totalCount}(limit 적용 전 일치 건수)를 알려 주므로 잘린 결과를 전체로 오해하지 않는다.
 *
 * <p>이벤트는 기준점이 둘 다 있고, 둘 다 신선할 때(이벤트에서 {@link #STALENESS_ALLOWANCE} 이내)만 {@code "ok"}이며
 * {@code change_rate}를 갖는다(IMPACT-02, D-02/D-03/D-04). 아니면 {@code change_rate} 없이
 * {@code "insufficient_data"}다. 이때도 기간 안에서 찾은 기준점 시각은 있는 쪽에 그대로 알리고, 기간 내 스냅샷이
 * 없는 쪽만 {@code null}이다. 그래서 호출자는 "데이터 없음"(null)과 "오래된 데이터"(시각 있음)를 구분할 수
 * 있다(D-05). {@code changeRate}는 시간적 상관이며 인과 주장이 아니다(PROJECT 전제 5).
 *
 * <p><b>일별 평균 대체 (Phase 25, IMPACT-V2-01).</b> 스냅샷은 수집을 시작한 날부터만 있다. 그래서 백필된 일별
 * 평균({@code item_daily_stats}, Phase 17.4)이 분명히 있는데도 그 이전 이벤트는 영원히 "데이터 부족"으로 나왔다.
 * 타임라인에서는 보이는 급등이 이 화면에서는 보이지 않았다. 스냅샷 기준점이 조건을 채우지 못하면 {@code pre} =
 * 이벤트 전날(KST), {@code post} = 이벤트 당일(KST)로 대체하고, {@link AnchorSource#DAILY_AVG}를 알려 클라이언트가
 * 어떤 기준을 썼는지 표시할 수 있게 한다.
 *
 * <p>한 비율 안에서 두 기준을 섞지 않는다. {@code min_price}는 10분 틱 시점의 최저 호가이고 {@code avg_price}는
 * 하루 전체의 체결 평균이라, 서로 나눈 값은 의미가 없다. 스냅샷이 조건을 채우면 항상 스냅샷이 우선이므로 기존
 * {@code ok} 행의 값은 바뀌지 않는다. 한 날짜에 둘 다 있으면 {@code DETAIL_STATS}가 {@code YDAY_AVG}보다 우선한다.
 * 수집 시작 이전까지 거슬러 올라가는 소스이므로(이 대체가 메우려는 공백이 바로 그 구간이다) {@code pre}와
 * {@code post}를 같은 기준으로 유지할 수 있다.
 *
 * <p><b>시세가 시작된 다음 날의 이벤트부터 보여 준다 (2026-12-30).</b> 2부에서 새로 나온 품목은 그 전 이벤트와 비교할
 * 가격이 있을 수 없는데도 모두 "데이터 부족"으로 나와, 수집이 고장 난 것처럼 보였다. 첫날의 이벤트도 전날 가격이 없어
 * 대부분 비교할 수 없으므로 함께 뺀다.
 */
@Service
public class EventImpactService {

    /** 05-02의 신선도 계층과 공유하는 상태 문자열. 새 상태 값을 추가하지 않는다. */
    private static final String STATUS_OK = "ok";
    private static final String STATUS_INSUFFICIENT = "insufficient_data";

    /** change_rate 표현(D-01, Claude 재량): 소수 4자리 HALF_UP으로 고정한 비율 변동. */
    private static final int CHANGE_RATE_SCALE = 4;

    /**
     * 신선도 허용 범위(IMPACT-02, D-03): 고정된 절대값 30분(약 10분 수집 주기 × 3틱, "연속 2틱 누락까지 허용").
     * {@code |occurred_at − collected_at| ≤ 30min}이면 신선하다(경계 포함). 의도적으로 MVP 상수로 두었으며,
     * 설정으로 빼는 일은 명시적으로 v2로 미뤘다(CFG-V2-01).
     */
    private static final Duration STALENESS_ALLOWANCE = Duration.ofMinutes(30);

    /**
     * 이벤트 날짜는 KST 기준으로 정한다(Phase 25). {@code item_daily_stats.stat_date}는 KST 달력 날짜이므로, UTC로
     * 날짜를 구하면 15:00~24:00 UTC에 일어난 이벤트는 날짜가 틀린다(D-11, 나머지 조회 경로와 같은 9시간 오차 방지).
     */
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /** 시세가 한 번도 없던 품목은 시작 날짜를 모르므로 이벤트를 빼지 않는다. 그때 조회 시작 시각으로 쓴다. */
    private static final OffsetDateTime BEFORE_ANY_EVENT = Instant.EPOCH.atOffset(ZoneOffset.UTC);

    private final GameEventRepository gameEventRepository;
    private final PriceSnapshotRepository priceSnapshotRepository;
    private final ItemDailyStatRepository itemDailyStatRepository;

    public EventImpactService(GameEventRepository gameEventRepository,
                              PriceSnapshotRepository priceSnapshotRepository,
                              ItemDailyStatRepository itemDailyStatRepository) {
        this.gameEventRepository = gameEventRepository;
        this.priceSnapshotRepository = priceSnapshotRepository;
        this.itemDailyStatRepository = itemDailyStatRepository;
    }

    /**
     * @param types 포함할 이벤트 종류. 필터가 없는 호출자는 null이나 빈 값이 아니라 모든 값을 넘기므로 이 메서드의
     * 경로는 하나다(리포지토리 조회 메서드의 javadoc 참고).
     * @param direction {@code occurred_at} 순서. DESC(최신순) 또는 ASC(오래된순).
     * @param limit 평가하고 반환할 최대 이벤트 수. 컨트롤러가 검증한다. 응답의 {@code totalCount}는 필터에 맞은
     * 건수를 그대로 알려 주므로 호출자가 잘린 목록과 전체 목록을 구분할 수 있다.
     */
    public EventImpactResponse eventImpact(long itemId, int windowHours,
                                           Collection<EventType> types,
                                           Sort.Direction direction,
                                           int limit) {
        LocalDate firstDataDate = priceSnapshotRepository.findFirstDataDate(itemId).orElse(null);
        OffsetDateTime from = firstDataDate == null
                ? BEFORE_ANY_EVENT
                : firstDataDate.plusDays(1).atStartOfDay(KST).toOffsetDateTime();
        Page<GameEvent> page = gameEventRepository.findByEventTypeInAndOccurredAtGreaterThanEqual(
                types, from, PageRequest.of(0, limit, Sort.by(direction, "occurredAt")));
        List<GameEvent> events = page.getContent();
        long totalCount = page.getTotalElements();
        if (events.isEmpty()) {
            return new EventImpactResponse(itemId, windowHours, totalCount, firstDataDate, List.of());
        }

        Duration window = Duration.ofHours(windowHours);
        OffsetDateTime min = events.stream().map(GameEvent::getOccurredAt).min(Comparator.naturalOrder()).orElseThrow();
        OffsetDateTime max = events.stream().map(GameEvent::getOccurredAt).max(Comparator.naturalOrder()).orElseThrow();

        // 전체 이벤트 구간에 대한 단 한 번의 스냅샷 일괄 조회(D-09 / 설계 T7). 이벤트마다 조회하지 않는다.
        List<PriceSnapshot> snapshots = priceSnapshotRepository
                .findByTrackedItem_IdAndCollectedAtBetweenOrderByCollectedAtAsc(itemId, min.minus(window), max.plus(window));

        // 단 한 번의 일별 통계 일괄 조회. 원칙은 같다. 대체 기준에는 가장 이른 이벤트의 KST 전날부터 가장 늦은
        // 이벤트의 당일까지 필요하므로, 양 끝을 포함한 범위 하나로 모든 이벤트를 다룬다.
        Map<LocalDate, BigDecimal> dailyAvg = dailyAveragesByDay(
                itemId, kstDay(min).minusDays(1), kstDay(max));

        List<EventImpactItem> items = new ArrayList<>(events.size());
        for (GameEvent event : events) {
            items.add(toImpactItem(event, window, snapshots, dailyAvg));
        }
        return new EventImpactResponse(itemId, windowHours, totalCount, firstDataDate, items);
    }

    /**
     * KST 날짜별 일별 평균 하나. 한 날짜에 둘 다 있으면 DETAIL_STATS가 YDAY_AVG보다 우선한다(UNIQUE 키에 source가
     * 포함되므로 공존은 정상이다). 전체 이벤트 구간을 한 번만 읽고 이후에는 메모리에서 찾는다. 스냅샷 조회에 적용한
     * N+1 회피가 여기에도 적용된다.
     */
    private Map<LocalDate, BigDecimal> dailyAveragesByDay(long itemId, LocalDate from, LocalDate to) {
        Map<LocalDate, BigDecimal> byDay = new HashMap<>();
        Map<LocalDate, DailyStatSource> chosen = new HashMap<>();
        for (ItemDailyStat stat : itemDailyStatRepository
                .findByTrackedItemIdAndStatDateBetweenOrderByStatDateAsc(itemId, from, to)) {
            LocalDate day = stat.getStatDate();
            if (chosen.get(day) == DailyStatSource.DETAIL_STATS && stat.getSource() != DailyStatSource.DETAIL_STATS) {
                continue; // 이 날짜는 우선 소스를 이미 가지고 있다
            }
            byDay.put(day, stat.getAvgPrice());
            chosen.put(day, stat.getSource());
        }
        return byDay;
    }

    private static LocalDate kstDay(OffsetDateTime at) {
        return at.atZoneSameInstant(KST).toLocalDate();
    }

    private EventImpactItem toImpactItem(GameEvent event, Duration window, List<PriceSnapshot> snapshots,
                                         Map<LocalDate, BigDecimal> dailyAvg) {
        OffsetDateTime occurredAt = event.getOccurredAt();
        OffsetDateTime lo = occurredAt.minus(window);
        OffsetDateTime hi = occurredAt.plus(window);

        // pre = [lo, occurredAt]의 마지막 스냅샷, post = [occurredAt, hi]의 첫 스냅샷. 정확히 occurredAt에 있는
        // 스냅샷(차이 0)은 양쪽 모두에서 유효한 기준점이다(D-01 동시각 규칙).
        PriceSnapshot pre = null;
        PriceSnapshot post = null;
        for (PriceSnapshot s : snapshots) { // collected_at 오름차순
            OffsetDateTime t = s.getCollectedAt();
            if (!t.isBefore(lo) && !t.isAfter(occurredAt)) {
                pre = s; // 오름차순이므로 계속 덮어쓴다 -> 마지막 일치가 남는다
            }
            if (post == null && !t.isBefore(occurredAt) && !t.isAfter(hi)) {
                post = s; // 첫 일치가 남는다
            }
        }

        // 기준점이 둘 다 있고, 가격이 있고, 둘 다 신선할 때만 "ok" + change_rate. 한쪽만 오래돼도 비율이
        // 왜곡된다(D-02 충분성 + D-03/D-04 양쪽 신선).
        if (isFreshAnchor(pre, occurredAt) && isFreshAnchor(post, occurredAt)) {
            BigDecimal changeRate = rate(
                    BigDecimal.valueOf(pre.getMinPrice()), BigDecimal.valueOf(post.getMinPrice()));
            return new EventImpactItem(
                    event.getId(), event.getEventType(), event.getTitle(), occurredAt,
                    STATUS_OK,
                    pre.getCollectedAt(), post.getCollectedAt(),
                    pre.getMinPrice(), post.getMinPrice(),
                    changeRate,
                    AnchorSource.SNAPSHOT_MIN);
        }

        // 쓸 수 있는 스냅샷 쌍이 없으면 포기하기 전에 일별 평균을 시도한다(Phase 25). 스냅샷을 먼저 확인한 것은
        // 의도적이다. 더 정밀한 측정값이므로, 스냅샷으로 답할 수 있는 행이 조용히 다른 기준으로 바뀌는 일이 없다.
        EventImpactItem fallback = dailyFallback(event, occurredAt, dailyAvg);
        if (fallback != null) {
            return fallback;
        }

        // 그 밖에는 change_rate 없는 insufficient_data다. 기간 안에서 찾은 기준점 시각은 항상 알리고, 기간 내
        // 스냅샷이 하나도 없는 쪽만 null로 둔다. 그래서 호출자가 "데이터 없음"(null)과 "오래된 데이터"(시각 있음,
        // 차이 > 30분)를 구분한다(D-05).
        return new EventImpactItem(
                event.getId(), event.getEventType(), event.getTitle(), occurredAt,
                STATUS_INSUFFICIENT,
                pre != null ? pre.getCollectedAt() : null,
                post != null ? post.getCollectedAt() : null,
                null, null, null, null);
    }

    /**
     * 이벤트 하나를 일별 평균으로 읽은 값. 필요한 KST 날짜 중 하나라도 없으면 {@code null}.
     *
     * <p>{@code pre}는 이벤트 전날, {@code post}는 이벤트 당일이다. 스냅샷 규칙(직전 마지막 / 시점 이후 첫 번째)을
     * 일 단위로 옮긴 것이다. 하루 평균에는 이미 그날의 거래가 모두 들어 있으므로, 이 해상도에서는 이벤트 당일이
     * 이벤트 이후의 첫 관측값이다.
     *
     * <p>평균이 0이면 거래가 없던 날이지 가격이 0골드인 것이 아니다. 어느 쪽이든 0이면 비교하지 않는다.
     *
     * <p>기준점 시각은 null로 둔다. 일별 평균은 시각이 아니라 날짜에 속하고, 시각을 지어내면(자정?) 측정 시점을
     * 잘못 나타내게 된다. {@code DAILY_AVG} 소스와 이벤트 자체의 날짜만으로 시점에 대해 사실인 내용은 모두
     * 전달된다.
     */
    private EventImpactItem dailyFallback(GameEvent event, OffsetDateTime occurredAt,
                                          Map<LocalDate, BigDecimal> dailyAvg) {
        LocalDate eventDay = kstDay(occurredAt);
        BigDecimal preAvg = dailyAvg.get(eventDay.minusDays(1));
        BigDecimal postAvg = dailyAvg.get(eventDay);
        if (preAvg == null || postAvg == null || preAvg.signum() <= 0 || postAvg.signum() <= 0) {
            return null;
        }
        return new EventImpactItem(
                event.getId(), event.getEventType(), event.getTitle(), occurredAt,
                STATUS_OK,
                null, null,
                preAvg.setScale(0, RoundingMode.HALF_UP).longValueExact(),
                postAvg.setScale(0, RoundingMode.HALF_UP).longValueExact(),
                rate(preAvg, postAvg),
                AnchorSource.DAILY_AVG);
    }

    /** 소수 4자리 HALF_UP으로 고정한 {@code post / pre - 1}. 두 소스가 같은 정의를 쓴다. */
    private static BigDecimal rate(BigDecimal pre, BigDecimal post) {
        return post.divide(pre, CHANGE_RATE_SCALE, RoundingMode.HALF_UP).subtract(BigDecimal.ONE);
    }

    /**
     * 기준점은 존재하고, 가격이 있고, {@code collected_at}이 이벤트 시각에서 {@link #STALENESS_ALLOWANCE} 이내일 때
     * 신선하다(경계 포함: 정확히 30분은 신선, 30분+1초는 오래됨)(D-03/D-04).
     */
    private static boolean isFreshAnchor(PriceSnapshot anchor, OffsetDateTime occurredAt) {
        return anchor != null
                && anchor.getMinPrice() != null
                && Duration.between(anchor.getCollectedAt(), occurredAt).abs().compareTo(STALENESS_ALLOWANCE) <= 0;
    }
}
