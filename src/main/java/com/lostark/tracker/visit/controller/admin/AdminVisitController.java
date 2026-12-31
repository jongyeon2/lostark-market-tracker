package com.lostark.tracker.visit.controller.admin;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.visit.dto.DailyVisitResponse;
import com.lostark.tracker.visit.service.VisitService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 관리자 화면의 방문자 수. */
@RestController
@RunsOn(AppRole.API)
public class AdminVisitController {

    private final VisitService visitService;

    public AdminVisitController(VisitService visitService) {
        this.visitService = visitService;
    }

    @GetMapping("/api/admin/visits")
    public List<DailyVisitResponse> recent() {
        return visitService.recent();
    }
}
