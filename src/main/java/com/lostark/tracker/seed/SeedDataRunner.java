package com.lostark.tracker.seed;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.seed.SyntheticDemoData.SeedSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * {@code seed} 프로필에서만 기동 시 합성 데모 데이터를 시드한다(DIST-03).
 * {@link com.lostark.tracker.item.service.CatalogReconciler}({@code @Order(1)}) 다음에 실행되므로,
 * {@link SyntheticDemoData#seed()}가 {@code findByActiveTrue()}를 읽기 전에 워치리스트 품목이 이미 있다.
 *
 * <p>반환된 건수만 기록하고 요청 본문, 헤더, 비밀값은 절대 기록하지 않는다. {@code seed}에서는 실제
 * {@code @Scheduled} 수집기가 조용히 있으므로({@code application-seed.yml}의 긴
 * {@code collection.initial-delay-ms}) 데모에 {@code LOSTARK_API_KEY}가 필요 없다.
 */
@Component
@RunsOn(AppRole.WORKER)
@Profile("seed")
@Order(2)
public class SeedDataRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedDataRunner.class);

    private final SyntheticDemoData syntheticDemoData;

    public SeedDataRunner(SyntheticDemoData syntheticDemoData) {
        this.syntheticDemoData = syntheticDemoData;
    }

    @Override
    public void run(ApplicationArguments args) {
        SeedSummary summary = syntheticDemoData.seed();
        log.info("[seed] synthetic demo data ready: {} price snapshots, {} game events, {} collection runs",
                summary.snapshots(), summary.events(), summary.runs());
    }
}
