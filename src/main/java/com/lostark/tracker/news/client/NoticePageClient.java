package com.lostark.tracker.news.client;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 공식 홈페이지에서 공지 하나의 본문을 읽는다. 로스트아크 API는 공지의 제목과 주소만 주고 본문은 주지 않는다.
 *
 * <p>API가 아니라 누구나 보는 웹페이지다. 그래서 API 키를 붙이는 {@code lostarkRestClientBuilder}를 쓰지 않고,
 * 분당 호출 횟수에도 넣지 않는다.
 */
@Component
public class NoticePageClient {

    private static final Logger log = LoggerFactory.getLogger(NoticePageClient.class);

    private static final String OFFICIAL_SITE = "https://lostark.game.onstove.com/";
    /** 홈페이지에서 공지 본문을 감싸는 요소. */
    private static final String BODY_SELECTOR = "div.fr-view";

    private final RestClient restClient;

    public NoticePageClient() {
        this(RestClient.builder().requestFactory(requestFactory()));
    }

    /** 테스트가 가짜 서버를 연결할 때 쓴다. */
    NoticePageClient(RestClient.Builder builder) {
        this.restClient = builder.build();
    }

    private static SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    /** 공지 본문의 글자만 화면에 보이는 줄 그대로 돌려준다. 읽지 못했거나 본문을 찾지 못하면 비어 있다. */
    public Optional<String> readBody(String link) {
        if (link == null || !link.startsWith(OFFICIAL_SITE)) {
            return Optional.empty();
        }
        try {
            byte[] page = restClient.get().uri(URI.create(link)).retrieve().body(byte[].class);
            if (page == null) {
                return Optional.empty();
            }
            Element body = Jsoup.parse(new ByteArrayInputStream(page), "UTF-8", link).selectFirst(BODY_SELECTOR);
            if (body == null) {
                // 홈페이지 모양이 바뀌면 여기로 온다.
                log.warn("notice body not found in page: {}", link);
                return Optional.empty();
            }
            return Optional.of(textByLine(body));
        } catch (RuntimeException | IOException e) {
            log.warn("notice page not read ({}): {}", e.getClass().getSimpleName(), link);
            return Optional.empty();
        }
    }

    private static String textByLine(Element body) {
        // 문단, 목록, 표의 칸이 바뀌는 자리에 줄바꿈을 넣는다. <br>은 wholeText()가 줄바꿈으로 바꿔 준다.
        for (Element block : body.select("p, div, ul, ol, li, tr, td, th, h1, h2, h3, h4, h5, h6")) {
            block.prependText("\n").appendText("\n");
        }
        return body.wholeText().lines()
                .map(line -> line.replaceAll("[\\s\\u00a0]+", " ").strip())
                .filter(line -> !line.isEmpty())
                .collect(Collectors.joining("\n"));
    }
}
