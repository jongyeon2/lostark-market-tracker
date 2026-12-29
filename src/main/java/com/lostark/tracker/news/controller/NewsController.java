package com.lostark.tracker.news.controller;

import com.lostark.tracker.common.role.AppRole;
import com.lostark.tracker.common.role.RunsOn;
import com.lostark.tracker.news.dto.NewsDtos.NewsResponse;
import com.lostark.tracker.news.service.NewsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 대시보드 소식 패널의 공개 조회(D-02): {@code GET /api/news}는 마지막으로 캐시된 {@link NewsResponse}{events,
 * notices, updatedAt}를 반환한다. 관리자 게이트는 없다. SecurityConfig의 {@code anyRequest().permitAll()}로 이미
 * 공개되어 있고({@code /api/admin/**}만 인증 필요), 응답에는 공개 소식 메타데이터만 있으며 키나 비밀값은 절대
 * 없다(D-06). 캐시에서만 서빙한다. 여기서 외부 API를 직접 호출하지 않으며 갱신은 폴러가 맡는다(D-01).
 */
@RestController
@RunsOn(AppRole.API)
public class NewsController {

    private final NewsService newsService;

    public NewsController(NewsService newsService) {
        this.newsService = newsService;
    }

    @GetMapping("/api/news")
    public NewsResponse news() {
        return newsService.getLatest();
    }
}