package com.lostark.tracker.visit.service;

import com.lostark.tracker.visit.dto.DailyVisitResponse;
import com.lostark.tracker.visit.repository.DailyVisitRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 하루 방문자 수를 센다. 같은 브라우저가 하루에 한 번만 알리는 일은 화면({@code lib/visit.ts})이 맡고, 서버는 숫자만
 * 더한다. 그래서 누가 왔는지 알 수 있는 값(IP, 쿠키)을 받거나 저장할 필요가 없다.
 */
@Service
public class VisitService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /** 관리자 화면이 보여 주는 기간(오늘 포함). */
    private static final int RECENT_DAYS = 14;

    /**
     * 화면까지 실행하는 검색 로봇과 자동화 브라우저. Yeti는 네이버, Daumoa와 Daum/은 다음의 검색 로봇이다. CUBOT은
     * 휴대폰 이름이라 빼지 않는다.
     */
    private static final Pattern ROBOT = Pattern.compile(
            "(?<!cu)bot|crawl|spider|slurp|yeti|daum(oa|/)|compatible;|bingpreview|headless|lighthouse"
                    + "|facebookexternalhit", Pattern.CASE_INSENSITIVE);

    private final DailyVisitRepository dailyVisitRepository;
    private final Clock clock;

    public VisitService(DailyVisitRepository dailyVisitRepository, Clock clock) {
        this.dailyVisitRepository = dailyVisitRepository;
        this.clock = clock;
    }

    /** @param userAgent 로봇인지 볼 때만 쓰고 저장하지 않는다. 비어 있으면 브라우저가 아니므로 세지 않는다. */
    public void count(String userAgent) {
        if (userAgent == null || userAgent.isBlank() || ROBOT.matcher(userAgent).find()) {
            return;
        }
        dailyVisitRepository.addVisitor(today());
    }

    /** 최근 2주의 방문자 수(오래된 날부터). 아무도 오지 않은 날은 빠진다. */
    public List<DailyVisitResponse> recent() {
        return dailyVisitRepository
                .findByVisitDateGreaterThanEqualOrderByVisitDateAsc(today().minusDays(RECENT_DAYS - 1)).stream()
                .map(DailyVisitResponse::from)
                .toList();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(KST));
    }
}
