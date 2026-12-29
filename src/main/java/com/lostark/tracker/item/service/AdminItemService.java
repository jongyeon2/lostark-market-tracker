package com.lostark.tracker.item.service;

import com.lostark.tracker.common.web.error.DuplicateResourceException;
import com.lostark.tracker.common.web.error.ResourceNotFoundException;
import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.dto.TrackedItemRequest;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * 워치리스트 품목 관리자 쓰기 서비스(ADMIN-02). {@code create}는 {@code findByExternalItemId} 결과로 갈린다(D-05):
 * 활성 중복 -> 409, 소프트 삭제됨 -> 재활성화(200), 없음 -> 새로 삽입(201). {@code delete}는 소프트
 * 삭제({@code active=false}, D-03)로 멱등이며 행과 {@code price_snapshot} 이력을 보존한다(FK에 ON DELETE CASCADE
 * 없음). id가 없으면 {@link ResourceNotFoundException} -> 404 (D-09).
 */
@Service
public class AdminItemService {

    private final TrackedItemRepository trackedItemRepository;

    public AdminItemService(TrackedItemRepository trackedItemRepository) {
        this.trackedItemRepository = trackedItemRepository;
    }

    /** 품목 생성 결과: 저장된 품목과, 새로 삽입(201)인지 재활성화(200)인지. */
    public record UpsertResult(TrackedItem item, boolean created) {
    }

    /**
     * 관리자 콘솔 워치리스트의 읽기 전용 기준 목록(ADMINUI-04, D-13): 활성 품목만 주는 공개용
     * {@code findByActiveTrue}(D-12)와 달리, 활성과 소프트 삭제(비활성)를 포함한 모든 추적 품목을 반환한다. 활성
     * 품목 먼저, 그다음 {@code displayName} 오름차순의 정해진 순서로 반환해, 새로고침할 때마다 JPA의 우연한 삽입
     * 순서가 아니라 안정된 목록이 보이게 한다. 상속받은 {@code findAll()}과 메모리 정렬을 재사용하므로 쓰기도 새
     * 쿼리도 없고, 캐시·수집·이벤트 영향도 건드리지 않는다(Core Value 보호, D-14).
     */
    public List<TrackedItem> listAll() {
        return trackedItemRepository.findAll().stream()
                .sorted(Comparator.comparing(TrackedItem::isActive).reversed()
                        .thenComparing(TrackedItem::getDisplayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public UpsertResult create(TrackedItemRequest request) {
        // 식별 = (Id, 거래 조건)(V11): 주문서 거래 조건 하나를 재활성화해도 다른 조건 행이나 새 일반 행이 생기지 않게.
        return trackedItemRepository.findByExternalItemIdAndTradeRemainCount(
                        request.externalItemId(), request.tradeRemainCount())
                .map(existing -> {
                    if (existing.isActive()) {
                        throw new DuplicateResourceException(
                                "Item with externalItemId " + request.externalItemId() + " already exists");
                    }
                    // 소프트 삭제됨 -> 재활성화하고 사람이 보는 필드를 갱신한다(D-05).
                    existing.setActive(true);
                    existing.setDisplayName(request.displayName());
                    existing.setCategory(request.category());
                    return new UpsertResult(trackedItemRepository.save(existing), false);
                })
                .orElseGet(() -> {
                    // 같은 Id에 일반 행과 거래 조건 행이 섞이면 수집기가 한 검색으로 묶어 일반 행에 임의 조건의 가격을
                    // 넣는다 — 그래서 반대 종류의 행이 이미 있으면 거부한다(V11).
                    boolean conflict = request.tradeRemainCount() == null
                            ? trackedItemRepository.existsByExternalItemIdAndTradeRemainCountIsNotNull(request.externalItemId())
                            : trackedItemRepository.existsByExternalItemIdAndTradeRemainCountIsNull(request.externalItemId());
                    if (conflict) {
                        throw new DuplicateResourceException("Item with externalItemId " + request.externalItemId()
                                + " is already tracked " + (request.tradeRemainCount() == null
                                ? "per trade condition" : "without a trade condition"));
                    }
                    TrackedItem saved = trackedItemRepository.save(new TrackedItem(
                            request.externalItemId(), request.displayName(), request.category(),
                            null, null, null, request.tradeRemainCount()));
                    return new UpsertResult(saved, true);
                });
    }

    public void delete(long id) {
        TrackedItem item = trackedItemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Item " + id + " not found"));
        if (item.isActive()) {
            // 소프트 삭제: 행과 모든 price_snapshot 이력은 남기고 findByActiveTrue와 GET /api/items에서만 뺀다.
            // 멱등이라 이미 비활성인 품목에는 아무 일도 하지 않는다(D-03).
            item.setActive(false);
            trackedItemRepository.save(item);
        }
    }
}