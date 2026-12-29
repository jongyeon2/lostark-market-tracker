package com.lostark.tracker.lostark.client;

import com.lostark.tracker.lostark.ratelimit.ApiCallGate;
import com.lostark.tracker.lostark.ratelimit.ApiCallGate.Priority;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 모든 로스트아크 호출을 {@link ApiCallGate}에 통과시킨다. 로스트아크 클라이언트가 함께 쓰는 builder에
 * 붙어 있으므로({@link ApiClientConfig}) 호출하는 쪽이 잊어도 빠져나갈 수 없고, 종류({@link Priority})를 표시하지
 * 않은 호출은 바로 실패한다. 실제 호출마다 실행되므로 재시도도 토큰을 낸다.
 */
@Component
public class ApiCallGateInterceptor implements ClientHttpRequestInterceptor {

    private final ApiCallGate gate;

    public ApiCallGateInterceptor(ApiCallGate gate) {
        this.gate = gate;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        if (!(request.getAttributes().get(Priority.ATTRIBUTE) instanceof Priority priority)) {
            throw new IllegalStateException("Lostark call without a priority: " + request.getURI().getPath());
        }
        gate.acquire(priority);
        ClientHttpResponse response = execution.execute(request, body);
        if (isTooManyRequests(response)) {
            gate.closeAfterTooManyRequests(parseRetryAfter(response.getHeaders().getFirst("Retry-After")));
        }
        return response;
    }

    private static boolean isTooManyRequests(ClientHttpResponse response) {
        try {
            return response.getStatusCode().value() == 429;
        } catch (IOException | IllegalArgumentException e) {
            // 읽기 타임아웃이나 깨진 상태 줄. 호출자가 상태 코드를 읽을 때 다시 나므로 여기서는 던지지 않는다.
            return false;
        }
    }

    private static Integer parseRetryAfter(String headerValue) {
        if (headerValue == null) {
            return null;
        }
        try {
            return Integer.valueOf(headerValue.trim());
        } catch (NumberFormatException e) {
            // HTTP-date 형식은 지원하지 않는다. 헤더가 없을 때와 같은 시간만큼 멈춘다.
            return null;
        }
    }
}
