package com.lostark.tracker.item.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 명단 파일 읽기와 검사. 잘못된 줄이 하나라도 있으면 전체를 거부해야 한다. */
class WatchlistCatalogTest {

    private static final String PLAIN =
            "- {id: 1, name: 품목 하나, category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png}\n";
    private static final String PER_TRADE =
            "- {id: 2, name: 주문서, category: 250010, group: 주문서, role: MATERIAL, icon: use/b.png, trades: [0, 1]}\n";

    @Test
    void expandsOneLineIntoOneItemPerTradeCondition() {
        assertThat(load(PLAIN + PER_TRADE)).containsExactly(
                new CatalogItem("1", null, "품목 하나", "50010", WatchlistCatalog.ICON_ROOT + "use/a.png", "성장재료", "MATERIAL"),
                new CatalogItem("2", 0, "주문서", "250010", WatchlistCatalog.ICON_ROOT + "use/b.png", "주문서", "MATERIAL"),
                new CatalogItem("2", 1, "주문서", "250010", WatchlistCatalog.ICON_ROOT + "use/b.png", "주문서", "MATERIAL"));
    }

    @Test
    void everyItemOfTheRealWatchlistHasAPlaceOnTheScreen() {
        // 화면의 분류 목록(frontend/src/features/_shared/categories.ts)과 같아야 한다.
        assertThat(WatchlistCatalog.load(new ClassPathResource("catalog/watchlist.yml")))
                .isNotEmpty()
                .allSatisfy(item -> assertThat(item.itemGroup())
                        .isIn("각인서", "성장재료", "보석", "주문서", "생활재료", "아크그리드젬"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "# 주석만 있는 파일\n",
            "[]\n",
            "watchlist: 목록이 아님\n",
            "- 문자열만 있는 줄\n",
            "- {id: 1, name: 닫지 않은 줄\n",
            // 필드 이름 오타(group -> grup)
            "- {id: 1, name: 품목, category: 50010, grup: 성장재료, role: MATERIAL, icon: use/a.png}\n",
            // 없어도 되는 필드의 이름 오타(trades -> trade). 넘어가면 거래 조건별 품목이 일반 품목 하나로 바뀐다
            "- {id: 1, name: 품목, category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png, trade: [0, 1]}\n",
            // 빠진 값(icon)
            "- {id: 1, name: 품목, category: 50010, group: 성장재료, role: MATERIAL}\n",
            // 같은 필드가 두 번
            "- {id: 1, id: 2, name: 품목, category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png}\n",
            "- {id: 여섯, name: 품목, category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png}\n",
            "- {id: 1, name: 품목, category: 50010, group: 성장재료, role: 재료, icon: use/a.png}\n",
            "- {id: 1, name: 품목, category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png, trades: []}\n",
            "- {id: 1, name: 품목, category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png, trades: [-1]}\n",
            // 값을 빠뜨린 trades
            "- {id: 1, name: 품목, category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png, trades: }\n",
            // 화면의 분류와 어긋나는 역할
            "- {id: 1, name: 품목, category: 40000, group: 각인서, role: MATERIAL, icon: use/a.png}\n",
            "- {id: 1, name: 품목, category: 50010, group: 성장재료, role: DEALER, icon: use/a.png}\n",
            // 거래 조건이 두 번
            "- {id: 1, name: 품목, category: 50010, group: 성장재료, role: MATERIAL, icon: use/a.png, trades: [0, 0]}\n",
    })
    void rejectsTheWholeListWhenAnyLineIsInvalid(String broken) {
        assertThatThrownBy(() -> load(broken)).isInstanceOf(IllegalStateException.class);
        if (broken.startsWith("- ")) {
            assertThatThrownBy(() -> load(PER_TRADE + broken)).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void rejectsDuplicatesAndMixingPlainWithPerTradeLines() {
        assertThatThrownBy(() -> load(PLAIN + PLAIN)).hasMessageContaining("twice");
        assertThatThrownBy(() -> load(PLAIN + PER_TRADE.replace("id: 2", "id: 1"))).hasMessageContaining("mixes");
        assertThatThrownBy(() -> load(PER_TRADE + PLAIN.replace("id: 1", "id: 2"))).hasMessageContaining("mixes");
    }

    private static List<CatalogItem> load(String yaml) {
        return WatchlistCatalog.load(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}
