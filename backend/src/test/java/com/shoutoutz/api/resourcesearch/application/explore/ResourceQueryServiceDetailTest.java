package com.shoutoutz.api.resourcesearch.application.explore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.shoutoutz.api.common.exception.custom.EntityNotFoundException;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceCard;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceCardImageResolver;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceCardImages;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceDetail;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceDetailQueryRepository;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceExperience;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceLinkPreview;
import com.shoutoutz.api.resourcesearch.application.topic.ResourceTopicName;
import com.shoutoutz.api.resourcesearch.domain.ResourceSearchErrorCode;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceCardResponse;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceDetailResponse;
import com.shoutoutz.api.resourcesearch.presentation.dto.response.ResourceLinkPreviewResponse;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ResourceQueryServiceDetailTest {

    @Mock
    private ResourceDetailQueryRepository resourceDetailQueryRepository;

    @Mock
    private ResourceCardImageResolver resourceCardImageResolver;

    @InjectMocks
    private ResourceQueryService resourceQueryService;

    @Test
    @DisplayName("자료 상세를 응답으로 바꿔 준다")
    void findsDetail() {
        ResourceCard card = new ResourceCard(101L, "github-pr", "제목", "https://example.com", "소개", null, null,
                new ResourceCard.Team("페스타북", "festabook", 31L));
        given(resourceCardImageResolver.resolve(List.of(card))).willReturn(new ResourceCardImages(
                Map.of(31L, URI.create("https://cdn.example.com/media/project/31/thumbnail")), Map.of()));
        given(resourceDetailQueryRepository.findById(101L)).willReturn(Optional.of(new ResourceDetail(
                card, "problem_solving", new ResourceTopicName("concurrency", "동시성 제어/락"),
                List.of("배울 점"), List.of("Redis", "Redisson"), List.of(new ResourceExperience("문제", null, "해결", null, List.of("Redis"))),
                new ResourceLinkPreview("미리보기 제목", null, "https://example.com/og.png", "Example"))));

        ResourceDetailResponse response = resourceQueryService.findDetail(101L);

        assertThat(response.resourceId()).isEqualTo(101L);
        assertThat(response.contentType()).isEqualTo("problem_solving");
        assertThat(response.team()).isEqualTo(new ResourceCardResponse.Team(
                "페스타북", "festabook", 31L, "https://cdn.example.com/media/project/31/thumbnail"));
        assertThat(response.topic().topicId()).isEqualTo("concurrency");
        assertThat(response.keyPoints()).containsExactly("배울 점");
        assertThat(response.techTags()).containsExactly("Redis", "Redisson");
        assertThat(response.experiences()).singleElement()
                .satisfies(experience -> assertThat(experience.techs()).containsExactly("Redis"));
        assertThat(response.linkPreview()).isEqualTo(
                new ResourceLinkPreviewResponse("미리보기 제목", null, "https://example.com/og.png", "Example"));
    }

    @Test
    @DisplayName("없거나 삭제된 자료면 404 예외를 던진다")
    void throwsWhenMissing() {
        given(resourceDetailQueryRepository.findById(404L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> resourceQueryService.findDetail(404L))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(ResourceSearchErrorCode.RESOURCE_NOT_FOUND.getMessage());
    }
}
