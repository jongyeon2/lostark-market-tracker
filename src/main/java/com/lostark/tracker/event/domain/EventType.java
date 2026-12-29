package com.lostark.tracker.event.domain;

/** 가격 변동과 상관을 볼 수 있는 게임 이벤트의 종류. 문자열로 저장한다({@link GameEvent#getEventType()} 참고). */
public enum EventType {
    LOA_ON,
    MAJOR_UPDATE,
    SEASON_END,
    BALANCE_PATCH,
    // v1.5(EVT-01) additive — 순수 추가. event_type VARCHAR(40)은 CHECK 제약이 없어 마이그레이션 불필요.
    NEW_CLASS,
    NEW_RAID,
    GENERAL_PATCH
}
