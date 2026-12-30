package com.lostark.tracker.event.service;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.dto.AnchorSource;
import com.lostark.tracker.event.dto.EventImpactItem;
import com.lostark.tracker.event.dto.EventImpactResponse;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.DailyStatSource;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 25의 일별 평균 대체 기준점을 고정한다(IMPACT-V2-01).
 *
 * <p>실데이터에서 재현한, 이 기능이 해결하는 버그: 차원술사 출시는 2026-07-08T01:00Z에 있었는데 시세 수집은
 * 2026-07-10에야 시작됐다. 그래서 이 이벤트는 스냅샷 기준점이 하나도 없어 영원히 "데이터 부족"으로 나왔다. 백필된
 * 일별 평균에는 +40% 급등이 분명히 보이는데도 그랬다. 아래 픽스처는 그 실제 숫자다(7/7 32628.5 → 7/8 45877.9).
 *
 * <p>계약은 두 부분이며 둘 다 중요하다. 스냅샷이 있으면 스냅샷이 이기고(변동률의 기준이 조용히 바뀌면 안 된다),
 * 변동률은 항상 한 소스로만 계산한다. min(호가)와 avg(체결)를 한 비율 안에서 섞지 않는다.
 */
@SpringBootTest
@ActiveProfiles("test")
class EventImpactBackfillAnchorIT extends PostgresRedisContainers {

    /** 2026-07-08T01:00Z == 2026-07-08 10:00 KST — 실제 차원술사 출시 시각. */
    private static final OffsetDateTime EVENT_AT = OffsetDateTime.parse("2026-07-08T01:00:00Z");
    private static final LocalDate EVENT_DAY_KST = LocalDate.parse("2026-07-08");
    private static final LocalDate DAY_BEFORE_KST = LocalDate.parse("2026-07-07");

    @Autowired
    EventImpactService eventImpactService;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    ItemDailyStatRepository itemDailyStatRepository;

    private Long itemId;

    @BeforeEach
    void seed() {
        itemDailyStatRepository.deleteAll();
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();

        TrackedItem item = trackedItemRepository.save(new TrackedItem(
                "65203705", "유물 타격의 대가 각인서", "40000",
                "https://cdn-lostark.game.onstove.com/efui_iconatlas/use/use_9_25.png", "각인서", "DEALER"));
        itemId = item.getId();
        gameEventRepository.save(new GameEvent(EventType.NEW_CLASS, "차원술사 출시", EVENT_AT, null));
    }

    private void daily(LocalDate day, String avg, DailyStatSource source) {
        itemDailyStatRepository.upsertDailyStat(itemId, day, new BigDecimal(avg), source.name());
    }

    /*
      이 IT는 백필 앵커 계산만 본다 — 필터/정렬/limit은 관심사가 아니므로 "전부 · 최신순 · 넉넉한 상한"
      으로 고정한다(2026-07-20 시그니처 확장). 이 클래스는 이벤트를 하나만 심으므로 어떤 값을 줘도
      같은 한 건이 나오고, 그래서 이 테스트가 검증하는 성질은 그대로다.
    */
    private EventImpactItem only(int windowHours) {
        return impact(windowHours).events().get(0);
    }

    private EventImpactResponse all() {
        return impact(24);
    }

    private EventImpactResponse impact(int windowHours) {
        return eventImpactService
                .eventImpact(itemId, windowHours, EnumSet.allOf(EventType.class), Sort.Direction.DESC, 50);
    }

    @Test
    void fallsBackToDailyAverageWhenNoSnapshotCoversTheEvent() {
        daily(DAY_BEFORE_KST, "32628.5", DailyStatSource.DETAIL_STATS);
        daily(EVENT_DAY_KST, "45877.9", DailyStatSource.DETAIL_STATS);

        EventImpactItem item = only(24);

        assertThat(item.status()).isEqualTo("ok");
        assertThat(item.anchorSource()).isEqualTo(AnchorSource.DAILY_AVG);
        assertThat(item.prePrice()).isEqualTo(32629L);  // 32628.5를 HALF_UP한 값
        assertThat(item.postPrice()).isEqualTo(45878L);
        // 45877.9 / 32628.5 - 1 = 0.40607... -> 4dp HALF_UP. 차원술사 출시 후 +40.6%.
        assertThat(item.changeRate()).isEqualByComparingTo("0.4061");
    }

