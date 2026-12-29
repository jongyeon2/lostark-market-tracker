package com.lostark.tracker.collection.repository;

import com.lostark.tracker.collection.domain.ApiRawResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

public interface ApiRawResponseRepository extends JpaRepository<ApiRawResponse, Long> {

    @Transactional
    @Modifying
    @Query("DELETE FROM ApiRawResponse r WHERE r.calledAt < :cutoff")
    int deleteCalledBefore(@Param("cutoff") OffsetDateTime cutoff);
}
