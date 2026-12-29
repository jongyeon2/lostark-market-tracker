package com.lostark.tracker.event.service;

import com.lostark.tracker.common.web.error.ResourceNotFoundException;
import com.lostark.tracker.event.domain.GameEvent;
import com.lostark.tracker.event.dto.GameEventRequest;
import com.lostark.tracker.event.repository.GameEventRepository;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * 게임 이벤트 관리자 쓰기/읽기 서비스(ADMIN-01). {@code create}/{@code replace}는 엔티티를 통해 저장하므로
 * {@code created_at}/{@code updated_at}은 {@code @PrePersist}/{@code @PreUpdate}가 찍고(D-07) 여기서는 절대
 * 대입하지 않는다. {@code replace}는 {@code occurred_at} 변경까지 허용하는 전체 교체다(D-06).
 * {@code replace}/{@code delete}에서 id가 없으면 {@link ResourceNotFoundException} -> 404 (D-09). {@code list}는
 * 최근 발생순으로 정렬한다(CONTEXT에서 재량으로 결정).
 */
@Service
public class AdminEventService {

    private final GameEventRepository gameEventRepository;

    public AdminEventService(GameEventRepository gameEventRepository) {
        this.gameEventRepository = gameEventRepository;
    }

    public GameEvent create(GameEventRequest request) {
        return gameEventRepository.save(new GameEvent(
                request.eventType(), request.title(), request.occurredAt(), request.description()));
    }

    public List<GameEvent> list() {
        return gameEventRepository.findAll().stream()
                .sorted(Comparator.comparing(GameEvent::getOccurredAt).reversed())
                .toList();
    }

    public GameEvent replace(long id, GameEventRequest request) {
        GameEvent event = gameEventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event " + id + " not found"));
        event.replace(request.eventType(), request.title(), request.occurredAt(), request.description());
        return gameEventRepository.save(event);
    }

    public void delete(long id) {
        if (!gameEventRepository.existsById(id)) {
            throw new ResourceNotFoundException("Event " + id + " not found");
        }
        gameEventRepository.deleteById(id);
    }
}