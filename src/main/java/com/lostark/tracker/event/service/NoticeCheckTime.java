package com.lostark.tracker.event.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/**
 * 공지 목록을 마지막으로 읽은 시각. {@code worker}가 적고 {@code api}가 읽어 관리자 화면에 보여 준다. 새 공지가 없는 주에도
 * 자동 등록이 살아 있는지 알 수 있다.
 *
 * <p>값 하나이고 없어져도 한 시간 안에 다시 채워지므로 DB가 아니라 Redis에 둔다. Redis가 멈춰도 이벤트 등록은 계속되어야
 * 하므로 오류를 밖으로 내보내지 않는다.
 */
@Component
public class NoticeCheckTime {

    private static final Logger log = LoggerFactory.getLogger(NoticeCheckTime.class);

    static final String KEY = "event:notice-checked-at";

    private final StringRedisTemplate redis;

    public NoticeCheckTime(StringRedisTemplate redis) {
        this.redis = redis;
    }

    void save(Instant checkedAt) {
        try {
            redis.opsForValue().set(KEY, checkedAt.toString());
        } catch (RuntimeException e) {
            log.warn("notice check time not saved ({})", e.getClass().getSimpleName());
        }
    }

    public Optional<Instant> find() {
        try {
            return Optional.ofNullable(redis.opsForValue().get(KEY)).map(Instant::parse);
        } catch (RuntimeException e) {
            log.warn("notice check time not read ({})", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
