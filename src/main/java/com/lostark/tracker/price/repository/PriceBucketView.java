package com.lostark.tracker.price.repository;

import java.time.Instant;

/**
 * PostgreSQL {@code date_trunc} 집계(D-07)가 만드는 다운샘플 버킷 하나의 Spring Data 인터페이스 프로젝션: 버킷 시작
 * 시각, 버킷의 평균 {@code min_price}, 포함된 원본 스냅샷 수. 프로퍼티 이름은
 * {@link PriceSnapshotRepository#aggregateByBucket}의 (따옴표로 감싼) 컬럼 별칭과 일치한다.
 *
 * <p>Hibernate가 네이티브 {@code timestamptz} 컬럼을 {@code Instant}로 반환하므로 {@code bucketStart}의 타입은
 * {@link Instant}이고, 서비스가 UTC 오프셋을 다시 붙인다. 바인딩하는 두 시각이 모두 UTC라 정확하다(9시간 오차 방지,
 * D-11).
 */
public interface PriceBucketView {

    Instant getBucketStart();

    double getAvgMinPrice();

    long getSampleCount();
}
