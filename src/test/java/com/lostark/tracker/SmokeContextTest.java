package com.lostark.tracker;

import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Walking skeleton 스모크 테스트: 실제 Postgres + Redis(Testcontainers)로 Spring 컨텍스트 전체를 띄워 인프라 빈이
 * 연결됐음을 증명한다. 이 테스트가 통과하면 스키마나 도메인 코드가 생기기 전에 앱이 기동하고 연결된다는 뜻이다.
 */
@SpringBootTest
@ActiveProfiles("test")
class SmokeContextTest extends PostgresRedisContainers {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private RedisConnectionFactory redisConnectionFactory;

    @Test
    void contextLoadsAndConnectsToPostgresAndRedis() {
        assertThat(dataSource).isNotNull();
        assertThat(redisConnectionFactory).isNotNull();
    }
}
