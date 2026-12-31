package com.lostark.tracker.common.role;

import org.springframework.core.env.Environment;

import java.util.Arrays;

/**
 * 이 프로세스가 맡는 역할({@code app.role}). 운영은 같은 이미지를 두 컨테이너로 띄운다. 수집이 서빙의 배포·장애에
 * 휩쓸리지 않게 하려는 것이다(docs/renewal/architecture-v2.md D1).
 *
 * <ul>
 *   <li>{@link #API}: 조회·관리자 요청만 처리한다. 예약 작업을 돌리지 않는다.</li>
 *   <li>{@link #WORKER}: 수집·백필·소식·이벤트 자동 등록·시드만 돌린다. 컨트롤러가 없다. 레이트리밋 예산을 두 배로 쓰지 않도록 항상
 *   1개만 띄운다.</li>
 *   <li>{@link #ALL}: 둘 다 한다. 로컬 개발과 테스트의 기본값이다.</li>
 * </ul>
 */
public enum AppRole {
    API, WORKER, ALL;

    static final String PROPERTY = "app.role";

    /** 값이 없으면 {@link #ALL}. 모르는 값이면 엉뚱한 역할로 조용히 뜨지 않도록 기동을 멈춘다. */
    static AppRole from(Environment environment) {
        String value = environment.getProperty(PROPERTY, ALL.name());
        return Arrays.stream(values())
                .filter(role -> role.name().equalsIgnoreCase(value.trim()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        PROPERTY + " 값은 api, worker, all 중 하나여야 합니다: '" + value + "'"));
    }

    boolean covers(AppRole required) {
        return this == ALL || this == required;
    }
}
