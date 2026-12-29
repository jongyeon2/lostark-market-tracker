package com.lostark.tracker.item.repository;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V10(2부 개편으로 1부 재련 품목 비활성화)의 SQL을 실제 행에 적용해 검증한다. Flyway는 테스트 부팅 때 빈 테이블에
 * 이미 V10을 실행했으므로, 같은 SQL 파일을 그룹별 행이 있는 상태에서 다시 실행한다(마이그레이션은 멱등 UPDATE).
 *
 * <p>지켜야 할 것: 1부 재련 3그룹만 active=false로 바뀌고, 행 자체는 남아 있으며(아카이브 자산), 2부에도 유효한
 * 각인서·아크그리드젬은 그대로 수집 대상(active=true)이어야 한다.
 */
@SpringBootTest
@ActiveProfiles("test")
class DeactivatePart1RefiningMigrationIT extends PostgresRedisContainers {

    private static final String V10 = "db/migration/V10__deactivate_part1_refining_items.sql";

    @Autowired
    TrackedItemRepository trackedItemRepository;
    @Autowired
    PriceSnapshotRepository priceSnapshotRepository;
    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clean() {
        priceSnapshotRepository.deleteAll();
        trackedItemRepository.deleteAll();
    }

    @Test
    void deactivatesOnlyPart1RefiningGroupsAndKeepsRows() throws IOException {
        trackedItemRepository.saveAll(List.of(
                item("66102006", "운명의 파괴석", "50010", "재련재료", "MATERIAL"),
                item("66112717", "장인의 야금술 : 4단계", "50020", "상급재련", "MATERIAL"),
                item("66111131", "용암의 숨결", "50020", "재련보조", "MATERIAL"),
                item("67400003", "질서의 젬 : 안정", "230000", "아크그리드젬", "MATERIAL"),
                item("65203405", "각인서 샘플", "40000", "각인서", "SUPPORT")));

        String sql = new ClassPathResource(V10).getContentAsString(StandardCharsets.UTF_8);
        jdbcTemplate.execute(sql);
        jdbcTemplate.execute(sql); // 재실행해도 결과가 같아야 한다(멱등).

        assertThat(trackedItemRepository.count()).isEqualTo(5); // 삭제 없음 — 1부 시세 기록 아카이브용
        assertThat(trackedItemRepository.findByActiveTrue())
                .extracting(TrackedItem::getItemGroup)
                .containsExactlyInAnyOrder("아크그리드젬", "각인서");
    }

    private static TrackedItem item(String id, String name, String category, String group, String role) {
        return new TrackedItem(id, name, category, "https://cdn.example/" + id + ".png", group, role);
    }
}
