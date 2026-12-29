package com.lostark.tracker.price.service;

import com.lostark.tracker.common.web.error.ItemNotFoundException;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.dto.LatestPriceResponse;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 직접 구현한 cache-aside를 조율하는 최신가 조회 모델(D-01/D-03):
 *
 * <ol>
 *   <li>{@code cache.get} — 히트면 DB 쿼리 없이 바로 반환한다(오피스 아워 시연 포인트, API-02 / Success Criterion
 *   2).</li>
 *   <li>미스면 품목이 있는지 확인하고(없으면 404), DB에서 가장 최근 스냅샷을 읽은 뒤(없으면 404 "no price yet"),
 *   캐시를 채우고 반환한다.</li>
 * </ol>
 *
 * 캐시는 채워질 뿐 기준 데이터가 아니다. Redis가 죽으면 모든 읽기가 미스가 되어 DB로 넘어갈
 * 뿐이다({@link LatestPriceCache}의 fail-open).
 */
@Service
public class LatestPriceService {

    private final TrackedItemRepository trackedItemRepository;
    private final PriceSnapshotRepository priceSnapshotRepository;
    private final LatestPriceCache cache;

    public LatestPriceService(TrackedItemRepository trackedItemRepository,
                              PriceSnapshotRepository priceSnapshotRepository,
                              LatestPriceCache cache) {
        this.trackedItemRepository = trackedItemRepository;
        this.priceSnapshotRepository = priceSnapshotRepository;
        this.cache = cache;
    }

    public LatestPriceResponse latest(long itemId) {
        Optional<LatestPriceResponse> cached = cache.get(itemId);
        if (cached.isPresent()) {
            return cached.get();
        }

        // 미스: "그런 품목 없음"과 "품목은 있지만 아직 가격 없음"을 구분한다. 둘 다 404다(D-10).
        // findById(existsById와 같은 1회 조회)로 품목의 정적 부가 정보도 얻어 캐시 값에 함께 넣으므로, 이후 히트는
        // 계속 DB 조회가 0회다(API-02).
        TrackedItem item = trackedItemRepository.findById(itemId)
                .orElseThrow(() -> new ItemNotFoundException(itemId));
        PriceSnapshot newest = priceSnapshotRepository
                .findTopByTrackedItem_IdOrderByCollectedAtDesc(itemId)
                .orElseThrow(() -> new ItemNotFoundException(itemId));

        LatestPriceResponse response = new LatestPriceResponse(
                itemId, newest.getMinPrice(), newest.getCollectedAt(),
                item.getIconUrl(), item.getItemGroup(), item.getRoleGroup());
        cache.put(itemId, response);
        return response;
    }
}
