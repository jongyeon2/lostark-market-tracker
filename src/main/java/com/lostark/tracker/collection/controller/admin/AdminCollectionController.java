package com.lostark.tracker.collection.controller.admin;

import com.lostark.tracker.collection.dto.CollectionRunResponse;
import com.lostark.tracker.collection.dto.MissingPricesResponse;
import com.lostark.tracker.collection.service.CollectionStatusService;
import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 관리자 화면의 수집 현황. */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/admin/collection")
public class AdminCollectionController {

    private final CollectionStatusService collectionStatusService;

    public AdminCollectionController(CollectionStatusService collectionStatusService) {
        this.collectionStatusService = collectionStatusService;
    }

    @GetMapping("/runs")
    public List<CollectionRunResponse> recentRuns() {
        return collectionStatusService.recentRuns();
    }

    @GetMapping("/missing-prices")
    public MissingPricesResponse missingPrices() {
        return collectionStatusService.missingPrices();
    }
}
