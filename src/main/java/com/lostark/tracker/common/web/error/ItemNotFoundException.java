package com.lostark.tracker.common.web.error;

/**
 * 읽기 요청의 대상 품목이 없거나 아직 가격 스냅샷이 없을 때("no price yet") 던진다. 두 경우 모두
 * {@link ApiExceptionHandler}를 거쳐 404가 된다(D-10 오류 계약의 404 쪽). 메시지에는 itemId만 담고 내부 상태나
 * 비밀값은 절대 담지 않는다(T-0301-04).
 */
public class ItemNotFoundException extends RuntimeException {

    public ItemNotFoundException(long itemId) {
        super("No price found for item " + itemId);
    }
}
