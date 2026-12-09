package com.shoutoutz.api.resourcesearch.application.resource;

import com.shoutoutz.api.common.exception.custom.EntityNotFoundException;
import com.shoutoutz.api.resourcesearch.domain.ResourceSearchErrorCode;
import com.shoutoutz.api.resourcesearch.presentation.dto.request.ResourceRecentRequest;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceCardResponse;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceDetailResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ResourceQueryService {

    private final ResourceCardQueryRepository resourceCardQueryRepository;
    private final ResourceDetailQueryRepository resourceDetailQueryRepository;
    private final ResourceCardImageResolver resourceCardImageResolver;

    public List<ResourceCardResponse> findRecent(ResourceRecentRequest request) {
        List<ResourceCard> cards = resourceCardQueryRepository.findRecent(request.kind(), request.resolvedSize());
        ResourceCardImages images = resourceCardImageResolver.resolve(cards);
        return cards.stream()
                .map(card -> ResourceCardResponse.from(card, images))
                .toList();
    }

    public ResourceDetailResponse findDetail(long resourceId) {
        return resourceDetailQueryRepository.findById(resourceId)
                .map(detail -> ResourceDetailResponse.from(
                        detail,
                        resourceCardImageResolver.resolve(List.of(detail.card()))
                ))
                .orElseThrow(() -> new EntityNotFoundException(ResourceSearchErrorCode.RESOURCE_NOT_FOUND));
    }
}
