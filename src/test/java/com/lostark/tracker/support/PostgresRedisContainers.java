package com.lostark.tracker.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * 프로젝트의 모든 통합 테스트가 공유하는 Testcontainers 기반 클래스.
 *
 * <p>싱글턴 PostgreSQL 컨테이너(개발과 같은 엔진, MySQL 아님)와 Redis 컨테이너를 JVM당 한 번 띄우고, 매번 바뀌는
 * 접속 정보를 {@link DynamicPropertySource}로 Spring에 알려 준다. 테스트는 컨테이너를 따로 선언하지 않고 이
 * 클래스를 상속하므로, 로컬과 CI가 똑같은 저장 + 캐시 구성을 실행한다. Phase 2-5에서 재사용하는 계약이다.
 */
@Testcontainers
public abstract class PostgresRedisContainers {

    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16"))
                    .withDatabaseName("lostark")
                    .withUsername("lostark")
                    .withPassword("lostark")
                    // postgres 기본값(100)보다 max_connections를 올린다. @SpringBootTest는 서로 다른 설정마다
                    // 컨텍스트를 하나씩 캐시하고, 각 컨텍스트가 HikariPool(커넥션 약 10개)을 갖는다. 테스트가
                    // 늘면서(거래소 검색이 @MockitoBean 컨텍스트 두 개를 추가) 살아 있는 컨텍스트들의 풀이 합쳐서
                    // 100을 모두 쓸 수 있고 → 이후 컨텍스트 로딩에서 "FATAL: sorry, too many clients already"가
                    // 난다. 공유 싱글턴 컨테이너에 여유를 주는 것일 뿐 동작은 바뀌지 않는다.
                    .withCommand("postgres", "-c", "max_connections=300");

    protected static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7"))
                    .withExposedPorts(6379);

    static {
        // 싱글턴 컨테이너 패턴: 한 번 띄워 모든 하위 클래스가 재사용한다. Testcontainers가 클래스마다 멈추지 않도록
        // 일부러 @Container를 붙이지 않았고, JVM이 끝나면 Ryuk 리소스 정리기가 컨테이너를 정리한다.
        POSTGRES.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void registerConnectionProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }
}
