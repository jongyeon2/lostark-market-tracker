package com.lostark.tracker.seed;

import com.lostark.tracker.collection.domain.CollectionRun;
import com.lostark.tracker.collection.repository.CollectionRunRepository;
import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.repository.GameEventRepository;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Random;

/**
 * 합성 데모 이력을 만들어, 저장소를 막 클론한 리뷰어가 {@code LOSTARK_API_KEY} 없이도 비어 있지 않은 타임라인과
 * 동작하는 이벤트 영향을 볼 수 있게 한다(DIST-03). {@code @Profile}이 없는 일반 {@code @Component}라서, 프로필을
 * 조작하지 않고 Testcontainers에서 생성 로직을 단위 테스트할 수 있고, 스스로는 아무 동작도 하지 않는다. 부팅 시
 * {@link #seed()}를 호출하는 것은 얇은 {@link SeedDataRunner}({@code @Profile("seed")})뿐이므로
 * dev/test/prod-default 프로필에는 영향이 없다.
 *
 * <p>활성 워치리스트 품목마다 현재 틱에서 끝나는 {@value #SEED_DAYS}일(≥ 7) 구간에 10분 간격으로 {@code min_price}
 * 스냅샷을 쓴 뒤, 데모 {@code game_event} 2개를 시드한다. 두 계층 모두 멱등이다. 스냅샷은 DATA-01 유니크 키
 * {@code (tracked_item_id, collected_at)}이 없을 때만, 이벤트는 {@code game_event}가 비어 있을 때만 넣으므로,
 * {@code seed} 프로필을 다시 실행해도 중복이 생기거나 관리자 데이터를 덮어쓰지 않는다.
 *
 * <p><b>이벤트 배치와 신선도 계약.</b> 이벤트는 10분 격자에서 5분 벗어난 곳(시드된 두 틱의 가운데)에 둔다. 그래서
 * {@link com.lostark.tracker.event.service.EventImpactService}의 기준점 선택이 5분 전 틱을 {@code pre}로, 5분 후
 * 틱을 {@code post}로 고른다. 서로 다른 두 스냅샷이고 둘 다 30분 {@code STALENESS_ALLOWANCE} 안이라, 실제로 0이
 * 아닌 {@code change_rate}와 함께 {@code status:"ok"}가 나온다. (이벤트를 틱에 정확히 맞추면 {@code pre}와
 * {@code post}가 차이 0인 같은 스냅샷이 되어 변동률이 0이 된다.) 가격 생성도 인접한 틱의 값이 다르도록 보장하므로
 * 두 기준점의 값이 같아지는 일이 없다.
 */
@Component
public class SyntheticDemoData {

    /** 합성 기간(일). 데모 타임라인이 충분히 의미 있도록 7보다 크게 둔다(DIST-03). */
    private static final int SEED_DAYS = 8;
    /** 실제 수집기와 같은 수집 주기: 10분마다 스냅샷 하나. */
    private static final Duration TICK = Duration.ofMinutes(10);
    /** 8일 × 24시간 × 시간당 6틱 = 품목당 1152틱. */
    private static final int TICK_COUNT = SEED_DAYS * 24 * 6;

    /** {@link #seed()} 한 번이 쓴 내용의 요약. {@link SeedDataRunner}가 로그로 남긴다. */
    public record SeedSummary(int snapshots, int events, int runs) {
    }

    private final TrackedItemRepository trackedItemRepository;
    private final PriceSnapshotRepository priceSnapshotRepository;
    private final GameEventRepository gameEventRepository;
    private final CollectionRunRepository collectionRunRepository;
    private final Clock clock;

    public SyntheticDemoData(TrackedItemRepository trackedItemRepository,
                             PriceSnapshotRepository priceSnapshotRepository,
                             GameEventRepository gameEventRepository,
                             CollectionRunRepository collectionRunRepository,
                             Clock clock) {
        this.trackedItemRepository = trackedItemRepository;
        this.priceSnapshotRepository = priceSnapshotRepository;
        this.gameEventRepository = gameEventRepository;
        this.collectionRunRepository = collectionRunRepository;
        this.clock = clock;
    }

