package com.lostark.tracker.price.repository;

import com.lostark.tracker.price.domain.ItemDailyStat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 백필 일별 평균 계층의 저장 계약(Phase 17.4, plan 01). 멱등 {@link #upsertDailyStat}은 17.4-02(YDayAvgPrice
 * 저장)와 17.4-03(상세 Stats 백필)이 쓰고, 기간 조회는 17.4-04(타임라인 조회 병합)가 읽는다.
 */
public interface ItemDailyStatRepository extends JpaRepository<ItemDailyStat, Long> {

    /**
     * 멱등 일별 평균 upsert(D-03): (품목, 날짜, 소스)마다 한 행을 삽입하고, 충돌하면
     * {@code avg_price}/{@code updated_at}을 그 자리에서 갱신한다. 그래서 서버 재시작이나 하루 한 번 재실행이
     * 중복을 추가하지 않는다. {@code uq_item_daily_stats} 유니크 키에 대한 PostgreSQL {@code ON CONFLICT}를 쓴다.
     * {@code source}는 {@link com.lostark.tracker.price.domain.DailyStatSource} enum 이름으로 바인딩한다. 모든 값을
     * 파라미터로 바인딩하므로(문자열 조립 없음) 인젝션 여지가 없다.
     *
     * <p>{@code @Transactional}이 있어 네이티브 수정 쿼리가 스스로 완결된다. 호출자(백필 서비스/러너, 직접 호출하는
     * IT)가 트랜잭션을 열어 두었든 아니든 쓰기가 커밋된다. {@code clearAutomatically}가 영속성 컨텍스트를 비우므로
     * 이후 조회는 커밋된 값을 본다.
     *
     * <p>{@code tradeCount}(일별 거래량, V12)는 모르면 null이다. 이미 저장된 거래량을 null이 지우지 않도록
     * {@code COALESCE}로 갱신한다.
     */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO item_daily_stats (tracked_item_id, stat_date, avg_price, trade_count, source, created_at, updated_at)
            VALUES (:trackedItemId, :statDate, :avgPrice, :tradeCount, :source, now(), now())
            ON CONFLICT (tracked_item_id, stat_date, source)
            DO UPDATE SET avg_price = EXCLUDED.avg_price,
                          trade_count = COALESCE(EXCLUDED.trade_count, item_daily_stats.trade_count),
                          updated_at = now()
            """)
    int upsertDailyStat(@Param("trackedItemId") long trackedItemId,
                        @Param("statDate") LocalDate statDate,
                        @Param("avgPrice") BigDecimal avgPrice,
                        @Param("tradeCount") Long tradeCount,
                        @Param("source") String source);

    /** 거래량을 모르는 출처(YDAY_AVG)용. */
    default int upsertDailyStat(long trackedItemId, LocalDate statDate, BigDecimal avgPrice, String source) {
        return upsertDailyStat(trackedItemId, statDate, avgPrice, null, source);
    }

    /**
     * 타임라인 조회 병합(17.4-04)용 읽기 전용 기간 조회: {@code from <= stat_date <= to}(양 끝을 포함하는
     * {@code Between})인 품목의 일별 평균을, 차트에서 바로 쓰도록 {@code stat_date} 오름차순으로 반환한다. 모든
     * 소스의 행을 반환하며, 필요하면 호출자가 {@link com.lostark.tracker.price.domain.DailyStatSource}로 나눈다.
     */
    List<ItemDailyStat> findByTrackedItemIdAndStatDateBetweenOrderByStatDateAsc(
            Long trackedItemId, LocalDate from, LocalDate to);
}
