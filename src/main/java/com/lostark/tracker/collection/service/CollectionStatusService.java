package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.dto.CollectionRunResponse;
import com.lostark.tracker.collection.dto.MissingPriceResponse;
import com.lostark.tracker.collection.dto.MissingPricesResponse;
import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

/** 관리자가 "지금 수집에 문제가 있는지, 있다면 어느 품목인지"를 볼 수 있게 수집 기록을 읽는다. */
@Service
public class CollectionStatusService {

    private static final int RECENT_HOURS = 24;

    private final CollectionRunRepository collectionRunRepository;
    private final CollectionItemResultRepository itemResultRepository;
    private final Clock clock;

    public CollectionStatusService(CollectionRunRepository collectionRunRepository,
                                   CollectionItemResultRepository itemResultRepository, Clock clock) {
        this.collectionRunRepository = collectionRunRepository;
        this.itemResultRepository = itemResultRepository;
        this.clock = clock;
    }

    /** 최근 24시간의 수집(오래된 순). 아직 돌고 있거나 중간에 끊긴 수집은 결과가 없으므로 뺀다. */
    public List<CollectionRunResponse> recentRuns() {
        OffsetDateTime from = OffsetDateTime.now(clock).minusHours(RECENT_HOURS);
        return collectionRunRepository
                .findByStartedAtGreaterThanEqualAndFinishedAtIsNotNullOrderByStartedAtAsc(from).stream()
                .map(CollectionRunResponse::from)
                .toList();
    }

    /** 품목별 기록이 있는 가장 최근 수집에서 시세를 받지 못한 품목. 오류가 먼저 나온다. */
    public MissingPricesResponse missingPrices() {
        return collectionRunRepository.findLatestWithItemResults()
                .map(run -> new MissingPricesResponse(run.getStartedAt(),
                        itemResultRepository.findMissingPrices(run.getId()).stream()
                                .map(MissingPriceResponse::from)
                                .toList()))
                .orElseGet(() -> new MissingPricesResponse(null, List.of()));
    }
}