    /**
     * 모든 활성 품목의 합성 이력과 데모 이벤트 2개를 멱등하게 채운다. 반복 호출해도 안전하다. 틱별 가드와 이벤트 수
     * 가드가 있어 두 번째 실행은 아무 일도 하지 않는다.
     */
    @Transactional
    public SeedSummary seed() {
        OffsetDateTime gridNow = currentTickFloor();
        List<TrackedItem> items = trackedItemRepository.findByActiveTrue();

        int snapshots = 0;
        for (TrackedItem item : items) {
            snapshots += seedSnapshots(item, gridNow);
        }

        // 이벤트는 (품목별이 아니라) 전역이다. 하나도 없을 때만 한 번 시드하므로 관리자가 입력한 이벤트가
        // 중복되거나 덮어써지지 않는다. 데모 이벤트의 기준점이 될 스냅샷이 있어야 하므로 품목이 1개 이상 필요하다.
        int events = 0;
        if (!items.isEmpty() && gameEventRepository.count() == 0) {
            events = seedEvents(gridNow);
        }

        // 합성 SUCCESS collection_run을 시드해, 상태 카드가 시드된 스냅샷과 맞게 전체 품목 성공(SUCCESS)으로 보이게 한다.
        // startedAt=gridNow가 가장 최근 실행이므로, 볼륨에 남아 있던 키 없는 AUTH_ERROR 실행을 덮는다. 실제 틱과
        // 같은 엔티티와 계약을 쓰고 마커는 명시적으로 null이다(D-12: 비밀값 금지). 10분 격자에서 멱등이다.
        int runs = 0;
        if (!items.isEmpty() && !collectionRunRepository.existsByStartedAtAndStatus(gridNow, "SUCCESS")) {
            int n = items.size();
            CollectionRun run = new CollectionRun(gridNow, gridNow, n, n, 0, "SUCCESS");
            run.setSummaryMessage(null);
            collectionRunRepository.save(run);
            runs = 1;
        }
        return new SeedSummary(snapshots, events, runs);
    }

    private int seedSnapshots(TrackedItem item, OffsetDateTime gridNow) {
        long base = priceBase(item);
        int inserted = 0;
        long prevPrice = Long.MIN_VALUE;
        // 오래된 순서로 진행하므로 "이전"은 시간상 바로 앞의 틱이다.
        for (int i = TICK_COUNT - 1; i >= 0; i--) {
            OffsetDateTime at = gridNow.minus(TICK.multipliedBy(i));
            long price = priceAt(base, item.getId(), i);
            if (price == prevPrice) {
                // 인접한 틱의 값이 다르도록 보장해, 이벤트의 전/후 기준점에서 0이 아닌 변동률이 나오게 한다.
                price += 1;
            }
            prevPrice = price;
            // DATA-01 유니크 키를 지키는 틱별 멱등 삽입(다시 시드해도 추가되지 않는다).
            if (!priceSnapshotRepository.existsByTrackedItem_IdAndCollectedAt(item.getId(), at)) {
                priceSnapshotRepository.save(new PriceSnapshot(item, at, price, at));
                inserted++;
            }
        }
        return inserted;
    }

    private int seedEvents(OffsetDateTime gridNow) {
        // 격자에서 5분 벗어남 -> pre = 5분 전 틱, post = 5분 후 틱(둘 다 신선함).
        OffsetDateTime e1 = gridNow.minusDays(3).plusMinutes(5);
        OffsetDateTime e2 = gridNow.minusDays(5).plusMinutes(5);
        gameEventRepository.save(new GameEvent(EventType.LOA_ON, "로아ON 쇼케이스", e1, "데모용 합성 이벤트"));
        gameEventRepository.save(new GameEvent(EventType.MAJOR_UPDATE, "대규모 업데이트", e2, "데모용 합성 이벤트"));
        return 2;
    }

    /** 현재 시각을 10분 격자로 내림한 UTC 값(초/나노초는 0). */
    private OffsetDateTime currentTickFloor() {
        OffsetDateTime now = OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES);
        return now.withMinute((now.getMinute() / 10) * 10);
    }

    /** 외부 id에서 결정적으로 구한 품목별 고정 기준가, [1000, 5000] 범위. */
    private static long priceBase(TrackedItem item) {
        int h = Math.abs(item.getExternalItemId().hashCode());
        return 1000L + (h % 9) * 500L;
    }

    /**
     * 한 틱의 결정적 의사 난수 가격: 완만한 사인 곡선(±15%, 약 6시간 주기)에 {@code itemId + tickIndex}를 시드로 한
     * 재현 가능한 흔들림(±2%)을 더한다. 그래서 데모 시계열은 실행할 때마다 같다. 최솟값은 1이다.
     */
    private static long priceAt(long base, long itemId, int tickIndex) {
        double wave = Math.sin(tickIndex / 36.0) * 0.15;
        double jitter = (new Random(itemId * 1_000_003L + tickIndex).nextDouble() - 0.5) * 0.04;
        return Math.max(1L, Math.round(base * (1.0 + wave + jitter)));
    }
}
