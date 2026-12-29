package com.lostark.tracker.common.web.error;

/**
 * 관리자 쓰기 요청의 대상 리소스(게임 이벤트 또는 추적 품목)가 없을 때 던진다. 관리자 계층의 일반화된 404이며,
 * {@link ApiExceptionHandler}가 공통 {@code {timestamp,status,error,message}} 계약으로 변환한다(D-09). 읽기 경로의
 * "no price yet" 404인 {@link ItemNotFoundException}과 분리해 두어, 읽기 계약을 건드리지 않고 관리자 메시지를
 * 자연스럽게 쓸 수 있다("Event 7 not found" / "Item 7 not found"). 메시지에는 리소스 id만 담고 내부 상태나 비밀값은
 * 절대 담지 않는다.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
