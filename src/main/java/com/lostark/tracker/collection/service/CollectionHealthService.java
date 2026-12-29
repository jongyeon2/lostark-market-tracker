package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.dto.CollectionHealthResponse;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import org.springframework.stereotype.Service;

/**
 * (Phase 2 스케줄러가 만든) 최신 {@code collection_run}을 읽어 운영 상태 스냅샷 {@link CollectionHealthResponse}로
 * 변환한다(OPS-01, 3A). 건수·시각·상태와 분류 마커 {@code summary_message}를 그대로 넘긴다. 마커는 Phase 2에서 만들
 * 때부터 비밀값이 없으므로 다시 가공하지 않으며, 이 경로에서는 API 키나 인증 헤더를 읽지 않는다(D-12).
 */
@Service
public class CollectionHealthService {

    private final CollectionRunRepository collectionRunRepository;

    public CollectionHealthService(CollectionRunRepository collectionRunRepository) {
        this.collectionRunRepository = collectionRunRepository;
    }

    public CollectionHealthResponse latestHealth() {
        return collectionRunRepository.findTopByOrderByStartedAtDesc()
                .map(CollectionHealthResponse::from)
                .orElseGet(CollectionHealthResponse::noRuns);
    }
}
