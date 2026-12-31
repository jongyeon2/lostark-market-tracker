package com.lostark.tracker.news.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NoticePageClientTest {

    private static final String LINK = "https://lostark.game.onstove.com/News/Notice/Views/13578";

    private MockRestServiceServer server;
    private NoticePageClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new NoticePageClient(builder);
    }

    @Test
    void readsOnlyTheNoticeBodyLineByLine() {
        String html = """
                <html><body><nav>[메뉴]</nav>
                <div class="fr-view"><ul><li>콘텐츠 업데이트<ul><li>그림자 레이드 '<strong>벨가르딘</strong>'&nbsp;추가</li></ul></li></ul>
                <table><tr><td>기존</td><td>변경</td></tr></table><p>안내해 드립니다.<br>감사합니다.</p></div>
                <footer>고객센터</footer></body></html>""";
        server.expect(requestTo(LINK))
                .andExpect(headerDoesNotExist("authorization"))
                .andRespond(withSuccess(html.getBytes(StandardCharsets.UTF_8), MediaType.TEXT_HTML));

        assertThat(client.readBody(LINK)).contains("""
                콘텐츠 업데이트
                그림자 레이드 '벨가르딘' 추가
                기존
                변경
                안내해 드립니다.
                감사합니다.""");
        server.verify();
    }

    @Test
    void emptyWhenPageFailsOrHasNoBody() {
        server.expect(requestTo(LINK)).andRespond(withServerError());
        server.expect(requestTo(LINK)).andRespond(withSuccess("<html><body>점검 중</body></html>", MediaType.TEXT_HTML));

        assertThat(client.readBody(LINK)).isEmpty();
        assertThat(client.readBody(LINK)).isEmpty();
    }

    @Test
    void neverCallsOtherSites() {
        assertThat(client.readBody("https://example.com/News/Notice/Views/1")).isEmpty();
        assertThat(client.readBody(null)).isEmpty();
        server.verify();
    }
}
