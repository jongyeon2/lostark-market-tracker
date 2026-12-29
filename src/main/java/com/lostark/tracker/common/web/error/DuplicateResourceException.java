package com.lostark.tracker.common.web.error;

/**
 * 관리자 생성 요청이 고유 리소스를 중복시킬 때 던진다. 구체적으로는 이미 존재하고 활성 상태인
 * {@code external_item_id}에 대한 {@code POST /api/admin/items}이다(D-05). {@link ApiExceptionHandler}가 공통
 * {@code {timestamp,status,error,message}} 계약의 409 Conflict로 변환한다. 메시지에는 문제가 된 식별자만 담고 내부
 * 상태나 비밀값은 절대 담지 않는다.
 */
public class DuplicateResourceException extends RuntimeException {

    public DuplicateResourceException(String message) {
        super(message);
    }
}