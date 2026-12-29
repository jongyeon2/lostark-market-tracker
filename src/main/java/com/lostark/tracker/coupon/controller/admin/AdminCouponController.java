package com.lostark.tracker.coupon.controller.admin;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.coupon.dto.CouponRequest;
import com.lostark.tracker.coupon.dto.CouponResponse;
import com.lostark.tracker.coupon.service.AdminCouponService;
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
 * 공유 비밀값 게이트 뒤의 쿠폰 관리자 CRUD(COUPON-01): POST는 201 + 생성된 리소스, GET은 200(expires_at 오름차순,
 * 만료 포함), PUT은 200 전체 교체, DELETE는 204 빈 본문. 엔티티가 아니라 {@link CouponRequest}를 바인딩해
 * id·타임스탬프의 mass-assignment를 막는다. X-Admin-Secret 게이트는 SecurityConfig가 이미 적용하고
 * 있어({@code /api/admin/**} 인증 필요) SecurityConfig는 바꾸지 않았다. 요청 본문이나 헤더는 절대 로그에 남기지
 * 않는다.
 */
@RestController
@RunsOn(AppRole.API)
@RequestMapping("/api/admin/coupons")
public class AdminCouponController {

    private final AdminCouponService adminCouponService;

    public AdminCouponController(AdminCouponService adminCouponService) {
        this.adminCouponService = adminCouponService;
    }

    @PostMapping
    public ResponseEntity<CouponResponse> create(@Valid @RequestBody CouponRequest request) {
        CouponResponse body = CouponResponse.from(adminCouponService.create(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @GetMapping
    public List<CouponResponse> list() {
        return adminCouponService.list().stream().map(CouponResponse::from).toList();
    }

    @PutMapping("/{id}")
    public CouponResponse replace(@PathVariable long id, @Valid @RequestBody CouponRequest request) {
        return CouponResponse.from(adminCouponService.replace(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        adminCouponService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
