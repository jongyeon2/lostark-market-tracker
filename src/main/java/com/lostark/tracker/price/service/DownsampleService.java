package com.lostark.tracker.price.service;

import com.lostark.tracker.price.domain.PriceSnapshot;
import com.lostark.tracker.price.dto.PricePoint;
import com.lostark.tracker.price.repository.PriceBucketView;
import com.lostark.tracker.price.repository.PriceSnapshotRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 타임라인의 서버 측 다운샘플링(7A / D-07/08/09). 클라이언트는 파라미터를 넘기지 않는다. 기간 안의 원본 스냅샷 수가
 * {@link #TARGET_MAX_POINTS}(약 500)를 넘으면 PostgreSQL {@code date_trunc}로 {@code avg(min_price)} 버킷에
 * 집계하고, 그 이하면 원본 점을 그대로 반환한다.
 *
 * <p>버킷 폭은 동적이다(D-09). 시간 버킷 수가 목표 이내이면 {@code "hour"}, 더 긴 범위면 {@code "day"}를 써서 버킷
 * 수를 목표 근처나 그 아래로 유지한다. {@code unit}은 서버가 고르는 화이트리스트 값이며 클라이언트 입력이 아니다.
 */
@Service
public class DownsampleService {

    /** 서버가 집계하기 전까지 허용하는 반환 점 수의 기준(D-09 N≈500). */
    static final int TARGET_MAX_POINTS = 500;

    /** 선택된 스냅샷 점과 응답에 넣을 다운샘플 메타데이터(D-08). */
    public record DownsampleResult(boolean downsampled, String bucketWidth, List<PricePoint> snapshots) {
    }

    private final PriceSnapshotRepository priceSnapshotRepository;

    public DownsampleService(PriceSnapshotRepository priceSnapshotRepository) {
        this.priceSnapshotRepository = priceSnapshotRepository;
    }

    /**
     * 품목의 기간을 원본으로 줄지 버킷으로 줄지 정한다. {@code rawSnapshots}는 ({@link WindowQueryService}가) 이미
     * 조회한 기간이므로, 흔한 짧은 범위에서는 추가 쿼리가 없다.
     */
    public DownsampleResult downsample(long itemId, OffsetDateTime from, OffsetDateTime to,
                                       List<PriceSnapshot> rawSnapshots) {
        if (rawSnapshots.size() <= TARGET_MAX_POINTS) {
            List<PricePoint> raw = rawSnapshots.stream()
                    .filter(s -> s.getMinPrice() != null) // 가격 선에 그릴 값이 없다. 버킷 집계도 똑같이 뺀다
                    .map(s -> new PricePoint(s.getCollectedAt(), s.getMinPrice(), null))
                    .toList();
            return new DownsampleResult(false, null, raw);
        }

        String unit = chooseBucketUnit(from, to);
        List<PricePoint> buckets = priceSnapshotRepository
                .aggregateByBucket(itemId, unit, from, to).stream()
                .map(DownsampleService::toPoint)
                .toList();
        return new DownsampleResult(true, unit, buckets);
    }

    /**
     * 기간(시간 단위)이 목표 점 수 이내이면 시간 버킷, 아니면 일 버킷. 목표가 약 500이면 약 21일을 넘을 때 "day"로
     * 바뀌므로 30일 범위는 일 단위(한국 날짜)로 묶인다.
     */
    private String chooseBucketUnit(OffsetDateTime from, OffsetDateTime to) {
        long spanHours = Duration.between(from, to).toHours();
        return spanHours <= TARGET_MAX_POINTS ? "hour" : "day";
    }

    private static PricePoint toPoint(PriceBucketView bucket) {
        // Instant는 절대 시각이라 UTC로 적어도 같은 순간이다. 하루 버킷은 한국 자정(전날 15:00 UTC)에 시작한다.
        return new PricePoint(bucket.getBucketStart().atOffset(ZoneOffset.UTC),
                Math.round(bucket.getAvgMinPrice()),
                (int) bucket.getSampleCount());
    }
}
