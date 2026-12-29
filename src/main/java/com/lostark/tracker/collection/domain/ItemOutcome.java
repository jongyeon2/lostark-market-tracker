package com.lostark.tracker.collection.domain;

/** 수집 한 번에서 품목 하나가 어떻게 끝났는지. {@code collection_item_result.outcome}에 이름 그대로 저장한다. */
public enum ItemOutcome {

    SUCCESS,

    /** 거래 조건이 지정된 품목에 지금 매물이 없음. 실패가 아닌 정상 답이다. */
    NO_LISTING,

    /** 응답은 왔지만 찾는 품목이 없음. */
    NOT_FOUND,

    /** 쓸 토큰이 없었거나 429를 받음. 429 뒤에는 모든 호출을 멈추므로 나머지 품목도 같은 결과가 된다. */
    RATE_LIMITED,

    /** 5xx나 I/O 오류가 재시도 상한까지 이어짐. */
    TRANSIENT,

    /** 401/403. 이 뒤의 품목은 호출하지 않고 같은 결과로 남긴다. */
    AUTH,

    /** 그 밖의 4xx. */
    CLIENT_ERROR,

    /**
     * 제한 시간 안에 끝나지 않음. 서버가 느린 경우뿐 아니라 앞선 호출에 밀려 호출하지 못한 경우도 여기에 든다. 어느
     * 쪽인지는 같은 실행의 {@code api_raw_response}로 구분한다.
     */
    TIMEOUT,

    /** 위에 속하지 않는 예외(응답 해석 실패 등). */
    ERROR
}