    @Test
    void snapshotAnchorsWinWhenPresentAndKeepMinSemantics() {
        // 양쪽에 신선한 스냅샷이 있고(30분 허용 범위 이내), 전혀 다른 답이 나올 일별 통계도 있다. 스냅샷으로 구한
        // 답이 보고되어야 한다.
        priceSnapshotRepository.save(new PriceSnapshot(
                trackedItemRepository.findById(itemId).orElseThrow(),
                EVENT_AT.minusMinutes(10), 1000L, EVENT_AT.minusMinutes(10)));
        priceSnapshotRepository.save(new PriceSnapshot(
                trackedItemRepository.findById(itemId).orElseThrow(),
                EVENT_AT.plusMinutes(10), 1100L, EVENT_AT.plusMinutes(10)));
        daily(DAY_BEFORE_KST, "32628.5", DailyStatSource.DETAIL_STATS);
        daily(EVENT_DAY_KST, "45877.9", DailyStatSource.DETAIL_STATS);

        EventImpactItem item = only(24);

        assertThat(item.status()).isEqualTo("ok");
        assertThat(item.anchorSource()).isEqualTo(AnchorSource.SNAPSHOT_MIN);
        assertThat(item.prePrice()).isEqualTo(1000L);
        assertThat(item.postPrice()).isEqualTo(1100L);
        assertThat(item.changeRate()).isEqualByComparingTo("0.1000");
    }

    @Test
    void detailStatsWinsOverYdayAvgOnTheSameDay() {
        // 두 소스가 같은 날짜에 있다(UNIQUE에 source가 포함되므로 공존한다). 수집 시작 이전까지 거슬러 올라가는
        // 쪽은 DETAIL_STATS이므로, 이것이 일관된 기준이다.
        daily(DAY_BEFORE_KST, "32628.5", DailyStatSource.DETAIL_STATS);
        daily(DAY_BEFORE_KST, "99999.0", DailyStatSource.YDAY_AVG);
        daily(EVENT_DAY_KST, "45877.9", DailyStatSource.DETAIL_STATS);
        daily(EVENT_DAY_KST, "11111.0", DailyStatSource.YDAY_AVG);

        EventImpactItem item = only(24);

        assertThat(item.prePrice()).isEqualTo(32629L);
        assertThat(item.postPrice()).isEqualTo(45878L);
    }

    @Test
    void ydayAvgIsUsedWhenDetailStatsIsMissingForThatDay() {
        daily(DAY_BEFORE_KST, "32628.5", DailyStatSource.YDAY_AVG);
        daily(EVENT_DAY_KST, "45877.9", DailyStatSource.DETAIL_STATS);

        EventImpactItem item = only(24);

        assertThat(item.status()).isEqualTo("ok");
        assertThat(item.anchorSource()).isEqualTo(AnchorSource.DAILY_AVG);
    }

    @Test
    void stillInsufficientWhenOneDayIsMissing() {
        daily(EVENT_DAY_KST.minusDays(2), "32000", DailyStatSource.DETAIL_STATS); // 시세는 있었지만
        daily(EVENT_DAY_KST, "45877.9", DailyStatSource.DETAIL_STATS); // 이벤트 전일만 없음

        EventImpactItem item = only(24);

        assertThat(item.status()).isEqualTo("insufficient_data");
        assertThat(item.changeRate()).isNull();
        assertThat(item.anchorSource()).isNull();
    }

    @Test
    void insufficientWhenNeitherSnapshotsNorDailyStatsExist() {
        EventImpactItem item = only(24);

        assertThat(item.status()).isEqualTo("insufficient_data");
        assertThat(item.anchorSource()).isNull();
    }

    /** 평균 0은 거래가 없던 날이다. 넣으면 -100% 폭락으로 보인다. */
    @Test
    void zeroAverageOnTheEventDayIsNotAPrice() {
        daily(DAY_BEFORE_KST, "32628.5", DailyStatSource.DETAIL_STATS);
        daily(EVENT_DAY_KST, "0", DailyStatSource.DETAIL_STATS);

        EventImpactItem item = only(24);

        assertThat(item.status()).isEqualTo("insufficient_data");
        assertThat(item.changeRate()).isNull();
    }

    /** 새로 나온 품목은 그 전 이벤트와 비교할 가격이 있을 수 없다. "데이터 부족"이 아니라 아예 빼야 한다. */
    @Test
    void eventsBeforeTheFirstPriceAreLeftOut() {
        gameEventRepository.save(new GameEvent(
                EventType.GENERAL_PATCH, "출시 뒤 패치", OffsetDateTime.parse("2026-12-24T01:00:00Z"), null));
        daily(LocalDate.parse("2026-12-23"), "900", DailyStatSource.DETAIL_STATS);
        daily(LocalDate.parse("2026-12-24"), "990", DailyStatSource.DETAIL_STATS);

        EventImpactResponse response = all();

        assertThat(response.firstDataDate()).isEqualTo(LocalDate.parse("2026-12-23"));
        assertThat(response.events()).extracting(EventImpactItem::title).containsExactly("출시 뒤 패치");
        assertThat(response.events().getFirst().status()).isEqualTo("ok");
        assertThat(response.totalCount()).isEqualTo(1);
    }

