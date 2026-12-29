package com.lostark.tracker.lostark.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * 운영용 {@link LostarkApiClient}를 구성한다. builder에 호출별 연결/읽기 타임아웃을 설정한다(약 5초, D-07: 호출별
 * 상한이 있어야 느린 품목 하나가 틱 전체를 붙잡지 않는다). baseUrl과 키는 {@code lostark.api.*}에서 온다(환경
 * 변수로만 주입하고 절대 커밋하지 않는다).
 *
 * <p>모든 호출은 {@link ApiCallGateInterceptor}를 먼저 지난다. {@link RawResponseInterceptor}는 그다음에 있어, 실제로
 * 나간 호출 중 표시된 것의 응답 원본만 남긴다.
 */
@Configuration
public class ApiClientConfig {

    /** 호출별 타임아웃. 보수적인 상수이며 설정 파일로 빼는 것은 v2(D-07). */
    private static final Duration PER_CALL_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    public RestClient.Builder lostarkRestClientBuilder(ApiCallGateInterceptor apiCallGateInterceptor,
                                                       RawResponseInterceptor rawResponseInterceptor) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(PER_CALL_TIMEOUT);
        factory.setReadTimeout(PER_CALL_TIMEOUT);
        return RestClient.builder().requestFactory(factory)
                .requestInterceptor(apiCallGateInterceptor)
                .requestInterceptor(rawResponseInterceptor);
    }

    @Bean
    public LostarkApiClient lostarkApiClient(RestClient.Builder lostarkRestClientBuilder,
                                             @Value("${lostark.api.base-url}") String baseUrl,
                                             @Value("${lostark.api.key:}") String apiKey) {
        return new LostarkApiClient(lostarkRestClientBuilder, baseUrl, apiKey);
    }
}
