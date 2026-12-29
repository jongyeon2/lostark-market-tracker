package com.lostark.tracker.spike;

import com.lostark.tracker.support.PostgresRedisContainers;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task 0 API 검증 스파이크(D-04). 실제 로스트아크 {@code markets/items} 엔드포인트를 한 번 호출해 원본 응답을
 * 출력한다. 개발자가 필드, 품목 매칭 식별자, 레이트리밋 헤더를 TASK0-FINDINGS.md에 옮겨 적기 위한 것이다.
 *
 * <p>기본으로 {@code @Disabled}라서 {@code ./gradlew test}에서 절대 실행되지 않고, CI가 네트워크를 호출하거나 키를
 * 요구하지 않는다. 로컬에서 실행하려면 {@code LOSTARK_API_KEY}를 설정하고, docker-compose Postgres/Redis를 띄우고,
 * {@code @Disabled}를 잠시 지운 뒤 {@code ./gradlew test --tests MarketsApiSpikeTest}를 실행한다. 공용 컨테이너
 * 기반 클래스를 상속해 전체 컨텍스트가 뜨며, 키가 없으면 {@code assumeTrue}로 스스로 건너뛴다.
 */
@Disabled("Manual API verification spike (Task 0 + Phase 12) — run locally with LOSTARK_API_KEY set; never in CI")
@SpringBootTest
@ActiveProfiles("spike")
class MarketsApiSpikeTest extends PostgresRedisContainers {

    @Autowired
    private LostarkSpikeClient client;

    @Value("${lostark.api.key:}")
    private String apiKey;

