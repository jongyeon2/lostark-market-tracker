package com.lostark.tracker.item.controller.admin;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.item.dto.TrackedItemResponse;
import com.lostark.tracker.item.service.AdminItemService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 관리자 화면의 품목 목록(읽기 전용). 등록·수정·중단은 API로 하지 않고 명단 파일({@code catalog/watchlist.yml})을
 * 고쳐서 한다(architecture-v2.md D4).
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/admin/items")
public class AdminItemController {

    private final AdminItemService adminItemService;

    public AdminItemController(AdminItemService adminItemService) {
        this.adminItemService = adminItemService;
    }

    @GetMapping
    public List<TrackedItemResponse> list() {
        return adminItemService.listAll().stream().map(TrackedItemResponse::from).toList();
    }
}
