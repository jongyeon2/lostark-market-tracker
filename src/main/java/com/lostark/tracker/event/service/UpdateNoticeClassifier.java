package com.lostark.tracker.event.service;

import com.lostark.tracker.event.domain.EventType;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 주간 업데이트 공지의 본문을 보고 이벤트의 종류와 이름을 정한다. 공지는 새로 나온 것을 "○○ 추가"라는 한 줄 제목으로
 * 알리므로, 문장이 아니라 제목 줄만 본다. 2025년 7월 30일부터 2026년 12월 30일까지의 공지 75개를 보고 만든 규칙이다.
 *
 * <p>공지를 쓰는 방식이 바뀌면 틀릴 수 있다. 그래서 관리자 화면에서 고칠 수 있게 두고, 한 번 등록한 이벤트는 다시
 * 건드리지 않는다.
 *
 * <p>여러 규칙에 맞으면 위에 있는 것을 고른다. 대규모 업데이트에는 신규 클래스와 밸런스 내용이 함께 들어 있고, 신규
 * 클래스나 레이드가 밸런스 패치와 같은 날 나온 적도 있다.
 */
final class UpdateNoticeClassifier {

    /**
     * 본문이 이보다 길면 대규모 업데이트로 본다. 2부 업데이트(2026년 12월 23일)는 20만 자가 넘었고, 나머지 공지는 가장
     * 긴 것이 약 10만 자였다.
     */
    static final int MAJOR_UPDATE_LENGTH = 150_000;

    /**
     * 제목 줄은 "추가"나 "추가 안내"로 끝나거나 "추가 & ○○"로 이어진다. "추가 이후 ...을 수정하였습니다" 같은 문장은
     * 제목이 아니다.
     */
    private static final String END_OF_HEADING = "(?:(?: 안내)?]?$| & )";

    /** 예: {@code 신규 클래스 '차원술사' 추가} */
    private static final Pattern NEW_CLASS = Pattern.compile(
            "(?m)^\\[?신규 클래스 ['‘]([^'’\\n]{1,20})['’] 추가" + END_OF_HEADING);

    /**
     * 예: {@code 그림자 레이드 '죽음의 계율자, 벨가르딘' 추가}, {@code [카제로스 레이드 종막 익스트림 추가]}.
     *
     * <p>"추가" 바로 앞이 따옴표로 묶은 이름이거나 "익스트림"일 때만 맞다. 그래서 "레이드 ... 전조 퀘스트 추가"는 걸리지
     * 않는다. "그림자 레이드 '매칭 모드' 추가"처럼 모드가 생긴 것도 뺀다. "업그레이드"와 "블레이드"를 거르려고 "레이드"
     * 바로 앞에 다른 한글이 붙은 것도 뺀다. 2부 공지는 레이드와 어비스 던전을 묶어 "엔드 콘텐츠"라고 부르므로 함께
     * 본다.
     */
    private static final Pattern NEW_RAID = Pattern.compile(
            "(?m)^\\[?((?!.*모드).{0,60}(?<![가-힣])(?:레이드|어비스 던전|엔드 콘텐츠) .{0,60}(?:['’]|익스트림) 추가)"
                    + END_OF_HEADING);

    private static final Pattern BALANCE_PATCH = Pattern.compile("(?m)^\\[?클래스 밸런스 패치]?$");

    private UpdateNoticeClassifier() {
    }

    record Classified(EventType type, String title) {
    }

    /** @param body 공지 본문. 줄마다 줄바꿈으로 나뉘어 있어야 한다 */
    static Classified classify(String body) {
        if (body.length() >= MAJOR_UPDATE_LENGTH) {
            return new Classified(EventType.MAJOR_UPDATE, "대규모 업데이트");
        }
        Matcher newClass = NEW_CLASS.matcher(body);
        if (newClass.find()) {
            return new Classified(EventType.NEW_CLASS, newClass.group(1) + " 출시");
        }
        Matcher newRaid = NEW_RAID.matcher(body);
        if (newRaid.find()) {
            return new Classified(EventType.NEW_RAID, newRaid.group(1));
        }
        if (BALANCE_PATCH.matcher(body).find()) {
            return new Classified(EventType.BALANCE_PATCH, "밸런스 패치");
        }
        return new Classified(EventType.GENERAL_PATCH, "일반 패치");
    }
}
