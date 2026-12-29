package com.lostark.tracker.collection.config;

import com.lostark.tracker.collection.service.CollectionHeartbeat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * {@link CollectionHeartbeat}에 짧은 타임아웃 전용 {@link RestClient}를 연결한다(설계 문서 §7).
 * {@link com.lostark.tracker.lostark.client.ApiClientConfig}와 같은 방식이다. request factory(연결/읽기 타임아웃)는
 * 여기서 builder에 설정하고 컴포넌트는 그 builder를 받으므로, mock을 바인딩한 일반 builder로 컴포넌트를 단위
 * 테스트할 수 있다.
 *
 * <p>{@code monitoring.collection.ping-url}의 기본값은 빈 값(application.yml)이라, {@code .env.prod}에서
 * {@code COLLECTION_PING_URL}이 주입되는 prod를 제외하면 heartbeat는 아무 일도 하지 않는다.
 */
@Configuration
public class MonitoringConfig {

    /** heartbeat ping은 빠르고 틱을 막지 않아야 한다. 틱에 얹혀 실행되므로 틱 간격보다 훨씬 짧게 유지한다. */
    private static final Duration PING_TIMEOUT = Duration.ofSeconds(3);

    @Bean
    public CollectionHeartbeat collectionHeartbeat(
            @Value("${monitoring.collection.ping-url:}") String pingUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(PING_TIMEOUT);
        factory.setReadTimeout(PING_TIMEOUT);
        RestClient.Builder builder = RestClient.builder().requestFactory(factory);
        return new CollectionHeartbeat(builder, pingUrl);
    }
}
