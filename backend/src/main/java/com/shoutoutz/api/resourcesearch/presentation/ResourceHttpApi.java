package com.shoutoutz.api.resourcesearch.presentation;

import com.shoutoutz.api.common.response.SliceMetaResponse;
import com.shoutoutz.api.common.response.SuccessResponse;
import com.shoutoutz.api.resourcesearch.application.explore.ExploreSearchService;
import com.shoutoutz.api.resourcesearch.application.keyword.SearchKeywordService;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceQueryService;
import com.shoutoutz.api.resourcesearch.presentation.dto.request.ResourceRecentRequest;
import com.shoutoutz.api.resourcesearch.presentation.dto.request.ResourceSearchMoreRequest;
import com.shoutoutz.api.resourcesearch.presentation.dto.request.ResourceSearchRequest;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.PopularKeywordResponse;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceCardResponse;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceDetailResponse;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceSearchMoreResponse;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceSearchResponse;
import com.shoutoutz.api.visitor.domain.VisitorKey;
import com.shoutoutz.api.visitor.presentation.Visitor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/resources")
@RequiredArgsConstructor
public class ResourceHttpApi {

    private final ExploreSearchService exploreSearchService;
    private final ResourceQueryService resourceQueryService;
    private final SearchKeywordService searchKeywordService;

    @GetMapping("/search")
    public ResponseEntity<SuccessResponse<ResourceSearchResponse>> search(
            @Valid @ModelAttribute ResourceSearchRequest request,
            @Visitor VisitorKey visitorKey
    ) {
        return ResponseEntity.ok(SuccessResponse.success(exploreSearchService.search(request, visitorKey)));
    }

    @GetMapping("/search/more")
    public ResponseEntity<SuccessResponse<List<ResourceCardResponse>>> searchMore(
            @Valid @ModelAttribute ResourceSearchMoreRequest request
    ) {
        ResourceSearchMoreResponse response = exploreSearchService.searchMore(request);
        SliceMetaResponse meta = new SliceMetaResponse(
                response.nextCursor(),
                response.nextCursor() != null,
                response.totalCount()
        );
        return ResponseEntity.ok(SuccessResponse.success(response.items(), meta));
    }

    @GetMapping("/recent")
    public ResponseEntity<SuccessResponse<List<ResourceCardResponse>>> findRecent(
            @Valid @ModelAttribute ResourceRecentRequest request
    ) {
        return ResponseEntity.ok(SuccessResponse.success(resourceQueryService.findRecent(request)));
    }

    @GetMapping("/{resourceId}")
    public ResponseEntity<SuccessResponse<ResourceDetailResponse>> findDetail(@PathVariable @Positive long resourceId) {
        return ResponseEntity.ok(SuccessResponse.success(resourceQueryService.findDetail(resourceId)));
    }

    @GetMapping("/popular-keywords")
    public ResponseEntity<SuccessResponse<List<PopularKeywordResponse>>> findPopularKeywords() {
        return ResponseEntity.ok(SuccessResponse.success(searchKeywordService.findPopularKeywords()));
    }
}
