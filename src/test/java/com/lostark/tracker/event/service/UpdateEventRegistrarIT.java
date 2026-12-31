package com.lostark.tracker.event.service;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.news.client.LostarkNewsClient;
import com.lostark.tracker.news.client.NoticePageClient;
import com.lostark.tracker.news.dto.NewsDtos.NewsNotice;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 주간 공지를 이벤트로 등록하는 규칙을 실제 PostgreSQL에서 확인한다. 공지와 본문은 가짜로 넣는다. */
@SpringBootTest
class UpdateEventRegistrarIT extends PostgresRedisContainers {

    private static final NewsNotice UPDATE = notice(13645, "12월 30일(수) 업데이트 내역 안내", "2026-12-30T09:59:48.09");
    /** 공지가 올라온 지 5분 뒤(한국 시각 12월 30일 10시 5분). */
    private static final Instant FIVE_PAST_TEN = Instant.parse("2026-12-30T01:05:00Z");

    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    NoticeCheckTime noticeCheckTime;

    private final LostarkNewsClient newsClient = mock(LostarkNewsClient.class);
    private final NoticePageClient noticePageClient = mock(NoticePageClient.class);

    @BeforeEach
    void clean() {
        gameEventRepository.deleteAll();
        when(noticePageClient.readBody(anyString())).thenReturn(Optional.of("[콘텐츠] 오류 수정"));
    }

    private static NewsNotice notice(int number, String title, String date) {
        return new NewsNotice(title, "https://lostark.game.onstove.com/News/Notice/Views/" + number, date, "공지");
    }

