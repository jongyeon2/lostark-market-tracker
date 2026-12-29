package com.lostark.tracker.collection.repository;

import com.lostark.tracker.collection.domain.CollectionRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface CollectionRunRepository extends JpaRepository<CollectionRun, Long> {

    /** 가장 최근 수집 실행(started_at 기준). 수집 상태 엔드포인트와, 방금 수집했는지 보는 수집기가 읽는다. */
    Optional<CollectionRun> findTopByOrderByStartedAtDesc();

    /**
     * {@code seed} 데모의 멱등성 가드: 같은 {@code started_at}과 {@code status}를 가진 실행이 이미 있으면 true.
     * 같은 10분 격자를 다시 시드해도 합성 SUCCESS 실행이 중복 삽입되지 않는다.
     */
    boolean existsByStartedAtAndStatus(OffsetDateTime startedAt, String status);
}
