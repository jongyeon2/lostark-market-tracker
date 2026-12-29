package com.lostark.tracker.common.config;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import com.lostark.tracker.price.dto.LatestPriceResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * 최신가 캐시용 값 직렬화 {@link RedisTemplate}을 구성한다(D-03).
 *
 * <p>토큰 버킷의 {@code StringRedisTemplate}({@code RateLimiterConfig})과는 별개의 빈이다. 같은
 * {@link RedisConnectionFactory}(Redis 하나, 커넥션 풀 하나)를 공유하지만, 원시 문자열이 아니라
 * {@link LatestPriceResponse} 값을 JSON으로 직렬화한다. 캐시 계층은 직접 구현한 토큰 버킷처럼 손으로
 * 작성했다({@link com.lostark.tracker.price.service.LatestPriceCache}의 명시적 get/put/evict). Spring의 애너테이션
 * 기반 캐시 추상화는 의도적으로 쓰지 않았다. 읽기 시 채우기와 쓰기 시 무효화가 모두 코드에 드러나 설명할 수 있게
 * 하기 위해서다(면접에서 보여 줄 지점, D-03).
 */
@Configuration
public class CacheConfig {

    /**
     * {@link LatestPriceResponse}용 JSON 값 직렬화기. {@link ObjectMapper}에
     * {@link JavaTimeModule}({@code collectedAt}을 epoch가 아닌 ISO-8601로 유지, D-11)과
     * {@link ParameterNamesModule}(record의 정규 생성자로 역직렬화)을 등록하고, {@code WRITE_DATES_AS_TIMESTAMPS}를
     * 꺼서 캐시된 시각이 {@code ...Z} 형태로 그대로 왕복하게 한다.
     */
    @Bean
    public RedisTemplate<String, LatestPriceResponse> latestPriceRedisTemplate(
            RedisConnectionFactory connectionFactory) {
        var objectMapper = JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .addModule(new ParameterNamesModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
        var valueSerializer =
                new Jackson2JsonRedisSerializer<>(objectMapper, LatestPriceResponse.class);

        RedisTemplate<String, LatestPriceResponse> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(valueSerializer);
        template.afterPropertiesSet();
        return template;
    }
}
