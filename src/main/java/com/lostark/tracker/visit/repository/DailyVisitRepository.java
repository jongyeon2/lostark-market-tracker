package com.lostark.tracker.visit.repository;

import com.lostark.tracker.visit.domain.DailyVisit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

public interface DailyVisitRepository extends JpaRepository<DailyVisit, LocalDate> {

    /** 그날의 방문자를 1명 늘린다. 여러 명이 동시에 들어와도 빠지지 않도록 읽고 쓰기를 DB가 한 번에 한다. */
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO daily_visit (visit_date, visitors) VALUES (:date, 1)
            ON CONFLICT (visit_date) DO UPDATE SET visitors = daily_visit.visitors + 1
            """, nativeQuery = true)
    void addVisitor(@Param("date") LocalDate date);

    List<DailyVisit> findByVisitDateGreaterThanEqualOrderByVisitDateAsc(LocalDate from);
}
