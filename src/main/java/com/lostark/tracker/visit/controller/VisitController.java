package com.lostark.tracker.visit.controller;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.visit.service.VisitService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 화면이 그날 처음 열렸을 때 한 번 부른다. */
@RestController
@RunsOn(AppRole.API)
public class VisitController {

    private final VisitService visitService;

    public VisitController(VisitService visitService) {
        this.visitService = visitService;
    }

    @PostMapping("/api/visits")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void visit(@RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        visitService.count(userAgent);
    }
}
