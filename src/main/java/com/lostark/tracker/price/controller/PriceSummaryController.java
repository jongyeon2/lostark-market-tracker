package com.lostark.tracker.price.controller;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.price.dto.PriceSummaryResponse;
import com.lostark.tracker.price.service.PriceSummaryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * {@code GET /api/items/summary}: 시세 표에 필요한 모든 품목의 가격을 한 번에 준다. 품목마다 최신가를 따로 부르면 표
 * 하나에 요청이 수십 번 나간다.
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/items")
public class PriceSummaryController {

    private final PriceSummaryService priceSummaryService;

    public PriceSummaryController(PriceSummaryService priceSummaryService) {
        this.priceSummaryService = priceSummaryService;
    }

    @GetMapping("/summary")
    public List<PriceSummaryResponse> summaries() {
        return priceSummaryService.summaries();
    }
}
