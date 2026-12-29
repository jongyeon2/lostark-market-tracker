package com.lostark.tracker.collection.repository;

import com.lostark.tracker.collection.domain.CollectionItemResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

public interface CollectionItemResultRepository extends JpaRepository<CollectionItemResult, Long> {

    /** 품목별 결과에는 시각이 없으므로 수집 실행의 시작 시각으로 판단한다. 실행 기록 자체는 지우지 않는다. */
    @Transactional
    @Modifying
    @Query("""
            DELETE FROM CollectionItemResult r
            WHERE r.collectionRunId IN (SELECT c.id FROM CollectionRun c WHERE c.startedAt < :cutoff)
            """)
    int deleteForRunsStartedBefore(@Param("cutoff") OffsetDateTime cutoff);
}
