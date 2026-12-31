package com.lostark.tracker.visit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

/** 한국 날짜 하루의 방문자 수(V16). */
@Entity
@Table(name = "daily_visit")
public class DailyVisit {

    @Id
    @Column(name = "visit_date")
    private LocalDate visitDate;

    @Column(name = "visitors", nullable = false)
    private int visitors;

    protected DailyVisit() {
    }

    public DailyVisit(LocalDate visitDate, int visitors) {
        this.visitDate = visitDate;
        this.visitors = visitors;
    }

    public LocalDate getVisitDate() {
        return visitDate;
    }

    public int getVisitors() {
        return visitors;
    }
}
