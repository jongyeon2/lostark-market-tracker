package com.lostark.tracker.item.service;

import com.lostark.tracker.item.domain.TrackedItem;
import com.lostark.tracker.item.repository.TrackedItemRepository;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/** 관리자 화면의 품목 목록. 품목은 명단 파일로만 바꾸므로({@link CatalogReconciler}) 읽기만 한다. */
@Service
public class AdminItemService {

    private final TrackedItemRepository trackedItemRepository;

    public AdminItemService(TrackedItemRepository trackedItemRepository) {
        this.trackedItemRepository = trackedItemRepository;
    }

    /** 수집이 멈춘 품목까지 모두, 활성 품목 먼저 이름순으로. (공개 목록은 활성 품목만 준다) */
    public List<TrackedItem> listAll() {
        return trackedItemRepository.findAll().stream()
                .sorted(Comparator.comparing(TrackedItem::isActive).reversed()
                        .thenComparing(TrackedItem::getDisplayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
