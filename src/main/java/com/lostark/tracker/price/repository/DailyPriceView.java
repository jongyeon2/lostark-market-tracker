package com.lostark.tracker.price.repository;

import java.time.Instant;

/**
 * 품목의 가격을 24시간 간격으로 하나씩 고른 값. {@code daysAgo}가 0이면 가장 최근 가격이고, 1이면 그보다 24시간 전
 * 가격이다. {@link PriceSnapshotRepository#findDailyPricesOfActiveItems}가 만든다.
 */
public interface DailyPriceView {

    long getItemId();

    int getDaysAgo();

    long getMinPrice();

    Instant getCollectedAt();
}
