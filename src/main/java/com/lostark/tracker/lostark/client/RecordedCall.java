package com.lostark.tracker.lostark.client;

/**
 * 응답 원본을 남길 호출임을 나타내는 표시. 클라이언트가 요청 속성 {@link #ATTRIBUTE}에 넣으면
 * {@link RawResponseInterceptor}가 그 호출만 기록한다. 이용자가 누른 실시간 검색에는 붙이지 않는다.
 *
 * @param endpoint        예: {@code POST /markets/items}
 * @param requestKey      무엇을 물었는지(검색은 "카테고리:품목명", 상세는 품목 Id). 인자가 없으면 null
 * @param collectionRunId 이 호출을 한 수집 실행. 시세 수집이 아니면 null
 */
public record RecordedCall(String endpoint, String requestKey, Long collectionRunId) {

    public static final String ATTRIBUTE = RecordedCall.class.getName();
}
