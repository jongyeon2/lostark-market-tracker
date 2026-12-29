package com.lostark.tracker.collection.service;

import com.lostark.tracker.collection.config.CollectionConfig;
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
 * Fetches the current price of the watchlisted items sharing one market search on the dedicated collection
 * executor (D-06). It acquires ONE rate-limit token per search, issues the markets list call through the
 * bounded {@link RetryPolicy} (429 Retry-After + 5xx/timeout retried up to the cap — D-09/D-10), and resolves
 * each item by {@code Id == externalItemId} (D-05) plus its trade condition when it has one (V11). It returns a DTO {@link ItemFetchResult} (no persistence —
 * the collector persists successes after the join).
 *
 * <p>Fatal auth (401/403) is NOT retried: it sets the shared {@code fatalAuth} flag so the tick
 * stops issuing NEW calls and marks the run AUTH_ERROR (D-08). Failure reasons are categorical
 * markers only — never the API key.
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
     * {@link ItemFetchResult#noListing}으로 돌려주고 실패로 세지 않는다. 일반 품목이 안 보이면 기존처럼 NOT_FOUND.
     *
     * <p>호출 단위의 실패(인증·레이트리밋·일시 오류·4xx)는 그룹의 모든 품목에 같은 실패로 적용된다.
     */
    @Async(CollectionConfig.COLLECTION_EXECUTOR)
    public CompletableFuture<List<ItemFetchResult>> fetchGroup(List<FetchTarget> targets,
                                                               String categoryCode, String itemName,
                                                               AtomicBoolean fatalAuth) {
        // Stop NEW outbound calls once any item hit fatal auth (D-08 convergence).
        if (fatalAuth.get()) {
            return CompletableFuture.completedFuture(failAll(targets, "AUTH"));
        }
        if (!rateLimiter.tryAcquire()) {
            return CompletableFuture.completedFuture(failAll(targets, "RATE_LIMITED"));
        }
        try {
            MarketItemsResponse response = retryPolicy.execute(
                    () -> apiClient.searchMarketItems(categoryCode, itemName));
            OffsetDateTime fetchedAt = OffsetDateTime.now(ZoneOffset.UTC);
            return CompletableFuture.completedFuture(
                    targets.stream().map(t -> resolve(t, response.items(), fetchedAt)).toList());
        } catch (AuthApiException e) {
            // Fatal: stop new calls + mark the run. No key in the marker.
            fatalAuth.set(true);
            return CompletableFuture.completedFuture(failAll(targets, "AUTH"));
        } catch (RateLimitedApiException e) {
            // Retries exhausted (D-09) -> skip the group this tick.
            return CompletableFuture.completedFuture(failAll(targets, "RATE_LIMITED"));
        } catch (TransientApiException e) {
            // Retries exhausted (D-10) -> only this group fails.
            return CompletableFuture.completedFuture(failAll(targets, "TRANSIENT"));
        } catch (NonRetryableApiException e) {
            // Other 4xx -> skip-light (D-11).
            return CompletableFuture.completedFuture(failAll(targets, "CLIENT_ERROR"));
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
                    ? ItemFetchResult.failed(target.trackedItemId(), "NOT_FOUND")
                    : ItemFetchResult.noListing(target.trackedItemId());
        }
        return ItemFetchResult.success(target.trackedItemId(), match.currentMinPrice(), match.recentPrice(),
                match.yDayAvgPrice(), fetchedAt);
    }

    private static List<ItemFetchResult> failAll(List<FetchTarget> targets, String reason) {
        return targets.stream().map(t -> ItemFetchResult.failed(t.trackedItemId(), reason)).toList();
    }

    /** 한 추적 품목의 매칭 키. {@code tradeRemainCount}가 null이면 Id만으로 매칭한다. */
    public record FetchTarget(Long trackedItemId, String externalItemId, Integer tradeRemainCount) {
    }
}
