package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.repository.ApiRawResponseRepository;
import com.lostark.tracker.collection.repository.CollectionItemResultRepository;
import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * 30일이 지난 수집 기록(응답 원본, 품목별 결과)을 하루 한 번 지운다(architecture-v2.md D2). 시세와 수집 실행 기록은
 * 건드리지 않는다. 기준이 날짜라서, 하루를 건너뛰어도 다음 날 함께 지워진다.
 */
@Component
@RunsOn(AppRole.WORKER)
public class CollectionRecordCleaner {

    private static final Logger log = LoggerFactory.getLogger(CollectionRecordCleaner.class);

    static final Duration RETENTION = Duration.ofDays(30);

    private final ApiRawResponseRepository rawResponseRepository;
    private final CollectionItemResultRepository itemResultRepository;
    private final Clock clock;

    public CollectionRecordCleaner(ApiRawResponseRepository rawResponseRepository,
                                   CollectionItemResultRepository itemResultRepository, Clock clock) {
        this.rawResponseRepository = rawResponseRepository;
        this.itemResultRepository = itemResultRepository;
        this.clock = clock;
    }

    @Scheduled(cron = "${collection.record-cleanup-cron:0 0 5 * * *}")
    public void deleteExpired() {
        OffsetDateTime cutoff = OffsetDateTime.now(clock).minus(RETENTION);
        int rawResponses = rawResponseRepository.deleteCalledBefore(cutoff);
        int itemResults = itemResultRepository.deleteForRunsStartedBefore(cutoff);
        log.info("collection records older than {} days deleted: {} raw response(s), {} item result(s)",
                RETENTION.toDays(), rawResponses, itemResults);
    }
}
