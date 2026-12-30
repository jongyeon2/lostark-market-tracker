package com.lostark.tracker.price.repository;

import java.time.Instant;

/**
 * PostgreSQL {@code date_trunc} 집계(D-07)가 만드는 다운샘플 버킷 하나의 Spring Data 인터페이스 프로젝션: 버킷 시작
 * 시각, 버킷의 평균 {@code min_price}, 가격이 있는 스냅샷 수. 프로퍼티 이름은
 * {@link PriceSnapshotRepository#aggregateByBucket}의 (따옴표로 감싼) 컬럼 별칭과 일치한다.
 *
 * <p>Hibernate가 네이티브 {@code timestamptz} 컬럼을 {@code Instant}로 반환하므로 {@code bucketStart}의 타입은
 * {@link Instant}이고, 서비스가 UTC 오프셋을 붙인다. {@code Instant}는 절대 시각이라 어느 시간대로 적어도 같은 순간이다.
 */
public interface PriceBucketView {

    Instant getBucketStart();

    double getAvgMinPrice();

    long getSampleCount();
}
