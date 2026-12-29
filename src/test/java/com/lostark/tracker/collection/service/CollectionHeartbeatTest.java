package com.lostark.tracker.collection.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * {@link CollectionHeartbeat} 계약(설계 문서 §4/§5/§7/§9)을 고정한다. ping-url이 비어 있으면 아무 일도 하지 않고,
 * ping 대상은 상태 문자열이 아니라 {@code succeeded} 건수로 정하며, ping 실패는 삼킨다(fail-open, 수집 틱을 절대
 * 깨뜨리면 안 된다). 그리고 보안 회귀 방지로, 비밀 ping URL이 로그에 절대 남지 않는다. Docker나 Spring 컨텍스트
 * 없이 순수 MockRestServiceServer만 쓴다.
 *
 * <p>아래 URL은 지어낸 임시 값이며 실제 ping 비밀값이 아니다.
 */
class CollectionHeartbeatTest {

    private static final String BASE = "https://hc-ping.test/00000000-0000-0000-0000-000000000000";

    private record Fixture(CollectionHeartbeat heartbeat, MockRestServiceServer server) {
    }

    /** LostarkApiClientTest와 같은 방식: 컴포넌트가 사용할 일반 builder에 mock을 바인딩한다. */
    private Fixture fixture(String pingUrl) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new Fixture(new CollectionHeartbeat(builder, pingUrl), server);
    }

    private ch.qos.logback.classic.Logger capturedLogger;
    private ListAppender<ILoggingEvent> capturedAppender;

    private ListAppender<ILoggingEvent> attachLogCaptor() {
        capturedLogger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(CollectionHeartbeat.class);
        capturedAppender = new ListAppender<>();
        capturedAppender.start();
        capturedLogger.addAppender(capturedAppender);
        return capturedAppender;
    }

    @AfterEach
    void detachLogCaptor() {
        if (capturedLogger != null) {
            capturedLogger.detachAppender(capturedAppender);
            capturedLogger = null;
            capturedAppender = null;
        }
    }

    @Test
    void blankPingUrl_makesNoHttpCall() {
        Fixture f = fixture("");   // 비활성
        // 기대하는 요청을 등록하지 않았으므로, 외부 요청이 하나라도 나가면 검증에 실패한다.
        f.heartbeat().report(3);
        f.server().verify();       // 요청이 0건이어야만 통과한다
    }

    @Test
    void succeededPositive_pingsBaseUrl() {
        Fixture f = fixture(BASE);
        f.server().expect(requestTo(BASE)).andExpect(method(GET)).andRespond(withSuccess());

        f.heartbeat().report(2);

        f.server().verify();
    }

    @Test
    void succeededZero_pingsFailEndpoint() {
        Fixture f = fixture(BASE);
        f.server().expect(requestTo(BASE + "/fail")).andExpect(method(GET)).andRespond(withSuccess());

        f.heartbeat().report(0);

        f.server().verify();
    }

    @Test
    void pingThatThrows_isSwallowed() {
        Fixture f = fixture(BASE);
        f.server().expect(requestTo(BASE)).andRespond(withServerError());

        // fail-open: heartbeat가 고장 나도 수집 틱으로 절대 전파되면 안 된다.
        assertThatCode(() -> f.heartbeat().report(1)).doesNotThrowAnyException();

        f.server().verify();
    }

    @Test
    void pingUrl_neverAppearsInLogs() {
        Fixture f = fixture(BASE);
        // I/O 실패 → RestClient가 이를 ResourceAccessException으로 감싸는데, 그 메시지에 요청 URL이 들어 있다("I/O
        // error on GET request for \"<url>\": ..."). 바로 §5에서 말한 위협이다.
        f.server().expect(requestTo(BASE)).andRespond(withException(new IOException("Connection timed out")));
        ListAppender<ILoggingEvent> logs = attachLogCaptor();

        f.heartbeat().report(1);

        assertThat(logs.list).isNotEmpty();               // 실패 자체는 로그에 남겼고...
        for (ILoggingEvent event : logs.list) {
            assertThat(event.getFormattedMessage()).doesNotContain(BASE);
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getThrowableProxy()).isNull();   // 스택 트레이스는 없다(첫 줄에 URL이 들어 있다)
        }
    }
}
