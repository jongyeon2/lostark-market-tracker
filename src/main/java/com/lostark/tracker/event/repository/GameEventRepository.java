package com.lostark.tracker.event.repository;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.domain.GameEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;

/**
 * {@code game_event} 조회. 기간 조회 메서드는 공용
 * {@link com.lostark.tracker.price.service.WindowQueryService}를 통해 타임라인 오버레이와 Phase 5의 이벤트 영향
 * 상관에 쓰인다.
 */
public interface GameEventRepository extends JpaRepository<GameEvent, Long> {

    /**
     * 단일 시각 {@code occurred_at}이 기간에 포함되는 이벤트: {@code from <= occurred_at <= to}(Spring Data
     * {@code Between}은 양 끝을 포함한다, D-05). 경계는 UTC 시각이며 시간대 변환은 하지 않는다.
     */
    List<GameEvent> findByOccurredAtBetween(OffsetDateTime from, OffsetDateTime to);

    /** 이 공지로 이미 등록한 이벤트가 있는지. */
    boolean existsBySourceUrl(String sourceUrl);

    /**
     * Phase 5 이벤트 영향의 유일한 일괄 조회(D-06, D-09)로, 종류로 필터링하고 페이지를 나눈다. {@code game_event}는
     * (품목별이 아니라) 전역이므로, 이벤트 영향은 이벤트마다 기간 쿼리를 날리지 않고 필요한 구간을 여기서 한 번만
     * 읽어 각 이벤트의 기준점을 메모리에서 구한다.
     *
     * <p>{@code findAllByOrderByOccurredAtDesc()}를 대체했다(2026-07-20). 그 메서드는 모든 이벤트를 반환했고
     * 엔드포인트도 모든 결과를 반환했다. 이벤트가 1만 건이면 응답이 3~4MB이고 클라이언트는 1만 행을 렌더링한다.
     * 상한 없는 메서드는 나란히 남겨 두지 않고 삭제했다. "전부 읽기" 경로가 살아 있으면 같은 실수를 다시 부른다.
     *
     * <p>종류 필터가 없는 호출자는 null이 아니라 모든 {@link EventType} 값을 넘기므로 null 분기 없이 쿼리 경로가
     * 하나다. {@code Page.getTotalElements()}로 필터 적용 후의 전체 건수를 함께 얻어 응답의 {@code totalCount}로
     * 알린다. 클라이언트가 "전체 N건 중 M건"을 정직하게 말하고 더 보기가 끝났는지 알려면 이 값이 필요하다.
     *
     * <p>{@code from}보다 먼저 일어난 이벤트는 뺀다. 비교할 이전 가격이 없는 이벤트를 거르는 데 쓴다.
     *
     * <p>{@code occurredAt} 정렬 방향은 {@link Pageable}에서 오므로 최신순과 오래된순이 이 메서드 하나를 공유한다.
     */
    Page<GameEvent> findByEventTypeInAndOccurredAtGreaterThanEqual(
            Collection<EventType> types, OffsetDateTime from, Pageable pageable);
}
