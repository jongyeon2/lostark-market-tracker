package com.lostark.tracker.lostark.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * {@link RecordedCall} 표시가 붙은 호출의 응답을 {@link RawResponseSink}에 넘긴다(architecture-v2.md D2). 재시도도
 * 호출마다 따로 남고, 타임아웃처럼 응답이 없는 호출도 상태 코드 없이 남는다.
 *
 * <p>호출자가 보는 결과는 기록하지 않을 때와 같아야 한다. 그래서 본문을 읽다 난 오류는 여기서 던지지 않고 호출자가
 * 본문을 읽을 때 그대로 던지며, 저장 쪽 오류는 로그만 남긴다. 요청 헤더(API 키)는 읽지 않는다.
 */
@Component
public class RawResponseInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RawResponseInterceptor.class);

    private final RawResponseSink sink;
    private final Clock clock;

    public RawResponseInterceptor(RawResponseSink sink, Clock clock) {
        this.sink = sink;
        this.clock = clock;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] requestBody,
                                        ClientHttpRequestExecution execution) throws IOException {
        if (!(request.getAttributes().get(RecordedCall.ATTRIBUTE) instanceof RecordedCall call)) {
            return execution.execute(request, requestBody);
        }
        OffsetDateTime calledAt = OffsetDateTime.now(clock);
        ClientHttpResponse response;
        try {
            response = execution.execute(request, requestBody);
        } catch (IOException e) {
            store(call, calledAt, null, null);
            throw e;
        }

        // POST는 상태 코드를 물을 때 비로소 응답을 기다리므로, 읽기 타임아웃이 execute()가 아니라 여기서 난다.
        Integer status = null;
        byte[] body = null;
        IOException failure = null;
        try {
            status = response.getStatusCode().value();
            body = response.getBody().readAllBytes();
        } catch (IOException e) {
            failure = e;
        }
        store(call, calledAt, status, body);
        return new ReplayedResponse(response, body, failure);
    }

    private void store(RecordedCall call, OffsetDateTime calledAt, Integer status, byte[] body) {
        try {
            sink.store(call, calledAt, status, body);
        } catch (RuntimeException e) {
            log.warn("raw response dropped for {} ({})", call.endpoint(), e.getClass().getSimpleName());
        }
    }

    /** 이미 읽은 본문(또는 읽다 난 오류)을 호출자에게 다시 돌려준다. 나머지는 원래 응답에 맡긴다. */
    private record ReplayedResponse(ClientHttpResponse original, byte[] body, IOException failure)
            implements ClientHttpResponse {

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return original.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return original.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return original.getHeaders();
        }

        @Override
        public InputStream getBody() throws IOException {
            if (failure != null) {
                throw failure;
            }
            return new ByteArrayInputStream(body);
        }

        @Override
        public void close() {
            original.close();
        }
    }
}