    /** 시세가 시작된 날의 이벤트까지 빼고 다음 날부터 보여 준다. 날짜는 한국 날짜로 센다. */
    @Test
    void showsEventsFromTheDayAfterTheFirstPriceInKorea() {
        gameEventRepository.deleteAll();
        gameEventRepository.save(new GameEvent(
                EventType.GENERAL_PATCH, "첫날 23시 59분", OffsetDateTime.parse("2026-12-23T14:59:00Z"), null));
        gameEventRepository.save(new GameEvent(
                EventType.GENERAL_PATCH, "다음 날 0시", OffsetDateTime.parse("2026-12-23T15:00:00Z"), null));
        OffsetDateTime firstPriceAt = OffsetDateTime.parse("2026-12-22T16:00:00Z");
        priceSnapshotRepository.save(new PriceSnapshot(
                trackedItemRepository.findById(itemId).orElseThrow(), firstPriceAt, 900L, firstPriceAt));

        EventImpactResponse response = all();

        assertThat(response.firstDataDate()).isEqualTo(LocalDate.parse("2026-12-23"));
        assertThat(response.events()).extracting(EventImpactItem::title).containsExactly("다음 날 0시");
    }

    /** 직접 모으기 전의 일별 평균이 있으면 그날부터 센다. */
    @Test
    void dailyAveragesOlderThanSnapshotsDecideTheFirstDay() {
        daily(DAY_BEFORE_KST, "32628.5", DailyStatSource.DETAIL_STATS);
        OffsetDateTime laterPriceAt = EVENT_AT.plusDays(2);
        priceSnapshotRepository.save(new PriceSnapshot(
                trackedItemRepository.findById(itemId).orElseThrow(), laterPriceAt, 900L, laterPriceAt));

        assertThat(all().firstDataDate()).isEqualTo(DAY_BEFORE_KST);
        assertThat(all().events()).hasSize(1);
    }

    /** 가격이 없거나 0인 기록은 시세가 시작된 것으로 보지 않는다. */
    @Test
    void recordsWithoutAPriceDoNotStartTheHistory() {
        TrackedItem item = trackedItemRepository.findById(itemId).orElseThrow();
        priceSnapshotRepository.save(new PriceSnapshot(item, EVENT_AT.minusDays(2), null, EVENT_AT.minusDays(2)));
        priceSnapshotRepository.save(new PriceSnapshot(item, EVENT_AT.minusDays(1), 0L, EVENT_AT.minusDays(1)));
        priceSnapshotRepository.save(new PriceSnapshot(item, EVENT_AT, 900L, EVENT_AT));

        assertThat(all().firstDataDate()).isEqualTo(EVENT_DAY_KST);
    }

    @Test
    void anItemThatNeverHadAPriceKeepsItsEvents() {
        assertThat(all().firstDataDate()).isNull();
        assertThat(all().events()).hasSize(1);
    }

    @Test
    void eventDayIsJudgedInKstNotUtc() {
        // EVENT_AT은 2026-07-08T01:00Z, 즉 2026-07-08 10:00 KST다. KST로도 같은 날짜이지만, 이 픽스처는 날짜를
        // KST로 정한다는 것을 증명해야 한다. UTC 날짜로 읽어도 여기서는 07-08이 되므로, 둘이 달라지는 시각을 쓴다:
        // 2026-07-08T16:00Z == 07-09 01:00 KST.
        gameEventRepository.deleteAll();
        gameEventRepository.save(new GameEvent(
                EventType.GENERAL_PATCH, "심야 패치", OffsetDateTime.parse("2026-07-08T16:00:00Z"), null));
        daily(LocalDate.parse("2026-07-08"), "32628.5", DailyStatSource.DETAIL_STATS); // KST 전일
        daily(LocalDate.parse("2026-07-09"), "45877.9", DailyStatSource.DETAIL_STATS); // KST 당일

        EventImpactItem item = only(24);

        assertThat(item.status()).isEqualTo("ok");
        assertThat(item.prePrice()).isEqualTo(32629L);
        assertThat(item.postPrice()).isEqualTo(45878L);
    }
}