    private UpdateEventRegistrar registrarAt(Instant now) {
        return new UpdateEventRegistrar(newsClient, noticePageClient, gameEventRepository, noticeCheckTime,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private void runAt(Instant now, NewsNotice... notices) {
        when(newsClient.fetchAllNotices()).thenReturn(List.of(notices));
        registrarAt(now).registerNewUpdates();
    }

    @Test
    void registersWeeklyNoticesAtTenInTheMorningKst() {
        when(noticePageClient.readBody(UPDATE.link())).thenReturn(Optional.of("[신규 레이드 '예시' 추가]"));

        runAt(FIVE_PAST_TEN, UPDATE,
                notice(13619, "12월 16일(수) 로스트아크 정기 점검 완료 안내(내용 추가)", "2026-12-16T09:59:00"));

        assertThat(gameEventRepository.findAll())
                .extracting(GameEvent::getEventType, GameEvent::getTitle, e -> e.getOccurredAt().toInstant(),
                        GameEvent::getSourceUrl)
                .containsExactlyInAnyOrder(
                        tuple(EventType.NEW_RAID, "신규 레이드 '예시' 추가", Instant.parse("2026-12-30T01:00:00Z"),
                                UPDATE.link()),
                        tuple(EventType.GENERAL_PATCH, "일반 패치", Instant.parse("2026-12-16T01:00:00Z"),
                                "https://lostark.game.onstove.com/News/Notice/Views/13619"));
    }

    /** 관리자 화면이 "마지막 확인"으로 보여 준다. 목록을 읽지 못한 때는 확인한 것으로 치지 않는다. */
    @Test
    void remembersWhenTheNoticesWereLastRead() {
        runAt(FIVE_PAST_TEN);
        when(newsClient.fetchAllNotices()).thenThrow(new IllegalStateException("notice API down"));
        registrarAt(FIVE_PAST_TEN.plusSeconds(3600)).registerNewUpdates();

        assertThat(noticeCheckTime.find()).contains(FIVE_PAST_TEN);
    }

    @Test
    void ignoresOtherNotices() {
        runAt(FIVE_PAST_TEN,
                notice(1, "12월 30일(수) 정기 점검 안내", "2026-12-29T16:00:41.753"),
                notice(2, "12월 26일(토) 로스트아크 임시 점검 완료 안내", "2026-12-26T06:45:00"),
                notice(3, "12월 26일(토) 긴급 점검 완료 안내", "2026-12-26T19:00:10.023"),
                notice(4, "11월 4일(수) 클라이언트 패치 안내", "2026-11-04T16:20:00"),
                notice(5, "로스트아크 쿠폰 연장 및 12/23 업데이트 노트 공지 공개 시간 안내", "2026-12-22T16:12:00"));

        assertThat(gameEventRepository.findAll()).isEmpty();
    }

    @Test
    void keepsWhatAdminChangedOnTheNextRun() {
        runAt(FIVE_PAST_TEN, UPDATE);
        GameEvent registered = gameEventRepository.findAll().getFirst();
        registered.replace(EventType.MAJOR_UPDATE, "고친 이름", registered.getOccurredAt().plusDays(1), null);
        gameEventRepository.save(registered);

        runAt(FIVE_PAST_TEN.plusSeconds(3600), UPDATE);

        assertThat(gameEventRepository.findAll()).extracting(GameEvent::getTitle).containsExactly("고친 이름");
    }

    @Test
    void skipsDayThatAdminAlreadyRegistered() {
        // 한국 시각으로는 12월 30일 오전 6시이고, UTC로는 아직 29일이다.
        gameEventRepository.save(new GameEvent(EventType.MAJOR_UPDATE, "직접 등록",
                OffsetDateTime.parse("2026-12-29T21:00:00Z"), null));

        runAt(FIVE_PAST_TEN, UPDATE);

        assertThat(gameEventRepository.findAll()).extracting(GameEvent::getTitle).containsExactly("직접 등록");
        verify(noticePageClient, never()).readBody(anyString());
    }

    @Test
    void registersPatchEvenIfAnotherKindOfEventIsOnTheSameDay() {
        gameEventRepository.save(new GameEvent(EventType.SEASON_END, "시즌 종료",
                OffsetDateTime.parse("2026-12-30T01:00:00Z"), null));

        runAt(FIVE_PAST_TEN, UPDATE);

        assertThat(gameEventRepository.findAll()).extracting(GameEvent::getEventType)
                .containsExactlyInAnyOrder(EventType.SEASON_END, EventType.GENERAL_PATCH);
    }

    @Test
    void readsNoticeOnTheNextRunWhenTheFirstTryFails() {
        when(noticePageClient.readBody(UPDATE.link()))
                .thenReturn(Optional.empty(), Optional.of("클래스 밸런스 패치"));

        runAt(FIVE_PAST_TEN, UPDATE);
        assertThat(gameEventRepository.findAll()).isEmpty();

        runAt(FIVE_PAST_TEN.plusSeconds(3600), UPDATE);
        assertThat(gameEventRepository.findAll()).extracting(GameEvent::getEventType)
                .containsExactly(EventType.BALANCE_PATCH);
    }

    @Test
    void registersGeneralPatchWhenNoticeStaysUnreadableForOneDay() {
        when(noticePageClient.readBody(UPDATE.link())).thenReturn(Optional.empty());

        runAt(FIVE_PAST_TEN, UPDATE);
        assertThat(gameEventRepository.findAll()).isEmpty();

        runAt(FIVE_PAST_TEN.plusSeconds(24 * 3600), UPDATE);
        assertThat(gameEventRepository.findAll()).extracting(GameEvent::getEventType)
                .containsExactly(EventType.GENERAL_PATCH);
    }

    @Test
    void oneBrokenNoticeDoesNotStopTheRest() {
        runAt(FIVE_PAST_TEN, notice(9, "12월 23일(수) 업데이트 내역 안내", "날짜 아님"), UPDATE);

        assertThat(gameEventRepository.findAll()).extracting(GameEvent::getSourceUrl).containsExactly(UPDATE.link());
    }

    @Test
    void doesNothingWhenNoticesCannotBeRead() {
        when(newsClient.fetchAllNotices()).thenThrow(new IllegalStateException("API 오류"));

        registrarAt(FIVE_PAST_TEN).registerNewUpdates();

        assertThat(gameEventRepository.findAll()).isEmpty();
    }
}
