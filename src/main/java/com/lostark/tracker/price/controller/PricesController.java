package com.lostark.tracker.price.controller;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.common.web.error.InvalidRequestException;
import com.lostark.tracker.common.web.error.ItemNotFoundException;
import com.lostark.tracker.event.dto.EventPoint;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import com.lostark.tracker.price.dto.DailyStatPoint;
import com.lostark.tracker.price.dto.TimelineResponse;
import com.lostark.tracker.price.repository.ItemDailyStatRepository;
import com.lostark.tracker.price.service.DownsampleService.DownsampleResult;
import com.lostark.tracker.price.service.DownsampleService;
import com.lostark.tracker.price.service.WindowQueryService.WindowResult;
import com.lostark.tracker.price.service.WindowQueryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 타임라인 조회(API-03/API-04): {@code GET /api/items/{id}/prices?from=&to=}은 기간 안의 스냅샷과 겹치는 이벤트를
 * 서로 다른 두 배열로 반환하고(D-04), 범위가 크면 스냅샷을 서버에서 자동으로 다운샘플링한다(D-08).
 * {@link com.lostark.tracker.item.controller.ItemController}와 별개의 컨트롤러다.
 *
 * <p>{@code from}/{@code to}는 UTC 시각으로 파싱한다(KST 변환 없음, D-11). 기간 조회는 공용
 * {@link WindowQueryService}(4A)에 맡기고, 스냅샷은 응답을 조립하기 전에 {@link DownsampleService}를 거친다.
 * 이벤트는 절대 다운샘플링하지 않는다. 범위 조회 결과는 캐시하지 않는다(최신가만 캐시).
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/items")
public class PricesController {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final TrackedItemRepository trackedItemRepository;
    private final WindowQueryService windowQueryService;
    private final DownsampleService downsampleService;
    private final ItemDailyStatRepository itemDailyStatRepository;

    public PricesController(TrackedItemRepository trackedItemRepository,
                            WindowQueryService windowQueryService,
                            DownsampleService downsampleService,
                            ItemDailyStatRepository itemDailyStatRepository) {
        this.trackedItemRepository = trackedItemRepository;
        this.windowQueryService = windowQueryService;
        this.downsampleService = downsampleService;
        this.itemDailyStatRepository = itemDailyStatRepository;
    }

    @GetMapping("/{id}/prices")
    public TimelineResponse prices(
            @PathVariable long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {

        // D-13에 따라 범위 검증(400)을 존재 확인(404)보다 먼저 한다. to <= from이면 from>to와 0 이하 기간을 모두
        // 거른다. 기간은 유효한데 행이 없으면 아래에서 빈 200으로 남는다.
        if (!to.isAfter(from)) {
            throw new InvalidRequestException("from must be before to (window must be positive)");
        }
        // 품목 없음 -> 03-01의 공통 계약으로 404. "기간은 유효하지만 데이터 없음"은 아래에서 200으로 남는다.
        // findById(existsById와 같은 1회 조회)로 응답에 넣을 품목 부가 정보도 함께 얻는다.
        TrackedItem item = trackedItemRepository.findById(id)
                .orElseThrow(() -> new ItemNotFoundException(id));

        WindowResult window = windowQueryService.fetchWindow(id, from, to);
        DownsampleResult downsampled = downsampleService.downsample(id, from, to, window.snapshots());
        List<EventPoint> events = window.events().stream().map(EventPoint::from).toList();

        // 백필 병합 추가(BACKFILL-03): 기간 안의 일별 평균 행을 실시간 스냅샷과 별도 배열로 담는다(D-02, 섞지
        // 않음). KST 달력 날짜 기준 기간은 백필 소스가 stat_date를 찍는 방식과 같다. 없으면 빈 배열이다(200 유지).
        // price_snapshot 조회 경로(WindowQueryService/DownsampleService)는 건드리지 않는다.
        LocalDate fromDate = from.atZoneSameInstant(KST).toLocalDate();
        LocalDate toDate = to.atZoneSameInstant(KST).toLocalDate();
        List<DailyStatPoint> backfill = itemDailyStatRepository
                .findByTrackedItemIdAndStatDateBetweenOrderByStatDateAsc(id, fromDate, toDate)
                .stream().map(DailyStatPoint::from).toList();

        return new TimelineResponse(
                downsampled.downsampled(),
                downsampled.bucketWidth(),
                downsampled.snapshots(),
                events,
                item.getIconUrl(),
                item.getItemGroup(),
                item.getRoleGroup(),
                backfill);
    }
}
