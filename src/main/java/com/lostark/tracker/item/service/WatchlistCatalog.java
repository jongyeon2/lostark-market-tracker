package com.lostark.tracker.item.service;

import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 수집 품목 명단({@code catalog/watchlist.yml})을 읽고 검사한다. 한 줄이라도 잘못됐으면 전체를 거부한다. 일부만
 * 읽어서 적용하면 읽지 못한 품목이 "명단에서 빠진 것"으로 보여 수집이 멈추기 때문이다.
 */
final class WatchlistCatalog {

    static final String ICON_ROOT = "https://cdn-lostark.game.onstove.com/efui_iconatlas/";

    private static final String ENGRAVING_GROUP = "각인서";
    private static final Set<String> ROLES = Set.of("MATERIAL", "DEALER", "SUPPORT");

    /** 모르는 필드가 있으면 거부한다. 그래서 필드 이름의 오타도 걸린다. Jackson 3부터는 기본값이 아니라서 직접 켠다. */
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    /** 명단의 한 줄. {@code trades}가 있으면 숫자마다 품목이 하나씩 생긴다. */
    private record Line(String id, String name, String category, String group, String role, String icon,
                        List<Integer> trades) {
    }

    private WatchlistCatalog() {
    }

    /** @throws IllegalStateException 비었거나, 형식이 틀렸거나, 같은 품목이 두 번 있으면 */
    static List<CatalogItem> load(Resource resource) {
        List<Line> lines = read(resource);
        if (lines == null || lines.isEmpty()) {
            throw new IllegalStateException("watchlist is empty");
        }

        List<CatalogItem> items = new ArrayList<>();
        Set<CatalogItem.Key> seen = new HashSet<>();
        Map<String, Boolean> splitByTrade = new HashMap<>();
        for (Line line : lines) {
            validate(line);
            boolean split = line.trades() != null;
            // 같은 Id에 일반 품목과 거래 조건별 품목이 섞이면, 수집기가 일반 품목에 아무 조건의 가격이나 넣는다(V11).
            Boolean before = splitByTrade.putIfAbsent(line.id(), split);
            if (before != null && before != split) {
                throw new IllegalStateException("watchlist mixes plain and per-trade lines: " + line);
            }
            List<Integer> trades = split ? line.trades() : Collections.singletonList(null);
            for (Integer trade : trades) {
                CatalogItem item = new CatalogItem(line.id(), trade, line.name(), line.category(),
                        ICON_ROOT + line.icon(), line.group(), line.role());
                if (!seen.add(item.key())) {
                    throw new IllegalStateException("watchlist has the same item twice: " + line);
                }
                items.add(item);
            }
        }
        return items;
    }

    private static List<Line> read(Resource resource) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try (InputStream in = resource.getInputStream()) {
            Object yaml = new Yaml(new SafeConstructor(options)).load(in);
            // "trades:"처럼 값을 빠뜨리면 필드가 없는 것과 똑같이 읽혀, 거래 조건별 품목이 일반 품목으로 바뀐다.
            if (yaml instanceof List<?> lines) {
                for (Object line : lines) {
                    if (line instanceof Map<?, ?> fields && fields.containsValue(null)) {
                        throw new IllegalStateException("a field has no value: " + line);
                    }
                }
            }
            return MAPPER.convertValue(yaml, new TypeReference<List<Line>>() {
            });
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("watchlist cannot be read: " + resource.getDescription(), e);
        }
    }

    private static void validate(Line line) {
        boolean valid = line != null
                && matches(line.id(), "\\d+")
                && matches(line.category(), "\\d+")
                && matches(line.name(), "\\S.*\\S")
                && matches(line.group(), "\\S.*\\S")
                && matches(line.icon(), "[\\w/]+\\.png")
                && line.role() != null && ROLES.contains(line.role())
                // 화면이 각인서는 역할로, 나머지는 그룹으로 분류한다(categories.ts). 어긋나면 아무 데도 안 나오거나 두 곳에 나온다.
                && ENGRAVING_GROUP.equals(line.group()) != "MATERIAL".equals(line.role())
                && (line.trades() == null || !line.trades().isEmpty()
                        && line.trades().stream().allMatch(trade -> trade != null && trade >= 0));
        if (!valid) {
            throw new IllegalStateException("watchlist has an invalid line: " + line);
        }
    }

    private static boolean matches(String value, String regex) {
        return value != null && value.matches(regex);
    }
}
