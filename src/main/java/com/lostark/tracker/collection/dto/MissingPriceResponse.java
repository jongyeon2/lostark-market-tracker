package com.lostark.tracker.collection.dto;

import com.lostark.tracker.collection.domain.ItemOutcome;
import com.lostark.tracker.collection.repository.MissingPriceView;

import java.time.Instant;

/**
 * 시세가 안 들어오는 품목.
 *
 * @param tradeRemainCount 거래 조건(0 = 구매 후 거래 불가, n = n회 거래 가능). 조건이 없는 품목은 null.
 * @param reason           {@code NO_LISTING}이면 매물이 없을 뿐이고, 나머지는 오류다.
 * @param lastPricedAt     마지막으로 시세를 받은 시각. 한 번도 없었으면 null.
 */
public record MissingPriceResponse(
        long itemId, String name, Integer tradeRemainCount, ItemOutcome reason, Instant lastPricedAt) {

    public static MissingPriceResponse from(MissingPriceView view) {
        return new MissingPriceResponse(
                view.getItemId(), view.getName(), view.getTradeRemainCount(), view.getReason(), view.getLastPricedAt());
    }
}
