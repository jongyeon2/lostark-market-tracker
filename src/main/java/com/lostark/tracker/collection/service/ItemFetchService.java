package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.config.CollectionConfig;
import com.lostark.tracker.collection.domain.ItemOutcome;
import com.lostark.tracker.lostark.client.LostarkApiClient;
import com.lostark.tracker.lostark.client.RetryPolicy;
import com.lostark.tracker.lostark.dto.MarketItem;
import com.lostark.tracker.lostark.dto.MarketItemsResponse;
import com.lostark.tracker.lostark.error.AuthApiException;
import com.lostark.tracker.lostark.error.NonRetryableApiException;
import com.lostark.tracker.lostark.error.RateLimitedApiException;
import com.lostark.tracker.lostark.error.TransientApiException;
import com.lostark.tracker.lostark.ratelimit.RedisTokenBucket;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 거래소 검색 하나를 공유하는 워치리스트 품목들의 현재가를 전용 수집 executor에서 조회한다(D-06). 검색마다
 * 레이트리밋 토큰을 하나 얻고, 유한 재시도 {@link RetryPolicy}를 거쳐 거래소 목록 API를 호출한 뒤(429 Retry-After와
 * 5xx/타임아웃을 상한까지 재시도, D-09/D-10), {@code Id == externalItemId}(D-05)와, 거래 조건이 있으면 그
 * 조건(V11)까지 맞춰 품목을 찾는다. 저장하지 않고 DTO {@link ItemFetchResult}를 반환한다(성공 결과는 join 이후
 * 수집기가 저장한다).
 *
 * <p>치명적 인증 오류(401/403)는 재시도하지 않는다. 공유 플래그 {@code fatalAuth}를 세워 틱이 새 호출을 멈추고
 * 실행을 AUTH_ERROR로 표시하게 한다(D-08). 결과에는 {@link ItemOutcome}만 담고 API 키는 절대 담지 않는다.
 */
@Service
public class ItemFetchService {

    private final RedisTokenBucket rateLimiter;
    private final LostarkApiClient apiClient;
    private final RetryPolicy retryPolicy;

    public ItemFetchService(RedisTokenBucket rateLimiter, LostarkApiClient apiClient, RetryPolicy retryPolicy) {
        this.rateLimiter = rateLimiter;
        this.apiClient = apiClient;
        this.retryPolicy = retryPolicy;
    }

    /**
     * 같은 검색(카테고리 + 품목명)을 공유하는 추적 품목들을 <b>API 호출 한 번</b>으로 수집한다. 2부 주문서는 같은
     * Id·같은 이름의 품목이 거래 조건(TradeRemainCount)별로 3개씩이라, 품목마다 따로 부르면 한 틱의 호출이 41 → 88로
     * 늘어 공유 버킷(90/분)을 거의 다 쓴다. 묶으면 57회. 일반 품목은 그룹 크기가 1이라 기존과 같다.
     *
     * <p>매칭: {@code Id == externalItemId}(D-05) 그리고 품목에 거래 조건이 있으면 {@code TradeRemainCount}도 같아야
     * 한다. 거래 조건이 없는 품목(null)은 기존처럼 Id가 같은 첫 행을 쓴다.
     *
     * <p>매물 없음: 거래 조건이 지정된 품목은 그 조건의 매물이 없으면 검색 결과에 행 자체가 안 나온다(1등급 주문서는
     * 흔하다 — part2-domain.md §6.3). 이건 수집 실패가 아니라 "지금 매물이 없다"는 정상 답이므로
     * {@link ItemOutcome#NO_LISTING}으로 돌려주고 실패로 세지 않는다. 일반 품목이 안 보이면 기존처럼 NOT_FOUND.
     *
     * <p>호출 단위의 실패(인증·레이트리밋·일시 오류·4xx)는 그룹의 모든 품목에 같은 실패로 적용된다.
     */
    @Async(CollectionConfig.COLLECTION_EXECUTOR)
    public CompletableFuture<List<ItemFetchResult>> fetchGroup(List<FetchTarget> targets,
                                                               String categoryCode, String itemName,
                                                               Long collectionRunId,
                                                               AtomicBoolean fatalAuth) {
        // 한 품목이라도 치명적 인증 오류를 만나면 새 외부 호출을 멈춘다(D-08 수렴).
        if (fatalAuth.get()) {
            return CompletableFuture.completedFuture(failAll(targets, ItemOutcome.AUTH));
        }
        if (!rateLimiter.tryAcquire()) {
            return CompletableFuture.completedFuture(failAll(targets, ItemOutcome.RATE_LIMITED));
        }
        try {
            MarketItemsResponse response = retryPolicy.execute(
                    () -> apiClient.searchMarketItems(categoryCode, itemName, collectionRunId));
            OffsetDateTime fetchedAt = OffsetDateTime.now(ZoneOffset.UTC);
            return CompletableFuture.completedFuture(
                    targets.stream().map(t -> resolve(t, response.items(), fetchedAt)).toList());
        } catch (AuthApiException e) {
            // 치명적 오류: 새 호출을 멈추고 실행에 표시한다. 마커에 키를 담지 않는다.
            fatalAuth.set(true);
            return CompletableFuture.completedFuture(failAll(targets, ItemOutcome.AUTH));
        } catch (RateLimitedApiException e) {
            // 재시도 소진(D-09) -> 이번 틱에서는 이 그룹을 건너뛴다.
            return CompletableFuture.completedFuture(failAll(targets, ItemOutcome.RATE_LIMITED));
        } catch (TransientApiException e) {
            // 재시도 소진(D-10) -> 이 그룹만 실패한다.
            return CompletableFuture.completedFuture(failAll(targets, ItemOutcome.TRANSIENT));
        } catch (NonRetryableApiException e) {
            // 그 밖의 4xx -> 가볍게 건너뛴다(D-11).
            return CompletableFuture.completedFuture(failAll(targets, ItemOutcome.CLIENT_ERROR));
        }
    }

    private static ItemFetchResult resolve(FetchTarget target, List<MarketItem> rows, OffsetDateTime fetchedAt) {
        MarketItem match = rows.stream()
                .filter(i -> String.valueOf(i.id()).equals(target.externalItemId()))
                .filter(i -> target.tradeRemainCount() == null
                        || target.tradeRemainCount().equals(i.tradeRemainCount()))
                .findFirst()
                .orElse(null);
        if (match == null) {
            return target.tradeRemainCount() == null
                    ? ItemFetchResult.withoutPrice(target.trackedItemId(), ItemOutcome.NOT_FOUND)
                    : ItemFetchResult.withoutPrice(target.trackedItemId(), ItemOutcome.NO_LISTING);
        }
        return ItemFetchResult.success(target.trackedItemId(), match.currentMinPrice(), match.recentPrice(),
                match.yDayAvgPrice(), fetchedAt);
    }

    private static List<ItemFetchResult> failAll(List<FetchTarget> targets, ItemOutcome reason) {
        return targets.stream().map(t -> ItemFetchResult.withoutPrice(t.trackedItemId(), reason)).toList();
    }

    /** 한 추적 품목의 매칭 키. {@code tradeRemainCount}가 null이면 Id만으로 매칭한다. */
    public record FetchTarget(Long trackedItemId, String externalItemId, Integer tradeRemainCount) {
    }
}
