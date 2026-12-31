package com.lostark.tracker.event.service;

import com.lostark.tracker.event.domain.EventType;
import com.lostark.tracker.event.service.UpdateNoticeClassifier.Classified;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 공지에 나온 제목 줄로 종류와 이름을 정하는 규칙을 확인한다. */
class UpdateNoticeClassifierTest {

    private static final Classified GENERAL_PATCH = new Classified(EventType.GENERAL_PATCH, "일반 패치");

    /** 제목 줄 앞뒤에 다른 줄을 붙여 공지 본문처럼 만든다. */
    private static Classified classifyHeading(String heading) {
        return UpdateNoticeClassifier.classify("안내해 드립니다.\n" + heading + "\n개선 및 오류 수정 사항");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "그림자 레이드 '죽음의 계율자, 벨가르딘' 추가",
            "카제로스 레이드 3막 & 종막 익스트림 추가",
            "'카제로스 레이드 2막 익스트림' 추가",
            "신규 어비스 던전 '지평의 성당' 추가"})
    void newRaidTakesItsTitleFromTheHeading(String heading) {
        assertThat(classifyHeading(heading)).isEqualTo(new Classified(EventType.NEW_RAID, heading));
    }

    @Test
    void headingInBracketsLosesOnlyItsBrackets() {
        assertThat(classifyHeading("[카제로스 레이드 종막 익스트림 추가]"))
                .isEqualTo(new Classified(EventType.NEW_RAID, "카제로스 레이드 종막 익스트림 추가"));
    }

    /** 12월 23일 공지의 "신규 클래스 '트레이서' 추가 & 트레이서 성장 이벤트 안내"처럼 뒤에 말이 더 붙는 제목. */
    @ParameterizedTest
    @ValueSource(strings = {"엔드 콘텐츠 '예시' 추가 안내", "엔드 콘텐츠 '예시' 추가 & 예시 정복전 이벤트 안내"})
    void headingMayContinueAfterTheAddedThing(String heading) {
        assertThat(classifyHeading(heading)).isEqualTo(new Classified(EventType.NEW_RAID, "엔드 콘텐츠 '예시' 추가"));
    }

    @Test
    void sentenceAboutAddedClassIsNotHeading() {
        assertThat(classifyHeading("신규 클래스 '트레이서' 추가 이후 스킬이 사라지는 현상을 수정하였습니다."))
                .isEqualTo(GENERAL_PATCH);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[그림자 레이드 '죽음의 계율자, 벨가르딘' 전조 퀘스트 추가]",
            "그림자 레이드 '죽음의 계율자, 벨가르딘' 매칭 모드 추가",
            "그림자 레이드 '매칭 모드' 추가",
            "[카제로스 레이드 3막 & 종막 익스트림 종료 안내]",
            "엔드 콘텐츠 세부 구성 변경 및 입장 조건 추가 안내",
            "그림자 레이드 '죽음의 계율자, 벨가르딘'이 추가되었습니다.",
            "[엔드 콘텐츠]",
            // 아래 둘은 "레이드"가 다른 말의 일부인 경우로, 지어낸 예다.
            "[블레이드 '스킬' 추가]",
            "장비 업그레이드 '재료' 추가"})
    void headingsThatOnlyMentionRaidAreGeneralPatch(String heading) {
        assertThat(classifyHeading(heading)).isEqualTo(GENERAL_PATCH);
    }

    @Test
    void balancePatchNeedsItsOwnHeading() {
        assertThat(classifyHeading("클래스 밸런스 패치"))
                .isEqualTo(new Classified(EventType.BALANCE_PATCH, "밸런스 패치"));
        assertThat(classifyHeading("클래스 밸런스 패치는 다음 주에 진행됩니다.")).isEqualTo(GENERAL_PATCH);
    }

    @Test
    void newClassComesBeforeBalancePatchOnTheSameDay() {
        assertThat(classifyHeading("클래스 밸런스 패치\n신규 클래스 '가디언나이트' 추가"))
                .isEqualTo(new Classified(EventType.NEW_CLASS, "가디언나이트 출시"));
    }

    @Test
    void veryLongNoticeIsMajorUpdateEvenIfItAlsoAddsClass() {
        String body = "신규 클래스 '트레이서' 추가\n" + "가".repeat(UpdateNoticeClassifier.MAJOR_UPDATE_LENGTH);

        assertThat(UpdateNoticeClassifier.classify(body))
                .isEqualTo(new Classified(EventType.MAJOR_UPDATE, "대규모 업데이트"));
    }

    @Test
    void emptyBodyIsGeneralPatch() {
        assertThat(UpdateNoticeClassifier.classify("")).isEqualTo(GENERAL_PATCH);
    }
}
