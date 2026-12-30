package com.lostark.tracker.price.repository;

import com.lostark.tracker.price.domain.PriceSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
     */
    @Query(value = """
            SELECT date_trunc(:unit, collected_at) AS "bucketStart",
                   avg(min_price)                  AS "avgMinPrice",
                   count(*)                        AS "sampleCount"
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
}
