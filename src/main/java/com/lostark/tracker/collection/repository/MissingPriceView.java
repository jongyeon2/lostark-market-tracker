package com.lostark.tracker.collection.repository;

import com.lostark.tracker.collection.domain.ItemOutcome;

import java.time.Instant;

/** 수집 한 번에서 시세를 받지 못한 품목. {@link CollectionItemResultRepository#findMissingPrices}가 만든다. */
public interface MissingPriceView {

    long getItemId();

    String getName();

    Integer getTradeRemainCount();

    ItemOutcome getReason();

    /** 마지막으로 시세를 받은 시각. 한 번도 없었으면 null. */
    Instant getLastPricedAt();
}
