package com.lostark.tracker.price.service;

import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 4A 공용 기간 쿼리(D-06, 설계 결정 4A / Task T6).
 *
 * <p>{@code [from, to]} 기간 하나에 대해 정확히 두 개의 조회 쿼리, 즉 품목의 스냅샷(오름차순)과 기간에 겹치는
 * 이벤트를 실행해 묶어서 반환한다. 품목 존재 확인도 DTO 변환도 하지 않는다. 순수한 데이터 접근(쿼리 두 개, 행별 N+1
 * 없음)으로 유지한 것은 의도적이다. 타임라인 엔드포인트가 이 묶음을 변환해 쓰고, Phase 5 이벤트 영향도 바로 이
 * 메서드를 재사용해 이벤트 전후 스냅샷을 모으므로, 양 끝을 포함하는 UTC 경계의 의미를 한곳에서 정의하고 테스트한다.
 */
@Service
public class WindowQueryService {

    /** 기간 묶음: 품목의 기간 내 스냅샷(오름차순)과 겹치는 이벤트. */
    public record WindowResult(List<PriceSnapshot> snapshots, List<GameEvent> events) {
    }

    private final PriceSnapshotRepository priceSnapshotRepository;
    private final GameEventRepository gameEventRepository;

    public WindowQueryService(PriceSnapshotRepository priceSnapshotRepository,
                              GameEventRepository gameEventRepository) {
        this.priceSnapshotRepository = priceSnapshotRepository;
        this.gameEventRepository = gameEventRepository;
    }

    public WindowResult fetchWindow(long itemId, OffsetDateTime from, OffsetDateTime to) {
        List<PriceSnapshot> snapshots = priceSnapshotRepository
                .findByTrackedItem_IdAndCollectedAtBetweenOrderByCollectedAtAsc(itemId, from, to);
        List<GameEvent> events = gameEventRepository.findByOccurredAtBetween(from, to);
        return new WindowResult(snapshots, events);
    }
}
