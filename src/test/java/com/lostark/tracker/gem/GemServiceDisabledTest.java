package com.lostark.tracker.gem;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lostark.tracker.gem.GemDtos.GemsResponse;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 2부(2026-12-23) 경매장·Auction API 제거 이후 운영 기본값인 {@code gem.enabled=false} 경로.
 * 꺼져 있으면 경매장(fetcher)도 Redis 캐시도 건드리지 않고 빈 목록을 돌려줘야 한다. 그래야 대시보드가
 * 보석 카테고리를 숨기고, 제거된 엔드포인트 호출로 공유 레이트리밋 예산이 새지 않는다.
 */
class GemServiceDisabledTest {

    @Test
    void disabledServesEmptyWithoutTouchingAuctionOrCache() {
        GemPriceFetcher fetcher = mock(GemPriceFetcher.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        GemService service = new GemService(fetcher, redis, new ObjectMapper(), false);

        GemsResponse response = service.getAll();

        assertThat(response.gems()).isEmpty();
        assertThat(response.updatedAt()).isNotBlank();
        verifyNoInteractions(fetcher, redis);
    }
}
