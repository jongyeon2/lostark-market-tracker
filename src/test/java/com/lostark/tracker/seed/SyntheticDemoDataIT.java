package com.lostark.tracker.seed;

import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.event.dto.EventImpactItem;
import com.lostark.tracker.event.dto.EventImpactResponse;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.dto.TimelineResponse;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.seed.SyntheticDemoData.SeedSummary;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code seed} 합성 데이터가 핵심 데모를 만들어 낸다는 것(DIST-03, ROADMAP success criteria 2 & 4)을
 * Testcontainers에서 처음부터 끝까지 증명한다. {@link SyntheticDemoData#seed()} 이후 타임라인 조회가 비어 있지
 * 않고, 이벤트 영향도 전부 {@code insufficient_data}가 아니라 {@code status:"ok"}와 null이 아닌 (실제)
 * {@code change_rate}를 가진 이벤트를 ≥1개 반환한다. 두 번째 {@code seed()}가 멱등이라는 것(스냅샷 수 그대로)도
 * 증명한다.
 *
 * <p>{@code CatalogReconciler}가 비활성인({@code @Profile({dev,seed,prod})}) {@code test} 프로필에서 실행되므로, 활성
 * 품목 픽스처를 직접 만들고 {@code seed()}를 직접 호출한다. 조회 기간은 시더가 쓰는 것과 같은 {@link Clock}에서
 * 구하므로, 실제 시각과 관계없이 항상 합성 구간을 포함한다.
 *
 * <p>🔑 그 시계는 앱의 {@code Clock.systemUTC()} 빈이 아니라 테스트마다 멈춰 둔 시계({@link #frozenClock})다.
 * {@link SyntheticDemoData#seed()}는 호출할 때마다 시계에서 10분 틱 격자를 다시 구한다. 그래서 두 {@code seed()}
 * 호출이 격자 경계를 걸치면 서로 다른 격자를 계산하고 두 번째 호출이 새 틱을 써서, 아래 두 번 시드하는 테스트 두
 * 개가 확인하는 멱등성이 깨진다. 가정이 아니라 실제로 CI가 정확히 {@code 05:30:00.785Z}에
 * 실패했다(quick-260723-kcs).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class SyntheticDemoDataIT extends PostgresRedisContainers {

    @Autowired
    TestRestTemplate rest;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    GameEventRepository gameEventRepository;
    @Autowired
    CollectionRunRepository collectionRunRepository;
    /** 앱의 시계({@code Clock.systemUTC()}). 멈춘 시각을 얻는 데만 쓴다. */
    @Autowired
    Clock appClock;

    /**
     * 각 테스트 시작 시점에 멈춘 앱 시계. (테스트를 과거의 고정 날짜로 옮기지 않고) 시계를 멈추면 시드 데이터가 늘
     * 있던 자리, 즉 실제 "지금" 근처에 남는다. 그래서 아래의 타임라인 기간과 오래된 실행의 순서가 예전과 같은
     * 의미를 유지하고, 격자 경계 경합만 사라진다. 클래스 javadoc 참고.
     */
    Clock frozenClock;

    /** 테스트 대상. 주입받은 빈 대신 테스트마다 {@link #frozenClock}으로 새로 만든다. */
    SyntheticDemoData syntheticDemoData;

    @BeforeEach
    void clean() {
        // FK 순서: 자식 스냅샷 먼저, 그다음 품목, 그다음 이벤트(조회 IT와 동일).
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
        gameEventRepository.deleteAll();
        // collection_run은 위 테이블들과 FK가 없다. 각 테스트가 알려진 실행 이력에서 시작하도록 비운다.
        collectionRunRepository.deleteAll();

        frozenClock = Clock.fixed(Instant.now(appClock), ZoneOffset.UTC);
        syntheticDemoData = new SyntheticDemoData(trackedItemRepository, priceSnapshotRepository,
                gameEventRepository, collectionRunRepository, frozenClock);
    }

    @Test
    void seedYieldsNonEmptyTimelineAndAnEventImpactOk() {
        TrackedItem item = trackedItemRepository.save(new TrackedItem("9001", "데모 아이템", "50010"));

        SeedSummary summary = syntheticDemoData.seed();
        assertThat(summary.snapshots()).isPositive();
        assertThat(summary.events()).isGreaterThanOrEqualTo(2);

        // 타임라인: 시더의 시계에서 구한 기간으로, 8일 구간을 넉넉히 감싼다.
        OffsetDateTime now = OffsetDateTime.now(frozenClock);
        ResponseEntity<TimelineResponse> timeline = rest.getForEntity(
                "/api/items/{id}/prices?from={from}&to={to}", TimelineResponse.class,
                item.getId(), now.minusDays(9).toString(), now.plusHours(1).toString());
        assertThat(timeline.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(timeline.getBody()).isNotNull();
        assertThat(timeline.getBody().snapshots()).isNotEmpty();

        // 이벤트 영향: 실제(null이 아닌) change_rate와 상태 "ok"를 가진 이벤트가 ≥1개. §2의 데모다.
        ResponseEntity<EventImpactResponse> impact = rest.getForEntity(
                "/api/items/{id}/event-impact?window={w}", EventImpactResponse.class, item.getId(), 24);
        assertThat(impact.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(impact.getBody()).isNotNull();
        assertThat(impact.getBody().events()).isNotEmpty();
        assertThat(impact.getBody().events())
                .anySatisfy(e -> {
                    assertThat(e.status()).isEqualTo("ok");
                    assertThat(e.changeRate()).isNotNull();
                });
        // "ok" 이벤트는 실제로 0이 아닌 상관을 가져야 한다(전/후 기준점이 서로 다름을 증명).
        EventImpactItem ok = impact.getBody().events().stream()
                .filter(e -> "ok".equals(e.status()))
                .findFirst().orElseThrow();
        assertThat(ok.changeRate().signum()).isNotZero();
        assertThat(ok.prePrice()).isNotNull();
        assertThat(ok.postPrice()).isNotNull();
    }

    @Test
    void seedIsIdempotent() {
        trackedItemRepository.save(new TrackedItem("9001", "데모 아이템", "50010"));

        syntheticDemoData.seed();
        long afterFirst = priceSnapshotRepository.count();
        assertThat(afterFirst).isPositive();

        syntheticDemoData.seed();
        long afterSecond = priceSnapshotRepository.count();

        // 틱별 existsBy 가드와 이벤트 count() 가드 덕분에 두 번째 실행은 아무 일도 하지 않는다. 단, 같은 틱
        // 안에서만 그렇고 그래서 시계를 멈춘다(클래스 javadoc). seed()는 "격자를 채워 넣는" 시더이므로, 더 나중
        // 틱이 새 행을 만드는 것은 올바른 동작이지 막아야 할 버그가 아니다.
        assertThat(afterSecond).isEqualTo(afterFirst);
        assertThat(gameEventRepository.count()).isEqualTo(2);
    }

    @Test
    void seedWritesSuccessRunThatBeatsAStalePersistedAuthErrorRun() {
        trackedItemRepository.save(new TrackedItem("9001", "데모 아이템", "50010"));

        // 볼륨에 남아 있던 키 없는 AUTH_ERROR 실행. 시드가 덮어야 하는 바로 그 상태다.
        OffsetDateTime now = OffsetDateTime.now(frozenClock);
        CollectionRun stale = new CollectionRun(now.minusHours(1), now.minusHours(1), 12, 0, 12, "FAILED");
        stale.setSummaryMessage("AUTH_ERROR");
        collectionRunRepository.save(stale);

        syntheticDemoData.seed();

        // 이제 가장 최근 실행(startedAt=gridNow)은 합성 SUCCESS여야 한다. 상태 카드가 읽는 값이다.
        CollectionRun latest = collectionRunRepository.findTopByOrderByStartedAtDesc().orElseThrow();
        assertThat(latest.getStatus()).isEqualTo("SUCCESS");
        assertThat(latest.getItemsAttempted()).isEqualTo(1);
        assertThat(latest.getItemsSucceeded()).isEqualTo(1);
        assertThat(latest.getItemsFailed()).isZero();
        assertThat(latest.getSummaryMessage()).isNull();

        // 같은 10분 격자에서 멱등: 두 번째 seed()가 SUCCESS 실행을 중복으로 추가하지 않는다. "같은 격자"는 운이
        // 아니라 멈춘 시계가 보장한다(클래스 javadoc).
        syntheticDemoData.seed();
        assertThat(collectionRunRepository.count()).isEqualTo(2); // 오래된 FAILED + 합성 SUCCESS 하나
    }
}
