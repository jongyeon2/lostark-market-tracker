package com.lostark.tracker.item.controller;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.dto.TrackedItemResponse;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.dto.LatestPriceResponse;
import com.lostark.tracker.price.service.LatestPriceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;

/**
 * 추적 품목 읽기 전용 엔드포인트. {@code GET /api/items}는 활성 워치리스트를 반환하고(API-01),
 * {@code GET /api/items/{id}/latest}는 cache-aside 조회 모델로 최신가를 제공한다(API-02). 비활성 품목은 목록에서
 * 제외한다. 공개 조회 범위는 활성 워치리스트뿐이다. 품목 생성·삭제는 {@code /api/admin/items} 뒤로 옮겼고(D-04)
 * 여기는 읽기 전용이다.
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/items")
public class ItemController {

    private final TrackedItemRepository trackedItemRepository;
    private final LatestPriceService latestPriceService;

    public ItemController(TrackedItemRepository trackedItemRepository,
                          LatestPriceService latestPriceService) {
        this.trackedItemRepository = trackedItemRepository;
        this.latestPriceService = latestPriceService;
    }

    @GetMapping
    public List<TrackedItemResponse> list() {
        return trackedItemRepository.findByActiveTrue().stream()
                .sorted(Comparator.comparing(TrackedItem::getDisplayName))
                .map(TrackedItemResponse::from)
                .toList();
    }

    @GetMapping("/{id}/latest")
    public LatestPriceResponse latest(@PathVariable long id) {
        return latestPriceService.latest(id);
    }
}
