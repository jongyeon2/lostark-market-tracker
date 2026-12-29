package com.lostark.tracker.collection.controller;

import com.lostark.tracker.collection.dto.CollectionHealthResponse;
import com.lostark.tracker.collection.service.CollectionHealthService;
import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 수집 파이프라인 운영 상태 조회(OPS-01): {@code GET /api/health/collection}은 최근 실행의 시각·건수·상태·분류
 * 마커를 반환해 파이프라인이 살아 있음을 보여 준다. API 키나 비밀값은 절대 노출하지 않는다(D-12). 인프라 생존
 * 여부를 보는 Spring Boot Actuator의 {@code /actuator/health}와는 별개다.
 */
@RestController
@RunsOn(AppRole.API)
public class HealthController {

    private final CollectionHealthService collectionHealthService;

    public HealthController(CollectionHealthService collectionHealthService) {
        this.collectionHealthService = collectionHealthService;
    }

    @GetMapping("/api/health/collection")
    public CollectionHealthResponse collection() {
        return collectionHealthService.latestHealth();
    }
}
