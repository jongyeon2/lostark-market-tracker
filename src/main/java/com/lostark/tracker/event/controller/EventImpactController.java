package com.lostark.tracker.event.controller;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.common.web.error.InvalidRequestException;
import com.lostark.tracker.common.web.error.ItemNotFoundException;
import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.dto.EnrichedEventImpactResponse;
import com.lostark.tracker.event.dto.EventImpactResponse;
import com.lostark.tracker.event.service.EventImpactService;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;

/**
 * 이벤트 영향 조회(IMPACT-01): {@code GET /api/items/{id}/event-impact?window=N}은 게임 이벤트마다 이벤트 전후
 * ±N시간 안에서 이 품목의 전/후 기준점 {@code min_price}와 {@code change_rate}를 반환한다(시간적 상관, D-07).
 * {@link com.lostark.tracker.price.controller.PricesController}와 별개의 컨트롤러이며, 04-02에서 이미 permitAll한
 * {@code /api/items/**} 아래에 있다.
 *
 * <p>{@code window}는 필수 정수(시간 단위)다. 검증은 {@code PricesController}와 같다. 400 window 검사를 404 존재
 * 확인보다 먼저 하고(D-08/D-13), 공통 {@code ApiExceptionHandler} 계약의 {@link InvalidRequestException}(400)과
 * {@link ItemNotFoundException}(404)을 재사용한다. 새 예외 타입은 만들지 않는다. {@code window} 누락 ->
 * {@code MissingServletRequestParameterException}(400), 정수가 아닌 값 ->
 * {@code MethodArgumentTypeMismatchException}(400)은 이미 처리되므로 500이 나지 않는다.
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/items")
public class EventImpactController {

    /** 신선도나 N+1과 별개로, window에 상한이 없으면 거대한 범위 스캔을 부른다. 7일로 제한한다(D-08). */
    private static final int MAX_WINDOW_HOURS = 168;

    /**
     * 클라이언트가 지정하지 않을 때의 기본 페이지 크기(2026-07-20). 예전에는 모든 이벤트를 반환했는데, 이벤트가 1만
     * 건이면 응답이 3~4MB가 되고 클라이언트가 이를 전부 렌더링하게 된다.
     */
    private static final int DEFAULT_LIMIT = 50;
    /** {@code limit}의 상한. MAX_WINDOW_HOURS와 같은 이유로, 클라이언트가 풀 수 없는 제한이다. */
    private static final int MAX_LIMIT = 200;

    /**
     * 프론트의 정렬 어휘 -> {@code occurred_at} 방향. 닫힌 집합이며 그 밖의 값은 400이다.
     *
     * <p>조용히 기본값으로 돌리는 편이 오히려 더 나쁘다. 화면에는 "오래된순"이라고 나오는데 목록은 최신순으로 남아
     * "정렬했는데 안 바뀐다"가 된다. {@code MarketSearchService}가 정렬 어휘에 적용하는 규칙과 같고 이유도 같다.
     */
    private static final Map<String, Sort.Direction> SORT = Map.of(
            "occurred_desc", Sort.Direction.DESC,
            "occurred_asc", Sort.Direction.ASC);

    private final EventImpactService eventImpactService;
    private final TrackedItemRepository trackedItemRepository;

    public EventImpactController(EventImpactService eventImpactService,
                                 TrackedItemRepository trackedItemRepository) {
        this.eventImpactService = eventImpactService;
        this.trackedItemRepository = trackedItemRepository;
    }

    /**
     * @param types 쉼표로 구분한 {@link EventType} 이름. 생략하거나 비우면 모든 종류를 뜻한다. 모르는 이름은 조용히
     * 버리지 않고 400을 반환한다. 버리면 오타가 "없는 종류를 요청했다"가 아니라 "그런 이벤트에는 영향 데이터가
     * 없다"로 보인다.
     * @param sort {@code occurred_desc}(기본) 또는 {@code occurred_asc}. {@link #SORT} 참고.
     * @param limit 반환할 최대 이벤트 수, 1..{@value #MAX_LIMIT}, 기본 {@value #DEFAULT_LIMIT}.
     */
    @GetMapping("/{id}/event-impact")
    public EnrichedEventImpactResponse eventImpact(
            @PathVariable long id,
            @RequestParam int window,
            @RequestParam(required = false) String types,
            @RequestParam(defaultValue = "occurred_desc") String sort,
            @RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit) {
        // D-08/D-13에 따라 모든 파라미터 검증(400)을 존재 확인(404)보다 먼저 한다.
        if (window <= 0) {
            throw new InvalidRequestException("window must be a positive number of hours");
        }
        if (window > MAX_WINDOW_HOURS) {
            throw new InvalidRequestException("window must be <= " + MAX_WINDOW_HOURS + " hours");
        }
        Sort.Direction direction = SORT.get(sort);
        if (direction == null) {
            throw new InvalidRequestException("sort must be one of: occurred_desc, occurred_asc");
        }
        if (limit < 1) {
            throw new InvalidRequestException("limit must be at least 1");
        }
        if (limit > MAX_LIMIT) {
            throw new InvalidRequestException("limit must be <= " + MAX_LIMIT);
        }
        Collection<EventType> eventTypes = parseTypes(types);
        // findById(existsById와 같은 1회 조회)로 래퍼에 넣을 품목 부가 정보도 함께 얻는다.
        TrackedItem item = trackedItemRepository.findById(id)
                .orElseThrow(() -> new ItemNotFoundException(id));
        // 컨트롤러가 서비스 결과를 감싸 부가 정보를 최상위 메타데이터로 붙인다(ITEM-04).
        EventImpactResponse base = eventImpactService.eventImpact(id, window, eventTypes, direction, limit);
        return new EnrichedEventImpactResponse(
                base.itemId(), base.window(), base.totalCount(), base.firstDataDate(),
                item.getIconUrl(), item.getItemGroup(), item.getRoleGroup(),
                base.events());
    }

    /**
     * {@code types} -> 포함할 이벤트 종류. 생략하거나 비우면 모든 종류를 뜻하며, null이 아니라 enum 전체 집합으로
     * 표현해 리포지토리의 쿼리 경로를 하나로 유지한다(null 분기 없음).
     *
     * <p>모르는 이름이면 유효한 값을 나열한 400을 반환한다. 버리면 오타가 그럴듯한 빈 결과로 바뀐다. 화면은 이
     * 품목에 그런 이벤트의 영향 데이터가 없다고 말하게 되는데, 이는 "그런 종류는 없다"와 다른 주장이다.
     */
    private static Collection<EventType> parseTypes(String types) {
        if (types == null || types.isBlank()) {
            return EnumSet.allOf(EventType.class);
        }
        EnumSet<EventType> parsed = EnumSet.noneOf(EventType.class);
        for (String raw : types.split(",")) {
            String name = raw.trim();
            if (name.isEmpty()) {
                continue;
            }
            try {
                parsed.add(EventType.valueOf(name));
            } catch (IllegalArgumentException e) {
                throw new InvalidRequestException(
                        "unknown event type: " + name + " (valid: " + EnumSet.allOf(EventType.class) + ")");
            }
        }
        // "types=,,"는 해석하면 아무것도 남지 않는다. "아무것도 일치하지 않음"이 아니라 필터 없음으로 처리한다.
        // 그러지 않으면 데이터 문제처럼 보이는 빈 화면이 나온다.
        return parsed.isEmpty() ? EnumSet.allOf(EventType.class) : parsed;
    }
}
