package com.lostark.tracker.market.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 거래소 검색 기능(아바타·모험의 서 실시간 조회)에 필요한 형태로 받은 {@code POST /markets/items} 응답의 한 행.
 * 수집기가 쓰고 Grade/Icon을 의도적으로 무시하는 {@link com.lostark.tracker.lostark.dto.MarketItem}과는 별개다. 이
 * 기능은 그 값을 화면에 보여 주므로 매핑한다.
 *
 * <p>이 DTO는 양방향으로 쓰인다. PascalCase 업스트림 응답을 역직렬화하고, 프론트로도 직렬화한다. 그래서 필드 이름은
 * camelCase(프론트 zod 계약)이고, 들어올 때는 {@link JsonAlias}로 업스트림의 PascalCase를 받는다.
 * {@code @JsonProperty}를 쓰면 출력 이름까지 바뀌어 프론트에 PascalCase가 나간다(실서버 검증에서 잡은 실제 버그:
 * zod .parse가 {@code PageNo}를 거부했다).
 *
 * <p>{@code currentMinPrice}는 즉시구매 매물이 없을 때(입찰 전용) null이며 그대로 null로 둔다. 가격을 절대 지어내지
 * 않는다({@code GemPrice} NO_BUYOUT 선례). 프론트는 "즉시구매 매물 없음"으로 표시한다.
 *
 * <p>{@code tradeRemainCount}는 사고 나서 다시 거래할 수 있는 횟수다(0 = 거래 불가). 같은 아바타도 이 횟수마다 따로
 * 팔려서 한 목록에 같은 {@code id}가 여러 번 나온다. 아바타 상자처럼 횟수를 따지지 않는 품목은 null이다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MarketSearchItem(
        @JsonAlias("Id") long id,
        @JsonAlias("Name") String name,
        @JsonAlias("Grade") String grade,
        @JsonAlias("Icon") String iconUrl,
        @JsonAlias("CurrentMinPrice") Long currentMinPrice,
        @JsonAlias("RecentPrice") Long recentPrice,
        @JsonAlias("YDayAvgPrice") Double yDayAvgPrice,
        @JsonAlias("TradeRemainCount") Integer tradeRemainCount) {
}
