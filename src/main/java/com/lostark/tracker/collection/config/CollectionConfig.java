package com.lostark.tracker.collection.config;

import com.lostark.tracker.lostark.client.RetryPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Clock;

/**
 * 수집 틱 스케줄러({@link EnableScheduling})와 비동기 fan-out({@link EnableAsync})을 켜고, 품목별 호출이 실행되는
 * 전용 유한 executor를 제공한다(D-06). 전용 풀을 쓰면 수집 작업이 공용 ForkJoinPool을 점유하지 않고, 동시 실행 수가
 * 레이트리미터(분당 100회 예산)보다 충분히 낮게 제한된다.
 */
@Configuration
@EnableScheduling
@EnableAsync
public class CollectionConfig {

    public static final String COLLECTION_EXECUTOR = "collectionTaskExecutor";
    public static final String RAW_RESPONSE_EXECUTOR = "rawResponseTaskExecutor";

    @Bean(COLLECTION_EXECUTOR)
    public ThreadPoolTaskExecutor collectionTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // 품목 약 10~20개 fan-out 기준 크기. 상수로 둔다(설정 파일로 빼는 것은 v2).
        executor.setCorePoolSize(8);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(64);
        executor.setThreadNamePrefix("collect-");
        executor.initialize();
        return executor;
    }

    /**
     * 응답 원본을 뒤에서 저장하는 스레드 하나. 대기열은 수집 한 번(검색 57회)과 백필 한 번(상세 57회)이 겹쳐도 남는
     * 크기이고, 넘치면 새 원본을 버린다. 종료할 때는 밀린 저장을 잠시 기다린다.
     */
    @Bean(RAW_RESPONSE_EXECUTOR)
    public ThreadPoolTaskExecutor rawResponseTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("raw-response-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        executor.initialize();
        return executor;
    }

    /** 틱 시각에 쓰는 UTC 시계. 주입 가능하므로 테스트에서 collected_at을 고정할 수 있다. */
    @Bean
    public Clock collectionClock() {
        return Clock.systemUTC();
    }

    /**
     * 일시적 API 실패에 대한 유한 재시도(D-09/D-10): 최대 3회 시도, 200ms 기준 지수 백오프, Retry-After 준수.
     * 여기서는 실제 sleeper를 쓰고, 테스트는 호출을 기록하는 sleeper를 주입한다.
     */
    @Bean
    public RetryPolicy retryPolicy() {
        return new RetryPolicy(3, 200, millis -> {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("retry backoff interrupted", e);
            }
        });
    }
}
