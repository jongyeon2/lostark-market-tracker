package com.lostark.tracker.item.controller.admin;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.item.dto.TrackedItemRequest;
import com.lostark.tracker.item.dto.TrackedItemResponse;
import com.lostark.tracker.item.service.AdminItemService.UpsertResult;
import com.lostark.tracker.item.service.AdminItemService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * (04-02의) 공유 비밀값 게이트 뒤의 워치리스트 품목 관리자 쓰기 API(ADMIN-02, D-04): POST는 생성(201) 또는 소프트
 * 삭제된 품목 재활성화(200), 활성 중복이면 409. DELETE는 소프트 삭제(204). 엔티티가 아니라
 * {@link TrackedItemRequest}를 재사용해 id/active가 mass-assign되지 않는다. 공개 POST /api/items는 제거했고 공개
 * API는 읽기 전용 GET이다.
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

    @PostMapping
    public ResponseEntity<TrackedItemResponse> create(@Valid @RequestBody TrackedItemRequest request) {
        UpsertResult result = adminItemService.create(request);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(TrackedItemResponse.from(result.item()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        adminItemService.delete(id);
        return ResponseEntity.noContent().build();
    }
}