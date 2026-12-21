package com.shoutoutz.api.resourcesearch.application.keyword;

import com.shoutoutz.api.resourcesearch.domain.SearchKeyword;
import com.shoutoutz.api.resourcesearch.domain.SearchKeywordRepository;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.PopularKeywordResponse;
import com.shoutoutz.api.visitor.domain.VisitorKey;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SearchKeywordService {

    /**
     * 검색창 아래 칩. 프론트 ExploreHero 의 suggestions 와 같은 목록이며, 서버가 뜰 때 임베딩을 미리 캐시에 담는다.
     */
    public static final List<String> SUGGESTED_KEYWORDS = List.of(
            "LLM", "동시성", "부하 테스트", "무중단 배포", "쿼리 최적화", "모니터링", "웹 성능", "인증/인가");

    private static final List<PopularKeywordResponse> POPULAR_KEYWORDS = SUGGESTED_KEYWORDS.stream()
            .map(PopularKeywordResponse::new)
            .toList();
    private static final ZoneId SEARCH_DATE_ZONE = ZoneId.of("Asia/Seoul");
    private static final int RAW_RETENTION_DAYS = 7;

    private final SearchKeywordRepository searchKeywordRepository;
    private final Clock clock;

    public void record(SearchKeyword keyword, VisitorKey visitorKey) {
        Instant searchedAt = clock.instant();
        LocalDate searchedOn = LocalDate.ofInstant(searchedAt, SEARCH_DATE_ZONE);
        searchKeywordRepository.record(keyword, visitorKey, searchedOn, searchedAt);
    }

    public void archiveExpired() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), SEARCH_DATE_ZONE);
        searchKeywordRepository.archiveBefore(today.minusDays(RAW_RETENTION_DAYS - 1));
    }

    public List<PopularKeywordResponse> findPopularKeywords() {
        return POPULAR_KEYWORDS;
    }
}
