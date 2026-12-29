package com.lostark.tracker.collection.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import java.net.URI;

/**
 * 수집 틱의 결과를 외부 dead-man switch(healthchecks.io)에 알려, 스케줄러가 죽거나 틱이 전부 실패하면 Discord로
 * 드러나게 한다. {@code /api/health/collection}은 마지막 {@code collection_run} 행을 그대로 보여 줄 뿐이라 이런
 * 침묵을 스스로 잡아낼 수 없다(설계 문서 §3).
 *
 * <p><b>Ping 규칙 (§4):</b> 대상은 상태 문자열이 아니라 {@code succeeded} 건수로 정한다. {@code succeeded > 0}이면
 * 기본 URL로("파이프라인 살아 있음"), {@code succeeded == 0}이면 {@code /fail}로 ping을 보내 즉시 알린다. 상태를
 * 쓰지 않는 이유는 워치리스트가 비어 있으면 거짓 {@code SUCCESS}({@code 0 == items.size()})가 기록되기 때문이다.
 * 저장소에 이미 문서화된 버그이며(application-prod.yml:6-8), 건수 기반 규칙은 그 타이밍 경합의 영향을 받지 않는다.
 *
 * <p><b>Fail-open (§7):</b> 수집 위에 얹힌 기능이므로 수집을 깨뜨려서는 안 된다. ping-url이 비어 있으면 조용히 아무
 * 일도 하지 않고(dev/test/CI에서는 꺼짐), ping 실패는 모두 삼킨다.
 *
 * <p><b>비밀값 취급 (§5):</b> ping URL은 비밀값이다. URL을 가진 사람은 "살아 있음"을 위조해 알람을 영원히 막을 수
 * 있다. Spring의 {@code ResourceAccessException}은 메시지에 요청 URL을
 * 포함하므로({@code I/O error on GET request for "<url>": ...}) 예외 객체를 절대 logger에 넘기지 않는다. 예외
 * 클래스 이름만 기록하고 메시지와 스택 트레이스는 남기지 않는다.
 * {@code CollectionHeartbeatTest#pingUrl_neverAppearsInLogs}가 이를 고정한다. 저장소의 {@code backup-db.sh:78}이
 * 이미 지키는 셸 규칙과 같다.
 *
 * <p>호출별 타임아웃({@code SimpleClientHttpRequestFactory}, 약 3초)은
 * {@link com.lostark.tracker.collection.config.MonitoringConfig}가 주입하는 builder에 설정한다.
 * {@link com.lostark.tracker.lostark.client.ApiClientConfig} / {@code LostarkApiClient}와 같은 분리 방식이며,
 * 덕분에 mock을 바인딩한 builder로 단위 테스트할 수 있다.
 */
public class CollectionHeartbeat {

    private static final Logger log = LoggerFactory.getLogger(CollectionHeartbeat.class);

    /** 정규화한 기본 ping URL. 모니터링이 꺼져 있으면 "". */
    private final String pingUrl;
    private final RestClient restClient;

    public CollectionHeartbeat(RestClient.Builder builder, String pingUrl) {
        this.pingUrl = normalize(pingUrl);
        // 여기서는 baseUrl과 requestFactory를 설정하지 않는다. report()는 절대 URI를 쓰고, 타임아웃 factory는
        // 주입된 builder(MonitoringConfig)에 있어 테스트가 mock 서버를 바인딩할 수 있다.
        this.restClient = builder.build();
    }

    /**
     * 방금 끝난 틱을 dead-man switch에 알린다. 꺼져 있으면(빈 URL) 아무 일도 하지 않는다. Fail-open: 예외를 던지지
     * 않으므로 ping 문제가 호출한 수집 틱에 영향을 주지 않는다.
     *
     * @param succeeded 이번 틱에서 스냅샷이 저장된 품목 수
     */
    public void report(int succeeded) {
        if (pingUrl.isEmpty()) {
            return;
        }
        String target = succeeded > 0 ? pingUrl : pingUrl + "/fail";
        try {
            restClient.get().uri(URI.create(target)).retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            // §5: 클래스 이름만 기록한다. `e`(또는 메시지·스택 트레이스)를 넘기면 ping URL이 유출된다.
            // ResourceAccessException은 메시지 첫 줄에 URL을 담는다.
            log.warn("collection heartbeat ping failed ({})", e.getClass().getSimpleName());
        }
    }

    private static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.strip();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
