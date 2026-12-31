package com.lostark.tracker.collection.repository;

import com.lostark.tracker.collection.domain.CollectionItemResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

public interface CollectionItemResultRepository extends JpaRepository<CollectionItemResult, Long> {

    /** 품목별 결과에는 시각이 없으므로 수집 실행의 시작 시각으로 판단한다. 실행 기록 자체는 지우지 않는다. */
    @Transactional
    @Modifying
    @Query("""
            DELETE FROM CollectionItemResult r
            WHERE r.collectionRunId IN (SELECT c.id FROM CollectionRun c WHERE c.startedAt < :cutoff)
            """)
    int deleteForRunsStartedBefore(@Param("cutoff") OffsetDateTime cutoff);

    /**
     * 수집 한 번에서 시세를 받지 못한 품목과 그 이유. 오류가 먼저, 매물 없음이 나중에 나온다. 명단에서 뺀 품목은 보지
     * 않는다.
     *
     * <p>응답은 정상인데 가격이 비어 있으면({@code SUCCESS}인데 가격이 없거나 0) 바로 살 수 있는 매물이 없는 것이므로
     * "매물 없음"으로 본다.
     */
    @Query(value = """
            SELECT i.id AS "itemId", i.display_name AS "name", i.trade_remain_count AS "tradeRemainCount",
                   CASE r.outcome WHEN 'SUCCESS' THEN 'NO_LISTING' ELSE r.outcome END AS "reason",
                   latest.collected_at AS "lastPricedAt"
            FROM collection_item_result r
            JOIN tracked_item i ON i.id = r.tracked_item_id AND i.active
            LEFT JOIN LATERAL (
                SELECT s.collected_at
                FROM price_snapshot s
                WHERE s.tracked_item_id = i.id AND s.min_price > 0
                ORDER BY s.collected_at DESC
                LIMIT 1
            ) latest ON true
            WHERE r.collection_run_id = :runId
              AND (r.outcome <> 'SUCCESS' OR r.min_price IS NULL OR r.min_price <= 0)
            ORDER BY r.outcome IN ('SUCCESS', 'NO_LISTING'), latest.collected_at DESC NULLS LAST, i.id
            """, nativeQuery = true)
    List<MissingPriceView> findMissingPrices(@Param("runId") long runId);
}
