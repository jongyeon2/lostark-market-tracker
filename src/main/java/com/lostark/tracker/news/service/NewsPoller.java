package com.lostark.tracker.news.service;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 저빈도 독립 소식 폴러(D-01/D-06). 부팅 시 한 번 갱신하고 이후 {@code news.poll-interval-ms}마다(기본 6시간, 틱이
 * 겹치지 않도록 fixedDelay) 실행한다. 거래소 수집({@code PriceCollector})과는 빈, 일정, Redis 키({@code news:latest})가
 * 따로다. 호출은 6시간에 약 2회이고 수집과 같은 {@code ApiCallGate}를 지나므로, 토큰이 없으면 잠시 기다린다.
 * 스케줄링은 {@code CollectionConfig @EnableScheduling}이 켜고, 이 빈은 worker 역할에서만 등록된다.
 *
 * <p>수집기와 마찬가지로 통합 테스트는 {@code news.initial-delay-ms}를 아주 길게 잡아(application-test.yml) 테스트
 * 부팅 중 자동 실행되지 않게 하고, IT는 mock 클라이언트로 {@link NewsService#refresh()}를 직접 호출한다.
 */
@Component
@RunsOn(AppRole.WORKER)
public class NewsPoller {

    private static final Logger log = LoggerFactory.getLogger(NewsPoller.class);

    private final NewsService newsService;

    public NewsPoller(NewsService newsService) {
        this.newsService = newsService;
    }

    @Scheduled(fixedDelayString = "${news.poll-interval-ms:21600000}",
            initialDelayString = "${news.initial-delay-ms:0}")
    public void poll() {
        log.debug("news poll tick");
        newsService.refresh();
    }
}