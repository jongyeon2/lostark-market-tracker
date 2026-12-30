package com.lostark.tracker.price.repository;

import com.lostark.tracker.price.domain.PriceSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface PriceSnapshotRepository extends JpaRepository<PriceSnapshot, Long> {

    /** 멱등성 가드: 이 틱의 collected_at으로 이 품목의 스냅샷이 이미 있는가? (D-16) */
    boolean existsByTrackedItem_IdAndCollectedAt(Long trackedItemId, OffsetDateTime collectedAt);

    /**
     * 읽기 전용: 품목의 가장 최근 스냅샷(collected_at 최대값). 캐시 미스 때 최신가를 읽는 곳이다. 위의 삽입 경로
     * 가드 옆에 추가했으며 Phase 2의 쓰기 경로는 건드리지 않는다.
     */
    Optional<PriceSnapshot> findTopByTrackedItem_IdOrderByCollectedAtDesc(Long trackedItemId);

    /**
     * 읽기 전용 기간 조회(4A): {@code from <= collected_at <= to}(양 끝을 포함하는 {@code Between})인 품목의
     * 스냅샷을, 차트에서 바로 쓰도록 {@code collected_at} 오름차순으로 반환한다(D-04). 경계는 UTC 시각이다.
     * {@link com.lostark.tracker.price.service.WindowQueryService}가 사용한다.
     */
    List<PriceSnapshot> findByTrackedItem_IdAndCollectedAtBetweenOrderByCollectedAtAsc(
            Long trackedItemId, OffsetDateTime from, OffsetDateTime to);

    /**
     * 서버 측 다운샘플링(D-07): 품목의 기간을 {@code date_trunc}로 버킷에 나눠 버킷별 {@code avg(min_price)} +
     * {@code count(*)}를 오름차순으로 반환한다. 집계는 Java가 아니라 PostgreSQL에서 실행된다. {@code unit}은 서버가
     * 고르는 화이트리스트 값({@code 'hour'}/{@code 'day'}, D-09)이며 클라이언트 입력이 아니므로, 파라미터로
     * 바인딩해도 인젝션 여지가 없다. 읽기 전용이며 Phase 2의 삽입 경로는 건드리지 않는다. 가격이 없는 스냅샷은 뺀다.
     * 넣으면 전부 빈 버킷의 평균이 null이 되어 조회가 실패한다.
     *
     * <p>하루는 한국 자정에 시작한다. 시간대를 적지 않으면 PostgreSQL이 접속의 시간대(운영은 UTC)로 끊어, 한국 오전
     * 9시부터 다음 날 오전 9시까지가 하루가 된다.
     */
    @Query(value = """
            SELECT date_trunc(:unit, collected_at, 'Asia/Seoul') AS "bucketStart",
                   avg(min_price)                                AS "avgMinPrice",
                   count(*)                                      AS "sampleCount"
            FROM price_snapshot
            WHERE tracked_item_id = :id AND collected_at BETWEEN :from AND :to
              AND min_price IS NOT NULL
            GROUP BY 1
            ORDER BY 1
            """, nativeQuery = true)
    List<PriceBucketView> aggregateByBucket(@Param("id") long trackedItemId,
                                            @Param("unit") String unit,
                                            @Param("from") OffsetDateTime from,
                                            @Param("to") OffsetDateTime to);

    /**
     * 모으고 있는 모든 품목의 가격을 24시간 간격으로 하나씩 고른다. 품목마다 가장 최근 가격(0일 전)에서 출발해
     * {@code days}일 전까지 거슬러 간다. 그 시각에 모은 값이 없으면 {@code lookbackHours}시간 앞까지 찾고, 그래도 없으면
     * 그날은 빠진다. 가격이 없거나 0인 기록은 보지 않는다.
     *
     * <p>고를 때마다 {@code (tracked_item_id, collected_at)} 인덱스로 한 행만 읽으므로 시세가 쌓여도 느려지지 않는다.
     */
    @Query(value = """
            SELECT i.id AS "itemId", d.days_ago AS "daysAgo",
                   p.min_price AS "minPrice", p.collected_at AS "collectedAt"
            FROM tracked_item i
            CROSS JOIN LATERAL (
                SELECT s.collected_at
                FROM price_snapshot s
                WHERE s.tracked_item_id = i.id AND s.min_price > 0
                ORDER BY s.collected_at DESC
                LIMIT 1
            ) latest
            CROSS JOIN generate_series(0, :days) AS d(days_ago)
            CROSS JOIN LATERAL (
                SELECT s.min_price, s.collected_at
                FROM price_snapshot s
                WHERE s.tracked_item_id = i.id AND s.min_price > 0
                  AND s.collected_at <= latest.collected_at - make_interval(hours => 24 * d.days_ago)
                  AND s.collected_at > latest.collected_at - make_interval(hours => 24 * d.days_ago + :lookbackHours)
                ORDER BY s.collected_at DESC
                LIMIT 1
            ) p
            WHERE i.active
            ORDER BY i.id, d.days_ago DESC
            """, nativeQuery = true)
    List<DailyPriceView> findDailyPricesOfActiveItems(@Param("days") int days,
                                                      @Param("lookbackHours") int lookbackHours);

    /**
     * 품목의 시세가 시작된 날짜(한국 시간). 직접 모은 시세와 일별 평균 가운데 더 이른 쪽이다. 가격이 없거나 0인 기록은
     * 세지 않는다. 둘 다 없으면 비어 있다.
     */
    @Query(value = """
            SELECT least(
                (SELECT min(stat_date) FROM item_daily_stats WHERE tracked_item_id = :id),
                (SELECT (min(collected_at) AT TIME ZONE 'Asia/Seoul')::date
                 FROM price_snapshot
                 WHERE tracked_item_id = :id AND min_price > 0))
            """, nativeQuery = true)
    Optional<LocalDate> findFirstDataDate(@Param("id") long trackedItemId);
}
