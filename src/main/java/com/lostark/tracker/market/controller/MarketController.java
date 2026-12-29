package com.lostark.tracker.market.controller;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.common.web.error.InvalidRequestException;
import com.lostark.tracker.market.dto.MarketSearchResponse;
import com.lostark.tracker.market.service.MarketSearchService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

/**
 * 아바타·모험의 서 실시간 시세 검색 조회 API(거래소 카테고리 확장). {@link MarketSearchService}로 넘기는 얇은
 * 계층이며 저장하지 않는다. 카테고리 코드와 아바타 부위 집합은 서버에 고정되어 있어 클라이언트가 임의의 카테고리를
 * 검색할 수 없다.
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/market")
public class MarketController {

    /** 아바타 상위 카테고리 — 여기에 CharacterClass 필터를 걸면 그 직업의 모든 부위가 나온다. */
    private static final String AVATAR_ROOT = "20000";
    /** 아바타 부위 카테고리 10종(전체 제외). 이 집합 밖의 {@code part}는 400이며 업스트림으로 절대 넘기지 않는다. */
    private static final Set<String> AVATAR_PARTS = Set.of(
            "20005", "20010", "20020", "20030", "20050", "20060", "20070", "21400", "21500", "21600");

    private final MarketSearchService service;

    public MarketController(MarketSearchService service) {
        this.service = service;
    }

    /** 아바타 직업 드롭다운에 쓰는 플레이 가능 직업 30종. */
    @GetMapping("/classes")
    public List<String> classes() {
        return service.getClasses();
    }

    /**
     * 모험의 서 전량(약 140개). 페이지, 정렬, 쿼리 파라미터가 없다.
     *
     * <p>2026-07-20 전에는 페이지 단위로 그대로 넘겼다. 대륙별 분류 화면에는 한 대륙의 수집품 7개가 필요한데,
     * 이들이 약 14페이지 전체에 흩어져 있어(업스트림 카테고리에는 하위 카테고리도 대륙 필터도 없다 — 실측) 페이지
     * 단위 계약으로는 제공할 수 없다. 클라이언트가 대륙 매핑을 갖고 이 행들에서 검색·정렬을 직접 한다. 이 방식이
     * 이전 계약보다 API 호출도 적은 이유는 {@link MarketSearchService#getAdventureAll()} 참고.
     */
    @GetMapping("/adventure")
    public MarketSearchResponse adventure() {
        return service.getAdventureAll();
    }

    /**
     * 아바타 검색 — {@code class}는 필수다(사용자 결정: 없으면 부위 하나만 해도 약 2,100개다). {@code part}는
     * 선택값으로 부위 10종 중 하나로 좁히며, 생략하면 상위 카테고리로 그 직업의 모든 부위를 검색한다.
     * {@code q}/정렬/페이지는 평소와 같다.
     */
    @GetMapping("/avatar")
    public MarketSearchResponse avatar(
            @RequestParam(name = "class") String characterClass,
            @RequestParam(required = false) String part,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "min_price") String sort,
            @RequestParam(defaultValue = "asc") String dir,
            @RequestParam(defaultValue = "1") int page) {
        if (characterClass == null || characterClass.isBlank()) {
            throw new InvalidRequestException("직업을 선택해 주세요");
        }
        String category = AVATAR_ROOT;
        if (part != null && !part.isBlank()) {
            if (!AVATAR_PARTS.contains(part)) {
                throw new InvalidRequestException("부위 코드가 올바르지 않습니다");
            }
            category = part;
        }
        return service.search(category, characterClass, q, page, sort, dir);
    }
}