    @Test
    void captureRealMarketsItemsResponse() {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live Task 0 spike");

        // 1) 말단 카테고리 검색. 요청 형태, 품목 필드, 레이트리밋 헤더를 확인한다.
        ResponseEntity<String> search = client.searchMarketItems("");
        System.out.println("=== SPIKE search STATUS    = " + search.getStatusCode());
        System.out.println("=== SPIKE rate-limit limit = " + search.getHeaders().getFirst("x-ratelimit-limit")
                + " remaining=" + search.getHeaders().getFirst("x-ratelimit-remaining"));
        System.out.println("=== SPIKE search BODY      = " + search.getBody());
        assertThat(search.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(search.getBody()).isNotBlank();

        // 2) 첫 품목의 상세. Stats[]에 일별 {Date, AvgPrice, TradeCount}가 있다(D-06).
        var matcher = java.util.regex.Pattern.compile("\"Id\":(\\d+)").matcher(search.getBody());
        if (matcher.find()) {
            long itemId = Long.parseLong(matcher.group(1));
            ResponseEntity<String> detail = client.getItemDetail(itemId);
            System.out.println("=== SPIKE detail id=" + itemId + " STATUS = " + detail.getStatusCode());
            System.out.println("=== SPIKE detail BODY = " + detail.getBody());
            assertThat(detail.getStatusCode().is2xxSuccessful()).isTrue();
        }
    }

    /**
     * Phase 12 스파이크(D-09): 유물 각인서(40000)와 융화재료의 말단 CategoryCode, 아이콘 URL 필드, 각인서 아이콘이
     * 서로 다른지(Pitfall 7)를 확인한다. 12-SPIKE-FINDINGS.md에서 선별 목록을 확정하는 데 필요한 입력이다. 공개
     * 메타데이터(Id/Name/Grade/Icon)만 출력하고, 캡처한 콘솔 출력에 가격 원문이 남지 않도록 가격은 일부러 뺀다.
     */
    @Test
    void captureEngravingAndMaterialCategories() {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live Phase 12 spike");

        // 1) /markets/options. 카테고리 트리를 출력한다. 유물 각인서(40000)와 융화재료의 말단 코드를
        // Categories[].Subs[].Code에서 읽는다(상위 코드는 TotalCount:0을 반환).
        ResponseEntity<String> options = client.getMarketOptions();
        System.out.println("=== SPIKE options STATUS = " + options.getStatusCode());
        System.out.println("=== SPIKE options BODY   = " + options.getBody());
        assertThat(options.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(options.getBody()).isNotBlank();

        // 2) 유물 각인서(CategoryCode 40000, 커뮤니티에서 확인된 값이며 options 출력으로 다시 검증). 품목별
        // Id/Name/Grade/Icon을 출력하고 각인서 아이콘이 서로 다른지 같은지 알린다. 같으면 Phase 14는 라벨 병기로
        // 대신한다(D-06, Pitfall 7).
        ResponseEntity<String> engravings = client.searchMarketItems(ENGRAVING_CATEGORY, "");
        System.out.println("=== SPIKE engraving(" + ENGRAVING_CATEGORY + ") STATUS = " + engravings.getStatusCode());
        printItemFields("engraving", engravings.getBody());
        printIconDistinctness("engraving", engravings.getBody());
        assertThat(engravings.getStatusCode().is2xxSuccessful()).isTrue();

        // 2b) 딜러/서포터 균형 각인서(D-02). 선별한 각인서를 40000 안에서 이름으로 하나씩 조회해 유물 등급의
        // Id/Icon을 확정한다. ItemName은 부분 문자열 필터이므로, 결과 표를 만들 때 각 응답에서 Grade=유물인 행을
        // 고른다.
        for (String engraving : ENGRAVING_NAME_CANDIDATES) {
            ResponseEntity<String> named = client.searchMarketItems(ENGRAVING_CATEGORY, engraving);
            System.out.println("=== SPIKE engraving name='" + engraving + "' STATUS = " + named.getStatusCode());
            printItemFields("engraving/" + engraving, named.getBody());
            assertThat(named.getStatusCode().is2xxSuccessful()).isTrue();
        }

        // 3) 융화재료(D-01: 상급/최상급 오레하 + 아비도스 + 상급 아비도스). 말단 CategoryCode는 위의 options
        // 출력에서 읽는다. 확정되기 전까지는 강화재료 말단 후보들에서 후보 이름을 조회해, 실제로 어느 카테고리가
        // 이들을 반환하는지 개발자가 볼 수 있게 한다.
        for (int categoryCode : MATERIAL_CATEGORY_CANDIDATES) {
            for (String material : MATERIAL_NAME_CANDIDATES) {
                ResponseEntity<String> mat = client.searchMarketItems(categoryCode, material);
                System.out.println("=== SPIKE material cat=" + categoryCode + " name='" + material
                        + "' STATUS = " + mat.getStatusCode());
                printItemFields("material/" + categoryCode + "/" + material, mat.getBody());
                assertThat(mat.getStatusCode().is2xxSuccessful()).isTrue();
            }
        }
    }

    /**
     * Phase 17.1 스파이크(D-02/D-03/D-04): 새로 선별한 10개 품목, 즉 유물 각인서 8종(딜러 3 + 서포터 5)과 재련 재료
     * 2종(운명의 파괴석/수호석)을 실측한다. 17.1-02에서 WatchlistSeeder로 옮기기 전에 17.1-SPIKE-FINDINGS.md에 실제
     * Id/Icon/CategoryCode를 확정하기 위한 것이다. 공개 메타데이터(Id/Name/Grade/Icon)만 출력하고 가격 필드는
     * 출력하지 않으므로 콘솔 출력에 가격 원문이 남지 않는다. 유물 각인서는 use_9_25 그림을 공유한다(Phase 14 D-06)
     * → 아이콘이 아니라 라벨로 구분한다.
     */
    @Test
    void captureNewCurationItems() {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live Phase 17.1 spike");

        // 1) 유물 각인서(40000): 새 각인서를 하나씩 ItemName으로 조회하고, 결과 표를 만들 때 Grade=유물인 행을
        // 고른다. ItemName은 부분 문자열 필터다.
        for (String engraving : NEW_ENGRAVING_NAME_CANDIDATES) {
            try {
                ResponseEntity<String> named = client.searchMarketItems(ENGRAVING_CATEGORY, engraving);
                System.out.println("=== SPIKE 17.1 engraving name='" + engraving + "' STATUS = " + named.getStatusCode());
                printItemFields("engraving/" + engraving, named.getBody());
                printIconDistinctness("engraving/" + engraving, named.getBody());
            } catch (org.springframework.web.client.HttpClientErrorException e) {
                System.out.println("=== SPIKE 17.1 engraving name='" + engraving + "' HTTP " + e.getStatusCode() + " (skipped)");
            }
        }

        // 2) /markets/options. 운명의 파괴석/수호석 결정의 재련 재료 말단 CategoryCode를 읽는다(≠ 50010 융화재료).
        //    카테고리 트리만 있고 가격 필드는 없다.
        ResponseEntity<String> options = client.getMarketOptions();
        System.out.println("=== SPIKE 17.1 options STATUS = " + options.getStatusCode());
        System.out.println("=== SPIKE 17.1 options BODY   = " + options.getBody());
        assertThat(options.getStatusCode().is2xxSuccessful()).isTrue();

        // 3) 운명의 파괴석/수호석 결정(재련 재료): 새 재료를 말단 코드 후보마다 검색해 실제 CategoryCode(≠ 50010)를
        // 찾는다. 어느 카테고리가 이들을 반환하는지 printItemFields가 보여 준다.
        for (int categoryCode : NEW_MATERIAL_CATEGORY_CANDIDATES) {
            for (String material : NEW_MATERIAL_NAME_CANDIDATES) {
                try {
                    ResponseEntity<String> mat = client.searchMarketItems(categoryCode, material);
                    System.out.println("=== SPIKE 17.1 material cat=" + categoryCode + " name='" + material
                            + "' STATUS = " + mat.getStatusCode());
                    printItemFields("material/" + categoryCode + "/" + material, mat.getBody());
                } catch (org.springframework.web.client.HttpClientErrorException e) {
                    System.out.println("=== SPIKE 17.1 material cat=" + categoryCode + " name='" + material
                            + "' HTTP " + e.getStatusCode() + " (skipped)");
                }
            }
        }
    }

    /**
     * Phase 17.2 스파이크(D-05): {@code /news/events}와 {@code /news/notices}의 실제 필드 이름을 한 번 실측한다.
     * 17.2-02에서 파서를 작성하기 전에 17.2-NEWS-SPIKE-FINDINGS.md에 EventDTO/NoticeDTO 매핑을 확정하기 위한
     * 것이다. 소식 응답은 가격이나 키 데이터가 없는 완전한 공개 메타데이터(제목, 링크, 날짜, 이벤트 기간)라 원본
     * 본문을 출력해도 안전하다. {@link #printTopLevelFields}는 표를 깔끔하게 만들 수 있도록 배열 첫 원소의 서로
     * 다른 필드 키도 나열한다. GET 요청은 두 번뿐이다(6h 폴링과 같은 양이며 거래소 예산에 영향 없음).
     */
    @Test
    void captureNewsFields() {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live Phase 17.2 news spike");

        // 1) /news/events. 현재 진행 중인 이벤트. EventDTO(title/link/startDate/endDate[/thumbnail])를 확정한다.
        ResponseEntity<String> events = client.getNewsEvents();
        System.out.println("=== SPIKE 17.2 /news/events STATUS = " + events.getStatusCode());
        System.out.println("=== SPIKE 17.2 /news/events BODY   = " + events.getBody());
        printTopLevelFields("events", events.getBody());
        assertThat(events.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(events.getBody()).isNotBlank();

        // 2) /news/notices. 공식 공지. NoticeDTO(title/link/date/type)를 확정한다.
        ResponseEntity<String> notices = client.getNewsNotices();
        System.out.println("=== SPIKE 17.2 /news/notices STATUS = " + notices.getStatusCode());
        System.out.println("=== SPIKE 17.2 /news/notices BODY   = " + notices.getBody());
        printTopLevelFields("notices", notices.getBody());
        assertThat(notices.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(notices.getBody()).isNotBlank();
    }

    /**
     * Phase 21 스파이크(MKT-01): 거래소(MARKETS)의 스펙업 재련 재료 목록을 실측해, Phase 22에서 WatchlistSeeder로
     * 옮기기 전에 21-SPIKE-FINDINGS.md에 선별 목록(Id/Name/Grade/Icon/CategoryCode)을 확정한다. 아크그리드 젬이
     * 거래소(230000)에 있는지, 아니면 경매장(AUCTIONS) API에서 가져와야 하는지(Phase 24)도 알아본다. 공개
     * 메타데이터(Id/Name/Grade/Icon)만 출력하고 가격 필드는 출력하지 않으므로 콘솔 출력에 가격 원문이 남지 않는다.
     */
    @Test
    void captureHoningMaterialCatalog() {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live Phase 21 spike");

        // 1) /markets/options. 모든 재련 재료 말단 코드가 드러나도록 전체 카테고리 트리를 출력한다
        //    (재련재료/추가재료/기타재료/무기진화/아크그리드재료 + 상급재련 말단이 있으면 그것도).
        ResponseEntity<String> options = client.getMarketOptions();
        System.out.println("=== SPIKE 21 options STATUS = " + options.getStatusCode());
        System.out.println("=== SPIKE 21 options BODY   = " + options.getBody());
        assertThat(options.getStatusCode().is2xxSuccessful()).isTrue();

        // 2) 스펙업 재련 재료. 후보 이름을 강화재료 말단 코드마다 검색해 실제 CategoryCode를 찾는다
        //    (파괴석/수호석/돌파석/파편/융화재료/숨결/야금술·재봉술 상급재련).
        for (int categoryCode : HONING_CATEGORY_CANDIDATES) {
            for (String material : HONING_MATERIAL_NAME_CANDIDATES) {
                try {
                    ResponseEntity<String> mat = client.searchMarketItems(categoryCode, material);
                    System.out.println("=== SPIKE 21 material cat=" + categoryCode + " name='" + material
                            + "' STATUS = " + mat.getStatusCode());
                    printItemFields("material/" + categoryCode + "/" + material, mat.getBody());
                } catch (org.springframework.web.client.HttpClientErrorException e) {
                    System.out.println("=== SPIKE 21 material cat=" + categoryCode + " name='" + material
                            + "' HTTP " + e.getStatusCode() + " (skipped)");
                }
            }
        }

        // 3) 아크그리드 젬 probe — search '젬' in 아크그리드재료(230000). 0 rows => 젬은 경매장(AUCTIONS,
        //    Phase 24)에 있고 MARKETS엔 없음을 의미. Metadata only.
        try {
            ResponseEntity<String> gem = client.searchMarketItems(ARKGRID_CATEGORY, "젬");
            System.out.println("=== SPIKE 21 arkgrid gem cat=" + ARKGRID_CATEGORY + " name='젬' STATUS = " + gem.getStatusCode());
            printItemFields("arkgrid-gem/" + ARKGRID_CATEGORY, gem.getBody());
        } catch (org.springframework.web.client.HttpClientErrorException e) {
            System.out.println("=== SPIKE 21 arkgrid gem HTTP " + e.getStatusCode() + " (skipped)");
        }
    }

    /**
     * Phase 21b(MKT-01): 아크그리드 젬 6종의 등급을 ItemName으로 나열해, 승인된 선별 목록에서 선택한 등급의 Id를
     * 확정한다(젬만 검색하면 가격 오름차순으로 고급/희귀가 먼저 나오므로, 높은 등급은 이름별로 조회해야 한다).
     * 메타데이터(Id/Name/Grade/Icon)만 다루고 가격은 없다.
     */
    @Test
    void captureArkgridGemGrades() {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live Phase 21b spike");
        for (String gem : ARKGRID_GEM_NAMES) {
            try {
                ResponseEntity<String> g = client.searchMarketItems(ARKGRID_CATEGORY, gem);
                System.out.println("=== SPIKE 21b gem name='" + gem + "' STATUS = " + g.getStatusCode());
                printItemFields("gem/" + gem, g.getBody());
            } catch (org.springframework.web.client.HttpClientErrorException e) {
                System.out.println("=== SPIKE 21b gem name='" + gem + "' HTTP " + e.getStatusCode() + " (skipped)");
            }
        }
    }

    /**
     * Phase 22b (MKT-02): confirm whether 상급 재련(야금술/재봉술)에 [19-20] tier가 존재하는지 — 가격
     * 오름차순 page 1은 상위 tier를 가리므로 DESC(비싼 것 먼저) p1 + ASC p2로 열거. Metadata only.
     */
    @Test
    void captureAdvancedHoningTiers() {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live Phase 22b spike");
        for (String name : java.util.List.of("야금술", "재봉술")) {
            ResponseEntity<String> desc = client.searchMarketItems(50020, name, 1, "DESC");
            System.out.println("=== SPIKE 22b " + name + " DESC p1 STATUS=" + desc.getStatusCode());
            printItemFields(name + "/DESC", desc.getBody());
            ResponseEntity<String> asc2 = client.searchMarketItems(50020, name, 2, "ASC");
            System.out.println("=== SPIKE 22b " + name + " ASC p2 STATUS=" + asc2.getStatusCode());
            printItemFields(name + "/ASCp2", asc2.getBody());
        }
    }

    /**
     * Quick task 260714 (MKT-02 후속): 진짜 상급 재련 재료 = 장인의 야금술(무기)/장인의 재봉술(방어구)
     * 1~4단계. "야금술 : 업화 [19-20]" 계열은 일반 재련 성공률 보조 재료로 별개(재분류 대상). 이름검색
     * '장인의 야금술'/'장인의 재봉술'(부분일치)로 4단계 전부 열거 — 단계별 등급이 다르므로 DESC(비싼 것
     * 먼저)·ASC p1 둘 다 찍어 상·하위 단계를 모두 잡는다. Metadata only(Id/Name/Grade/Icon), no prices.
     */
    @Test
    void captureRefineMasterBooks() throws java.io.IOException {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live quick-260714 spike");
        // cp949 호스트에서는 한글이 Gradle의 stdout 캡처를 통과하지 못한다(JUnit XML에 등급이 U+FFFD로 들어온다).
        // 그래서 스파이크가 처음부터 끝까지 제어하는 UTF-8 파일에 메타데이터를 직접 쓴다. 이때도 공개
        // 메타데이터(Id/Name/Grade/Icon)만 다루며, appendItemFields는 가격 필드를 절대 내보내지 않는다.
        StringBuilder sb = new StringBuilder();
        for (String name : java.util.List.of("장인의 야금술", "장인의 재봉술")) {
            for (String sort : java.util.List.of("DESC", "ASC")) {
                ResponseEntity<String> r = client.searchMarketItems(50020, name, 1, sort);
                System.out.println("=== SPIKE 장인책 " + name + " " + sort + " p1 STATUS=" + r.getStatusCode());
                appendItemFields(sb, name + "/" + sort, r.getBody());
            }
        }
        java.nio.file.Path out = java.nio.file.Path.of("build", "spike-refine-master.txt");
        java.nio.file.Files.writeString(out, sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
        System.out.println("=== SPIKE 장인책 wrote " + out.toAbsolutePath());
    }

    /**
     * Quick task 260811: 신규 재련보조 '전율' 계열(벨가르딘 그림자 레이드, 2026-08-05 출시)을 거래소에서 실측.
     * 업화와 같은 CategoryCode 50020, 이름검색 '전율'(부분일치)로 야금술/재봉술 × [12-15]/[16-19] 4종
     * (66112561/62/64/65, Grade=고대)을 DESC+ASC 양방향으로 열거한다. '강화'도 함께 찍어 강화 업화 [19-20]
     * (66112555/66112556 — 2026-07-14 이미 실측된 기존 미편입 변형)을 재확인한다. cp949 stdout 한글 손실을
     * 피해 UTF-8 파일(build/spike-jeonyul.txt)로 기록 — 공개 메타데이터만(Id/Name/Grade/Icon), 가격·키 미출력
     * (appendItemFields 재사용). captureRefineMasterBooks 선례.
     */
    @Test
    void captureAwakenHoningTiers() throws java.io.IOException {
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "LOSTARK_API_KEY not set — skipping live quick-260811 전율 spike");
        StringBuilder sb = new StringBuilder();
        for (String name : java.util.List.of("전율", "강화")) {
            for (String sort : java.util.List.of("DESC", "ASC")) {
                ResponseEntity<String> r = client.searchMarketItems(50020, name, 1, sort);
                System.out.println("=== SPIKE 전율 " + name + " " + sort + " p1 STATUS=" + r.getStatusCode());
                appendItemFields(sb, name + "/" + sort, r.getBody());
            }
        }
        java.nio.file.Path out = java.nio.file.Path.of("build", "spike-jeonyul.txt");
        java.nio.file.Files.writeString(out, sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
        System.out.println("=== SPIKE 전율 wrote " + out.toAbsolutePath());
    }

    /** Phase 21: 스펙업 재련 재료를 찾아볼 강화 재료 말단 CategoryCode. */
    private static final int[] HONING_CATEGORY_CANDIDATES = {50010, 50020, 51000};

    /** 아크 그리드 재료 말단 — 젬이 여기(거래소, MARKETS)에 있는지 경매장(AUCTIONS)에 있는지 알아본다. */
    private static final int ARKGRID_CATEGORY = 230000;

    /** Phase 21b: 등급을 나열하려고 ItemName으로 조회하는 아크그리드 젬 6종(질서 3 + 혼돈 3). */
    private static final java.util.List<String> ARKGRID_GEM_NAMES = java.util.List.of(
            "질서의 젬 : 안정", "질서의 젬 : 견고", "질서의 젬 : 불변",
            "혼돈의 젬 : 침식", "혼돈의 젬 : 왜곡", "혼돈의 젬 : 붕괴");

    /** Phase 21 스펙업 재련 재료 후보 이름(ItemName 부분 문자열 필터). */
    private static final java.util.List<String> HONING_MATERIAL_NAME_CANDIDATES = java.util.List.of(
            "운명의 파괴석", "운명의 수호석", "운명의 돌파석", "운명의 파편",
            "아비도스 융화 재료", "상급 아비도스 융화 재료", "오레하 융화 재료",
            "용암의 숨결", "빙하의 숨결", "야금술", "재봉술");

    /** 유물 각인서 말단 CategoryCode(커뮤니티에서 확인된 값이며 options 출력으로 다시 검증). */
    private static final int ENGRAVING_CATEGORY = 40000;

    /** 융화재료 말단 CategoryCode — /markets/options 출력에서 실측으로 확인(재련 재료). */
    private static final int[] MATERIAL_CATEGORY_CANDIDATES = {50010};

    /** ItemName 필터로 조회하는 D-01 융화재료 4종 후보 이름. */
    private static final java.util.List<String> MATERIAL_NAME_CANDIDATES = java.util.List.of(
            "상급 오레하 융화 재료", "최상급 오레하 융화 재료", "아비도스 융화 재료", "상급 아비도스 융화 재료");

    /** 40000 안에서 ItemName으로 조회하는 D-02 딜러/서포터 균형 각인서 목록(딜러 9 + 서포터 4). */
    private static final java.util.List<String> ENGRAVING_NAME_CANDIDATES = java.util.List.of(
            "원한", "예리한 둔기", "저주받은 인형", "아드레날린", "정밀 단도",
            "타격의 대가", "기습의 대가", "돌격대장", "결투의 대가",
            "각성", "만개", "전문의", "구원");

    /**
     * 40000 안에서 ItemName으로 조회하는 Phase 17.1 D-01/D-02 신규 각인 8종(딜러 3 + 서포터 5).
     * "중갑"은 "중갑 착용" 각인서를 찾는 부분 문자열이다("중갑착용"으로 붙여 쓰면 0행이 나온다).
     */
    private static final java.util.List<String> NEW_ENGRAVING_NAME_CANDIDATES = java.util.List.of(
            "질량 증가", "슈퍼 차지", "바리케이드",
            "구슬동자", "마나의 흐름", "폭발물 전문가", "분쇄의 주먹", "중갑");

    /** ItemName 부분 문자열로 조회하는 Phase 17.1 D-01 신규 재련 재료 2종(운명의 파괴석/수호석 결정). */
    private static final java.util.List<String> NEW_MATERIAL_NAME_CANDIDATES = java.util.List.of(
            "운명의 파괴석", "운명의 수호석");

    /** 찾아볼 강화 재료 말단 CategoryCode: 50010 재련 재료(운명 결정이 여기 있다) + 50020 재련 추가 재료. */
    private static final int[] NEW_MATERIAL_CATEGORY_CANDIDATES = {50010, 50020};

    /**
     * UTF-8 파일로 캡처하기 위해 Id/Name/Grade/Icon 튜플(가격 필드 없음)을 StringBuilder에 추가한다. 문자셋이
     * 깨지는 Gradle의 stdout 파이프로 한글을 보내면 안 될 때 쓴다.
     */
    private static void appendItemFields(StringBuilder sb, String label, String body) {
        if (body == null || body.isBlank()) {
            return;
        }
        var item = java.util.regex.Pattern.compile(
                "\"Id\":(\\d+).*?\"Name\":\"([^\"]*)\".*?\"Grade\":\"([^\"]*)\".*?\"Icon\":\"([^\"]*)\"",
                java.util.regex.Pattern.DOTALL).matcher(body);
        while (item.find()) {
            sb.append(label).append(" | Id=").append(item.group(1))
                    .append(" | Name=").append(item.group(2))
                    .append(" | Grade=").append(item.group(3))
                    .append(" | Icon=").append(item.group(4)).append('\n');
        }
    }

    /** 결과 표를 직접 만들 수 있도록 품목별 Id/Name/Grade/Icon(가격 필드 없음)을 출력한다. */
    private static void printItemFields(String label, String body) {
        if (body == null || body.isBlank()) {
            System.out.println("--- " + label + ": <empty body>");
            return;
        }
        var item = java.util.regex.Pattern.compile(
                "\"Id\":(\\d+).*?\"Name\":\"([^\"]*)\".*?\"Grade\":\"([^\"]*)\".*?\"Icon\":\"([^\"]*)\"",
                java.util.regex.Pattern.DOTALL).matcher(body);
        int count = 0;
        while (item.find()) {
            System.out.printf("--- %s | Id=%s | Name=%s | Grade=%s | Icon=%s%n",
                    label, item.group(1), item.group(2), item.group(3), item.group(4));
            count++;
        }
        if (count == 0) {
            System.out.println("--- " + label + ": no Id/Name/Grade/Icon tuples matched (check category)");
        }
    }

    /**
     * (소식) 배열 본문에서 첫 JSON 객체의 서로 다른 최상위 필드 이름을 출력해, 17.2 결과 표를 직접 만들 수 있게
     * 한다. 소식 본문은 공개 메타데이터뿐이다. 필드 키(예: Title/Link/StartDate/EndDate)만 나열하고 가격이나 키
     * 데이터는 절대 출력하지 않는다.
     */
    private static void printTopLevelFields(String label, String body) {
        if (body == null || body.isBlank()) {
            System.out.println("--- " + label + ": <empty body>");
            return;
        }
        // 첫 {...} 객체(배열의 첫 원소)를 잡아 최상위 키를 나열한다.
        var obj = java.util.regex.Pattern.compile("\\{(.*?)\\}", java.util.regex.Pattern.DOTALL).matcher(body);
        if (!obj.find()) {
            System.out.println("--- " + label + ": no JSON object found in body");
            return;
        }
        var key = java.util.regex.Pattern.compile("\"([A-Za-z0-9_]+)\"\\s*:").matcher(obj.group(1));
        var keys = new java.util.LinkedHashSet<String>();
        while (key.find()) {
            keys.add(key.group(1));
        }
        System.out.println("--- " + label + " fields = " + keys);
    }

    /** 응답의 Icon URL이 모두 다른지, 중복이 있는지 알린다(Pitfall 7). */
    private static void printIconDistinctness(String label, String body) {
        if (body == null || body.isBlank()) {
            return;
        }
        var icon = java.util.regex.Pattern.compile("\"Icon\":\"([^\"]*)\"").matcher(body);
        var all = new java.util.ArrayList<String>();
        while (icon.find()) {
            all.add(icon.group(1));
        }
        long distinct = all.stream().distinct().count();
        System.out.printf("=== SPIKE %s icons: total=%d distinct=%d -> %s%n",
                label, all.size(), distinct, distinct == all.size() ? "ALL DISTINCT" : "HAS DUPLICATES");
    }
}
