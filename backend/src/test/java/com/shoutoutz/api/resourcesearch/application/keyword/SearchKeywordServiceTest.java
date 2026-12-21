package com.shoutoutz.api.resourcesearch.application.keyword;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.shoutoutz.api.resourcesearch.domain.SearchKeyword;
import com.shoutoutz.api.resourcesearch.domain.SearchKeywordRepository;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.PopularKeywordResponse;
import com.shoutoutz.api.visitor.domain.VisitorKey;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SearchKeywordServiceTest {

    private static final VisitorKey VISITOR = new VisitorKey("a".repeat(64));

    @Mock
    private SearchKeywordRepository searchKeywordRepository;

    @ParameterizedTest
    @CsvSource({
            "2026-11-10T03:00:00Z, 2026-11-10",
            "2026-11-09T15:30:00Z, 2026-11-10",
            "2026-11-09T14:59:59Z, 2026-11-09"
    })
    @DisplayName("검색어를 현재 시각과 한국 날짜로 기록한다")
    void recordsKeywordWithKoreanDate(Instant now, LocalDate expectedDate) {
        SearchKeywordService service = new SearchKeywordService(searchKeywordRepository, Clock.fixed(now, ZoneOffset.UTC));
        SearchKeyword keyword = SearchKeyword.from("Redis");

        service.record(keyword, VISITOR);

        verify(searchKeywordRepository).record(keyword, VISITOR, expectedDate, now);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-11-10T03:00:00Z, 2026-11-04",
            "2026-11-09T15:30:00Z, 2026-11-04",
            "2026-11-09T14:59:59Z, 2026-11-03"
    })
    @DisplayName("한국 날짜로 오늘 포함 7일보다 오래된 방문자별 기록을 날짜별 집계로 옮긴다")
    void archivesRecordsOlderThanWindow(Instant now, LocalDate expectedCutoff) {
        SearchKeywordService service = new SearchKeywordService(searchKeywordRepository, Clock.fixed(now, ZoneOffset.UTC));

        service.archiveExpired();

        verify(searchKeywordRepository).archiveBefore(expectedCutoff);
    }

    @Test
    @DisplayName("검색창 아래 칩으로 정해 둔 검색어 8개를 순서대로 준다")
    void returnsFixedKeywordsInOrder() {
        SearchKeywordService service = new SearchKeywordService(searchKeywordRepository, Clock.systemUTC());

        List<PopularKeywordResponse> keywords = service.findPopularKeywords();

        assertThat(keywords).extracting(PopularKeywordResponse::keyword).containsExactly(
                "LLM", "동시성", "부하 테스트", "무중단 배포", "쿼리 최적화", "모니터링", "웹 성능", "인증/인가");
    }

    @Test
    @DisplayName("칩 검색어는 검색 기록을 읽지 않는다")
    void doesNotReadSearchRecords() {
        SearchKeywordService service = new SearchKeywordService(searchKeywordRepository, Clock.systemUTC());

        service.findPopularKeywords();

        verifyNoInteractions(searchKeywordRepository);
    }

    @Test
    @DisplayName("칩 목록은 호출한 쪽에서 바꿀 수 없다")
    void returnsUnmodifiableKeywords() {
        SearchKeywordService service = new SearchKeywordService(searchKeywordRepository, Clock.systemUTC());

        List<PopularKeywordResponse> keywords = service.findPopularKeywords();

        assertThat(keywords).isUnmodifiable();
    }
}
