package com.lostark.tracker.visit.dto;

import com.lostark.tracker.visit.domain.DailyVisit;

import java.time.LocalDate;

/** 한국 날짜 하루의 방문자 수. */
public record DailyVisitResponse(LocalDate date, int visitors) {

    public static DailyVisitResponse from(DailyVisit visit) {
        return new DailyVisitResponse(visit.getVisitDate(), visit.getVisitors());
    }
}
