package com.lostark.tracker.event.service;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.event.service.UpdateNoticeClassifier.Classified;
import com.lostark.tracker.news.client.LostarkNewsClient;
import com.lostark.tracker.news.client.NoticePageClient;
import com.lostark.tracker.news.dto.NewsDtos.NewsNotice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 매주 올라오는 업데이트 공지를 보고 게임 이벤트를 자동으로 등록한다. 공지는 보통 수요일 오전 10시 직전에 올라온다.
 *
 * <p>한 시간마다 최근 석 달 치 공지를 훑어 아직 없는 것만 등록한다. 점검이 길어지거나 서버가 꺼져 있어 한 번 놓쳐도 다음
 * 실행이 채운다. 이미 등록한 이벤트는 다시 건드리지 않으므로, 관리자가 종류나 이름을 고쳐도 그대로 남는다. 대신 관리자가
 * 지우면 다음 실행이 다시 등록한다.
 */
@Component
@RunsOn(AppRole.WORKER)
public class UpdateEventRegistrar {

    private static final Logger log = LoggerFactory.getLogger(UpdateEventRegistrar.class);

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /**
     * 매주 올라오는 공지의 제목. 업데이트가 있는 주는 "12월 30일(수) 업데이트 내역 안내", 작은 수정만 있는 주는 "12월
     * 16일(수) 로스트아크 정기 점검 완료 안내"다. 매주 하는 점검만 다루므로 임시 점검과 긴급 점검은 맞지 않아야 한다.
     */
    private static final Pattern WEEKLY_NOTICE_TITLE = Pattern.compile(
            "^\\d{1,2}월 \\d{1,2}일\\(.\\) (로스트아크 )?(업데이트 내역|정기 점검 완료) 안내.*");

    /** 이벤트 시각은 공지가 올라온 날의 오전 10시로 맞춘다. 정기 점검이 끝나는 시각이다. */
    private static final LocalTime PATCH_TIME = LocalTime.of(10, 0);

    /** 공지가 올라온 지 이만큼 지나도 본문을 읽지 못하면 일반 패치로 등록한다. 그전에는 다음 실행이 다시 시도한다. */
    private static final Duration BODY_RETRY_PERIOD = Duration.ofDays(1);

    /** 패치와 상관없이 열리는 이벤트. 같은 날 등록되어 있어도 그 주 패치는 따로 등록한다. */
    private static final Set<EventType> NOT_A_PATCH = Set.of(EventType.LOA_ON, EventType.SEASON_END);

    private final LostarkNewsClient newsClient;
    private final NoticePageClient noticePageClient;
    private final GameEventRepository gameEventRepository;
    private final NoticeCheckTime noticeCheckTime;
    private final Clock clock;

    public UpdateEventRegistrar(LostarkNewsClient newsClient, NoticePageClient noticePageClient,
                                GameEventRepository gameEventRepository, NoticeCheckTime noticeCheckTime,
                                Clock clock) {
        this.newsClient = newsClient;
        this.noticePageClient = noticePageClient;
        this.gameEventRepository = gameEventRepository;
        this.noticeCheckTime = noticeCheckTime;
        this.clock = clock;
    }

    @Scheduled(cron = "${event.auto-register-cron:0 5 * * * *}")
    public void scheduledCheck() {
        // 스케줄러 스레드는 하나이고 시세 수집도 거기서 돈다. 여기서 홈페이지를 기다리면 수집이 늦어진다.
        Thread.ofVirtual().name("update-event-registrar").start(this::registerNewUpdates);
    }

    void registerNewUpdates() {
        List<NewsNotice> notices;
        try {
            notices = newsClient.fetchAllNotices();
        } catch (RuntimeException e) {
            log.warn("update notices not read ({})", e.getClass().getSimpleName());
            return;
        }
        noticeCheckTime.save(clock.instant());
        for (NewsNotice notice : notices) {
            if (!isWeeklyNotice(notice)) {
                continue;
            }
            try {
                registerIfNew(notice);
            } catch (RuntimeException e) {
                // 공지 하나가 잘못되어도 나머지는 등록한다.
                log.warn("update event not registered ({}): {}", e.getClass().getSimpleName(), notice.link());
            }
        }
    }

    private static boolean isWeeklyNotice(NewsNotice notice) {
        return notice.title() != null && WEEKLY_NOTICE_TITLE.matcher(notice.title()).matches();
    }

    private void registerIfNew(NewsNotice notice) {
        // 공지의 날짜는 시간대 표시가 없는 한국 시각이다.
        LocalDateTime publishedAt = LocalDateTime.parse(notice.date());
        if (isAlreadyRegistered(notice.link(), publishedAt.toLocalDate())) {
            return;
        }
        Optional<String> body = noticePageClient.readBody(notice.link());
        LocalDateTime nowKst = LocalDateTime.now(clock.withZone(KST));
        if (body.isEmpty() && nowKst.isBefore(publishedAt.plus(BODY_RETRY_PERIOD))) {
            return;
        }
        if (body.isEmpty()) {
            log.warn("update event registered without reading its notice: {}", notice.link());
        }
        Classified classified = UpdateNoticeClassifier.classify(body.orElse(""));
        OffsetDateTime occurredAt = publishedAt.toLocalDate().atTime(PATCH_TIME).atZone(KST).toOffsetDateTime();
        gameEventRepository.save(
                GameEvent.fromNotice(classified.type(), classified.title(), occurredAt, notice.link()));
        log.info("update event registered: {} {} ({})",
                publishedAt.toLocalDate(), classified.type(), classified.title());
    }

    /** 같은 공지로 등록했거나, 관리자가 그날의 패치를 이미 등록했으면 true. */
    private boolean isAlreadyRegistered(String link, LocalDate date) {
        if (gameEventRepository.existsBySourceUrl(link)) {
            return true;
        }
        OffsetDateTime dayStart = date.atStartOfDay(KST).toOffsetDateTime();
        return gameEventRepository.findByOccurredAtBetween(dayStart, dayStart.plusDays(1).minusSeconds(1)).stream()
                .anyMatch(event -> !NOT_A_PATCH.contains(event.getEventType()));
    }
}
