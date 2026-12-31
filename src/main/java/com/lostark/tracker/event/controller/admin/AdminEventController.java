package com.lostark.tracker.event.controller.admin;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.event.dto.AutoRegistrationResponse;
import com.lostark.tracker.event.dto.GameEventRequest;
import com.lostark.tracker.event.dto.GameEventResponse;
import com.lostark.tracker.event.service.AdminEventService;
import com.lostark.tracker.event.service.NoticeCheckTime;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * (04-02의) 공유 비밀값 게이트 뒤의 게임 이벤트 관리자 CRUD(ADMIN-01): POST는 201 + 생성된 리소스, GET은
 * 200(occurred_at 내림차순), PUT은 200 전체 교체, DELETE는 204 빈 본문(D-06, D-08). 엔티티가 아니라
 * {@link GameEventRequest}를 바인딩해 id·타임스탬프의 mass-assignment를 막는다(D-09, D-10). 요청 본문이나 헤더는
 * 절대 로그에 남기지 않는다.
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/admin/events")
public class AdminEventController {

    private final AdminEventService adminEventService;
    private final NoticeCheckTime noticeCheckTime;

    public AdminEventController(AdminEventService adminEventService, NoticeCheckTime noticeCheckTime) {
        this.adminEventService = adminEventService;
        this.noticeCheckTime = noticeCheckTime;
    }

    @PostMapping
    public ResponseEntity<GameEventResponse> create(@Valid @RequestBody GameEventRequest request) {
        GameEventResponse body = GameEventResponse.from(adminEventService.create(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @GetMapping
    public List<GameEventResponse> list() {
        return adminEventService.list().stream().map(GameEventResponse::from).toList();
    }

    /** 이벤트 자동 등록이 살아 있는지. */
    @GetMapping("/auto-registration")
    public AutoRegistrationResponse autoRegistration() {
        return new AutoRegistrationResponse(noticeCheckTime.find().orElse(null));
    }

    @PutMapping("/{id}")
    public GameEventResponse replace(@PathVariable long id, @Valid @RequestBody GameEventRequest request) {
        return GameEventResponse.from(adminEventService.replace(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        adminEventService.delete(id);
        return ResponseEntity.noContent().build();
    }
}