package com.shoutoutz.api.project.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shoutoutz.api.cohort.domain.Cohort;
import com.shoutoutz.api.cohort.domain.CohortErrorCode;
import com.shoutoutz.api.cohort.domain.InvalidCohortException;
import com.shoutoutz.api.auth.domain.OAuthAccount;
import com.shoutoutz.api.auth.domain.OAuthAccountRepository;
import com.shoutoutz.api.auth.domain.OAuthProvider;
import com.shoutoutz.api.common.embedding.EmbeddingException;
import com.shoutoutz.api.common.exception.custom.ConflictException;
import com.shoutoutz.api.common.exception.custom.DuplicateEntityException;
import com.shoutoutz.api.common.exception.custom.DomainValidationException;
import com.shoutoutz.api.common.exception.custom.EntityNotFoundException;
import com.shoutoutz.api.common.exception.custom.ServiceUnavailableException;
import com.shoutoutz.api.media.application.MediaUrlResolver;
import com.shoutoutz.api.media.domain.MediaMetadata;
import com.shoutoutz.api.media.domain.MediaMetadataRepository;
import com.shoutoutz.api.media.domain.MediaPurpose;
import com.shoutoutz.api.media.domain.MediaStatus;
import com.shoutoutz.api.media.infrastructure.s3.MediaVariant;
import com.shoutoutz.api.project.application.dto.UserProjectResult;
import com.shoutoutz.api.project.application.dto.UserProjectItem;
import com.shoutoutz.api.project.domain.ApprovalStatus;
import com.shoutoutz.api.project.domain.BlogSourceRepository;
import com.shoutoutz.api.project.domain.DeletedProject;
import com.shoutoutz.api.project.domain.DeletionType;
import com.shoutoutz.api.project.domain.GithubRepositoryUrl;
import com.shoutoutz.api.project.domain.Project;
import com.shoutoutz.api.project.domain.ProjectApprovalHistory;
import com.shoutoutz.api.project.domain.ProjectApprovalHistoryRepository;
import com.shoutoutz.api.project.domain.KeywordCandidate;
import com.shoutoutz.api.project.domain.NormalizedKeyword;
import com.shoutoutz.api.project.domain.ProjectCursor;
import com.shoutoutz.api.project.domain.ProjectDeletion;
import com.shoutoutz.api.project.domain.ProjectDeletionRepository;
import com.shoutoutz.api.project.domain.ProjectDetail;
import com.shoutoutz.api.project.domain.ProjectErrorCode;
import com.shoutoutz.api.project.domain.ProjectFilterCondition;
import com.shoutoutz.api.project.domain.ProjectFilterOptions;
import com.shoutoutz.api.project.domain.ProjectFilterOptions.CohortCount;
import com.shoutoutz.api.project.domain.ProjectFilterOptions.TechTagCount;
import com.shoutoutz.api.project.domain.ProjectMemberProfile;
import com.shoutoutz.api.project.domain.ProjectPage;
import com.shoutoutz.api.project.domain.ProjectRepository;
import com.shoutoutz.api.project.domain.ProjectSearchCondition;
import com.shoutoutz.api.project.domain.ProjectSort;
import com.shoutoutz.api.project.domain.ProjectSummary;
import com.shoutoutz.api.project.domain.RestorableProject;
import com.shoutoutz.api.project.domain.RestoredProject;
import com.shoutoutz.api.project.domain.ProjectTechTag;
import com.shoutoutz.api.project.domain.PublicProjectName;
import com.shoutoutz.api.project.domain.TopicAliases;
import com.shoutoutz.api.project.domain.ServiceStatus;
import com.shoutoutz.api.user.domain.profile.Track;
import com.shoutoutz.api.project.domain.Slug;
import com.shoutoutz.api.project.domain.TeamBlogUrls;
import com.shoutoutz.api.project.domain.TeamName;
import com.shoutoutz.api.project.domain.Title;
import com.shoutoutz.api.project.domain.exception.InvalidDescriptionMediaException;
import com.shoutoutz.api.project.domain.exception.InvalidProjectCursorException;
import com.shoutoutz.api.project.domain.exception.InvalidProjectMemberException;
import com.shoutoutz.api.project.domain.exception.InvalidTechTagException;
import com.shoutoutz.api.project.domain.exception.InvalidLogoException;
import com.shoutoutz.api.project.domain.exception.InvalidThumbnailException;
import com.shoutoutz.api.project.domain.exception.ProjectRegistrationForbiddenException;
import com.shoutoutz.api.project.presentation.dto.request.ProjectCreateRequest;
import com.shoutoutz.api.projectresource.application.ProjectResourceLinkRepository;
import com.shoutoutz.api.projectresource.application.ProjectResourceQueryRepository;
import com.shoutoutz.api.projectresource.domain.ResourceTopic;
import com.shoutoutz.api.resourcesearch.application.search.ResourceSearchService;
import com.shoutoutz.api.resourcesearch.application.search.SearchHit;
import com.shoutoutz.api.resourcesearch.domain.ResourceSearchErrorCode;
import com.shoutoutz.api.resourcesearch.domain.ResourceTrack;
import com.shoutoutz.api.project.presentation.dto.request.ProjectFilterOptionsRequest;
import com.shoutoutz.api.project.presentation.dto.request.ProjectFindAllRequest;
import com.shoutoutz.api.project.presentation.dto.request.ProjectUpdateRequest;
import com.shoutoutz.api.project.presentation.dto.request.UserProjectFindRequest;
import com.shoutoutz.api.project.presentation.dto.response.ProjectCreateResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectDetailResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectFilterOptionsResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectFindAllResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectUpdateResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectMemberProfileResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectTechTagResponse;
import com.shoutoutz.api.techtag.domain.TechTag;
import com.shoutoutz.api.techtag.domain.TechTagRepository;
import com.shoutoutz.api.user.domain.account.User;
import com.shoutoutz.api.user.domain.account.UserErrorCode;
import com.shoutoutz.api.user.domain.account.UserRepository;
import com.shoutoutz.api.user.domain.account.UserRole;
import com.shoutoutz.api.user.domain.account.UserStatus;
import com.shoutoutz.api.user.application.UserAvatarUrlResolver;
import com.shoutoutz.api.user.domain.profile.UserProfile;
import com.shoutoutz.api.user.domain.profile.UserProfileRepository;
import com.shoutoutz.api.user.domain.profile.UserType;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class ProjectServiceTest {

    private static final long REGISTERED_BY = 7L;
    private static final long MEMBER_ID = 8L;
    private static final long OTHER_USER_ID = 9L;
    private static final long PROJECT_ID = 100L;
    private static final String SLUG = "loop";
    private static final String MEMBER_HANDLE = "@zzaekkii";
    private static final String DESCRIPTION = "## 문제";
    private static final long THUMBNAIL_ID = 12L;
    private static final long LOGO_ID = 14L;
    private static final List<Long> TECH_TAG_IDS = List.of(1L, 2L);
    private static final GithubRepositoryUrl GITHUB_REPOSITORY_URL =
            new GithubRepositoryUrl("https://github.com/woowacourse-teams/2026-loop");
    private static final Instant NOW = Instant.parse("2026-09-10T00:00:00Z");

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private ProjectSlugResolver projectSlugResolver;

    @Mock
    private TechTagRepository techTagRepository;

    @Mock
    private MediaMetadataRepository mediaMetadataRepository;

    @Mock
    private UserProfileRepository userProfileRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProjectApprovalHistoryRepository projectApprovalHistoryRepository;

    @Mock
    private ProjectDeletionRepository projectDeletionRepository;

    @Mock
    private UserProjectQueryRepository userProjectQueryRepository;

    @Mock
    private MediaUrlResolver mediaUrlResolver;

    @Mock
    private OAuthAccountRepository oauthAccountRepository;

    @Mock
    private BlogSourceRepository blogSourceRepository;

    @Mock
    private ProjectResourceQueryRepository projectResourceQueryRepository;

    @Mock
    private ProjectResourceLinkRepository projectResourceLinkRepository;

    @Mock
    private ResourceSearchService resourceSearchService;

    private final TopicAliases topicAliases = TopicAliases.of(
            Map.of(
                    "concurrency", List.of("동시성 제어/락", "동시성"),
                    "cache", List.of("redis")
            ),
            Set.of("concurrency", "cache")
    );

    private ProjectService projectService;

    @BeforeEach
    void setUp() {
        projectService = new ProjectService(
                projectRepository,
                projectSlugResolver,
                techTagRepository,
                mediaMetadataRepository,
                userProfileRepository,
                userRepository,
                projectApprovalHistoryRepository,
                projectDeletionRepository,
                userProjectQueryRepository,
                mediaUrlResolver,
                new UserAvatarUrlResolver(mediaUrlResolver, oauthAccountRepository),
                blogSourceRepository,
                topicAliases,
                projectResourceQueryRepository,
                projectResourceLinkRepository,
                resourceSearchService,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        lenient().when(projectSlugResolver.resolveId(SLUG)).thenReturn(PROJECT_ID);
    }

    @Test
    @DisplayName("프로젝트를 삭제하면 같은 시각으로 삭제하고 복구 기한이 담긴 삭제 이력을 남긴다.")
    void deleteSoftDeletesProjectAndSavesDeletionHistory() {
        DeletedProject deletedProject = new DeletedProject(PROJECT_ID, "moamoa", "모아모아");
        when(projectRepository.softDelete(PROJECT_ID, REGISTERED_BY, NOW)).thenReturn(Optional.of(deletedProject));
        when(projectDeletionRepository.save(any(ProjectDeletion.class))).thenAnswer(answer -> answer.getArgument(0));

        ProjectDeletion deletion = projectService.delete(SLUG, REGISTERED_BY);

        ArgumentCaptor<ProjectDeletion> captor = ArgumentCaptor.forClass(ProjectDeletion.class);
        verify(projectDeletionRepository).save(captor.capture());
        ProjectDeletion saved = captor.getValue();
        assertThat(saved.getProjectId()).isEqualTo(PROJECT_ID);
        assertThat(saved.getProjectSlug()).isEqualTo("moamoa");
        assertThat(saved.getProjectTitle()).isEqualTo("모아모아");
        assertThat(saved.getDeletedBy()).isEqualTo(REGISTERED_BY);
        assertThat(saved.getDeletionType()).isEqualTo(DeletionType.SELF_DELETE);
        assertThat(saved.getDeletedAt()).isEqualTo(NOW);
        assertThat(saved.getRestoreDeadlineAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
        assertThat(deletion.getDeletedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("삭제할 프로젝트가 없으면 삭제 이력을 남기지 않고 프로젝트를 찾을 수 없다고 응답한다.")
    void deleteThrowsNotFoundWhenNothingDeleted() {
        when(projectRepository.softDelete(PROJECT_ID, REGISTERED_BY, NOW)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.delete(SLUG, REGISTERED_BY))
                .isInstanceOfSatisfying(EntityNotFoundException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND));
        verifyNoInteractions(projectDeletionRepository);
    }

    @Test
    @DisplayName("복구 기한 안에 복구하면 프로젝트를 되살리고 삭제 이력에 복구 사실을 남긴다.")
    void restoreRestoresProjectAndMarksDeletionRestored() {
        RestorableProject restorable = new RestorableProject(5L, NOW.plusSeconds(1));
        when(projectRepository.findRestorable(PROJECT_ID, REGISTERED_BY)).thenReturn(Optional.of(restorable));
        when(projectRepository.restore(PROJECT_ID, NOW)).thenReturn(Optional.of(ApprovalStatus.APPROVED));

        RestoredProject restored = projectService.restore(SLUG, REGISTERED_BY);

        assertThat(restored).isEqualTo(new RestoredProject(SLUG, ApprovalStatus.APPROVED, NOW));
        verify(projectDeletionRepository).markRestored(5L, REGISTERED_BY, NOW);
    }

    @Test
    @DisplayName("복구 기한과 같은 시각에는 복구할 수 있다.")
    void restoreSucceedsAtRestoreDeadline() {
        RestorableProject restorable = new RestorableProject(5L, NOW);
        when(projectRepository.findRestorable(PROJECT_ID, REGISTERED_BY)).thenReturn(Optional.of(restorable));
        when(projectRepository.restore(PROJECT_ID, NOW)).thenReturn(Optional.of(ApprovalStatus.PENDING));

        assertThat(projectService.restore(SLUG, REGISTERED_BY).approvalStatus()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("복구 기한이 지나면 아무것도 바꾸지 않고 복구할 수 없다고 응답한다.")
    void restoreThrowsConflictAfterRestoreDeadline() {
        RestorableProject restorable = new RestorableProject(5L, NOW.minusSeconds(1));
        when(projectRepository.findRestorable(PROJECT_ID, REGISTERED_BY)).thenReturn(Optional.of(restorable));

        assertThatThrownBy(() -> projectService.restore(SLUG, REGISTERED_BY))
                .isInstanceOfSatisfying(ConflictException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_RESTORE_DEADLINE_EXPIRED));
        verify(projectRepository, never()).restore(anyLong(), any());
        verifyNoInteractions(projectDeletionRepository);
    }

    @Test
    @DisplayName("복구할 프로젝트가 없으면 프로젝트를 찾을 수 없다고 응답한다.")
    void restoreThrowsNotFoundWhenNoRestorableProject() {
        when(projectRepository.findRestorable(PROJECT_ID, REGISTERED_BY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.restore(SLUG, REGISTERED_BY))
                .isInstanceOfSatisfying(EntityNotFoundException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND));
        verifyNoInteractions(projectDeletionRepository);
    }

    @Test
    @DisplayName("조회한 뒤 다른 요청이 먼저 복구해 버리면 이력을 남기지 않고 프로젝트를 찾을 수 없다고 응답한다.")
    void restoreThrowsNotFoundWhenAlreadyRestoredByAnotherRequest() {
        RestorableProject restorable = new RestorableProject(5L, NOW.plusSeconds(1));
        when(projectRepository.findRestorable(PROJECT_ID, REGISTERED_BY)).thenReturn(Optional.of(restorable));
        when(projectRepository.restore(PROJECT_ID, NOW)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.restore(SLUG, REGISTERED_BY))
                .isInstanceOfSatisfying(EntityNotFoundException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND));
        verifyNoInteractions(projectDeletionRepository);
    }

    @Test
    @DisplayName("검증을 통과하면 요청한 팀원만 입력 순서대로 프로젝트에 저장한다.")
    void createsProject() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(false);
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        when(mediaMetadataRepository.findById(THUMBNAIL_ID))
                .thenReturn(Optional.of(thumbnail(REGISTERED_BY, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.READY)));
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        ProjectCreateResponse result = projectService.create(REGISTERED_BY, request(6, THUMBNAIL_ID, TECH_TAG_IDS));

        assertThat(result.slug()).isEqualTo("loop");

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> memberIdsCaptor = ArgumentCaptor.forClass(List.class);
        verify(projectRepository).save(projectCaptor.capture(), eq(TECH_TAG_IDS), memberIdsCaptor.capture());
        assertThat(projectCaptor.getValue().getRegisteredBy()).isEqualTo(REGISTERED_BY);
        assertThat(projectCaptor.getValue().getServiceStatus()).isEqualTo(ServiceStatus.OPERATING);
        assertThat(memberIdsCaptor.getValue()).containsExactly(MEMBER_ID);

        ArgumentCaptor<ProjectApprovalHistory> historyCaptor =
                ArgumentCaptor.forClass(ProjectApprovalHistory.class);
        verify(projectApprovalHistoryRepository).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getProjectId()).isEqualTo(100L);
        assertThat(historyCaptor.getValue().getFromStatus()).isNull();
        assertThat(historyCaptor.getValue().getToStatus()).isEqualTo(ApprovalStatus.PENDING);
        verify(blogSourceRepository).syncServiceInputs(100L, TeamBlogUrls.empty());
    }

    @Test
    @DisplayName("팀 블로그 주소를 보내면 정규화하고 중복을 합친 목록을 블로그 원천 등록부에 맞춘다.")
    void createsProjectWithTeamBlogUrls() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(false);
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        when(mediaMetadataRepository.findById(THUMBNAIL_ID))
                .thenReturn(Optional.of(thumbnail(REGISTERED_BY, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.READY)));
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY, withTeamBlogUrls(
                request(6, THUMBNAIL_ID, TECH_TAG_IDS),
                List.of("https://Velog.io/@loop/", "https://velog.io/@loop", "https://loop.tistory.com")
        ));

        verify(blogSourceRepository).syncServiceInputs(
                100L,
                TeamBlogUrls.of(List.of("https://velog.io/@loop", "https://loop.tistory.com"))
        );
    }

    @Test
    @DisplayName("등록하면 같은 레포 주소로 넣어 둔 팀 블로그를 먼저 이어 붙인 뒤 폼의 팀 블로그 주소를 맞춘다.")
    void attachesUnregisteredTeamBlogsBeforeSyncingInputsOnCreate() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(false);
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        when(mediaMetadataRepository.findById(THUMBNAIL_ID))
                .thenReturn(Optional.of(thumbnail(REGISTERED_BY, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.READY)));
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY, request(6, THUMBNAIL_ID, TECH_TAG_IDS));

        InOrder inOrder = inOrder(blogSourceRepository);
        inOrder.verify(blogSourceRepository).attachUnregistered(100L, GITHUB_REPOSITORY_URL);
        inOrder.verify(blogSourceRepository).syncServiceInputs(100L, TeamBlogUrls.empty());
    }

    @Test
    @DisplayName("등록하면 팀 블로그 등록부를 맞춘 뒤 수집한 기술 자료와 전체 경험 카드를 프로젝트에 잇는다.")
    void linksCollectedResourcesAfterSyncingTeamBlogsOnCreate() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(false);
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        when(mediaMetadataRepository.findById(THUMBNAIL_ID))
                .thenReturn(Optional.of(thumbnail(REGISTERED_BY, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.READY)));
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY, request(6, THUMBNAIL_ID, TECH_TAG_IDS));

        InOrder inOrder = inOrder(blogSourceRepository, projectResourceLinkRepository);
        inOrder.verify(blogSourceRepository).syncServiceInputs(100L, TeamBlogUrls.empty());
        inOrder.verify(projectResourceLinkRepository).link(100L, GITHUB_REPOSITORY_URL);
        verify(projectResourceLinkRepository, never()).unlink(anyLong(), any());
    }

    @Test
    @DisplayName("배포 URL이 있어도 요청한 서비스 상태가 종료면 종료 상태로 저장한다.")
    void createsProjectWithRequestedServiceStatus() {
        givenValidProjectExceptMembers();
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY,
                request(6, null, TECH_TAG_IDS, List.of(MEMBER_HANDLE), DESCRIPTION, ServiceStatus.CLOSED));

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).save(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getValue().getServiceStatus()).isEqualTo(ServiceStatus.CLOSED);
    }

    @Test
    @DisplayName("등록자를 포함한 팀원 요청을 거절하지 않고 요청 순서대로 저장한다.")
    void acceptsRegistrantAsMemberAndKeepsRequestOrder() {
        givenValidProjectExceptMembers();
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        givenMember("@dhyepark", REGISTERED_BY, UserType.WOOWACOURSE_CREW);
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY, request(List.of(MEMBER_HANDLE, "@dhyepark")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> memberIdsCaptor = ArgumentCaptor.forClass(List.class);
        verify(projectRepository).save(any(Project.class), eq(TECH_TAG_IDS), memberIdsCaptor.capture());
        assertThat(memberIdsCaptor.getValue()).containsExactly(MEMBER_ID, REGISTERED_BY);
    }

    @Test
    @DisplayName("정의되지 않은 기수면 조회 없이 400을 던진다.")
    void rejectsUndefinedCohort() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);

        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request(99, null, TECH_TAG_IDS)))
                .isInstanceOfSatisfying(InvalidCohortException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(CohortErrorCode.INVALID_COHORT));

        verifyNoInteractions(projectRepository, techTagRepository, mediaMetadataRepository);
    }

    @Test
    @DisplayName("이미 등록된 리포지토리면 409를 던지고, 주소 중복은 검사하지 않는다.")
    void rejectsDuplicateGithubRepository() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsByGithubRepositoryUrl(GITHUB_REPOSITORY_URL)).thenReturn(true);

        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request(6, null, TECH_TAG_IDS)))
                .isInstanceOfSatisfying(DuplicateEntityException.class, error -> assertThat(error.getErrorCode())
                        .isEqualTo(ProjectErrorCode.PROJECT_DUPLICATE_GITHUB_REPOSITORY));

        verify(projectRepository, never()).existsBySlug(any());
        verify(projectRepository, never()).save(any(), anyList(), anyList());
    }

    @Test
    @DisplayName("리포지토리는 달라도 이름이 같아 주소가 겹치면 409를 던지고 저장하지 않는다.")
    void rejectsDuplicateSlug() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(true);

        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request(6, null, TECH_TAG_IDS)))
                .isInstanceOfSatisfying(DuplicateEntityException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_DUPLICATE_SLUG));

        verify(projectRepository, never()).save(any(), anyList(), anyList());
    }

    @Test
    @DisplayName("기술 태그 id가 중복되면 태그를 조회하지 않고 400을 던진다.")
    void rejectsDuplicateTechTags() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(false);

        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request(6, null, List.of(1L, 1L))))
                .isInstanceOfSatisfying(InvalidTechTagException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_DUPLICATE_TECH_TAG));

        verifyNoInteractions(techTagRepository);
    }

    @Test
    @DisplayName("없거나 비활성인 기술 태그가 섞여 있으면 400을 던진다.")
    void rejectsUnselectableTechTags() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(false);
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L));

        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request(6, null, TECH_TAG_IDS)))
                .isInstanceOfSatisfying(InvalidTechTagException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_INVALID_TECH_TAG));
    }

    @Test
    @DisplayName("썸네일을 입력하지 않으면 미디어를 조회하지 않는다.")
    void skipsThumbnailValidationWhenAbsent() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(false);
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY, request(6, null, TECH_TAG_IDS));

        verifyNoInteractions(mediaMetadataRepository);
    }

    @Test
    @DisplayName("없는 이미지를 썸네일로 쓰면 400을 던진다.")
    void rejectsMissingThumbnail() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenValidSlugAndTags();
        when(mediaMetadataRepository.findById(THUMBNAIL_ID)).thenReturn(Optional.empty());

        assertInvalidThumbnail(ProjectErrorCode.PROJECT_INVALID_THUMBNAIL);
    }

    @Test
    @DisplayName("다른 사용자의 이미지를 썸네일로 쓰면 없는 이미지와 같은 400을 던진다.")
    void rejectsOthersThumbnail() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenValidSlugAndTags();
        when(mediaMetadataRepository.findById(THUMBNAIL_ID))
                .thenReturn(Optional.of(thumbnail(99L, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.READY)));

        assertInvalidThumbnail(ProjectErrorCode.PROJECT_INVALID_THUMBNAIL);
    }

    @Test
    @DisplayName("썸네일 용도가 아닌 이미지를 쓰면 400을 던진다.")
    void rejectsNonThumbnailPurpose() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenValidSlugAndTags();
        when(mediaMetadataRepository.findById(THUMBNAIL_ID))
                .thenReturn(Optional.of(thumbnail(REGISTERED_BY, MediaPurpose.FEED_CONTENT, MediaStatus.READY)));

        assertInvalidThumbnail(ProjectErrorCode.PROJECT_INVALID_THUMBNAIL);
    }

    @Test
    @DisplayName("처리가 끝나지 않은 썸네일이면 처리 중 400을 던진다.")
    void rejectsThumbnailNotReady() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenValidSlugAndTags();
        when(mediaMetadataRepository.findById(THUMBNAIL_ID))
                .thenReturn(Optional.of(thumbnail(REGISTERED_BY, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.PROCESSING)));

        assertInvalidThumbnail(ProjectErrorCode.PROJECT_THUMBNAIL_NOT_READY);
    }

    @Test
    @DisplayName("본인이 올린 처리 완료 로고를 보내면 프로젝트에 로고를 저장한다.")
    void createsProjectWithLogo() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        givenValidSlugAndTags();
        when(mediaMetadataRepository.findById(LOGO_ID))
                .thenReturn(Optional.of(media(LOGO_ID, REGISTERED_BY, MediaPurpose.PROJECT_LOGO, MediaStatus.READY)));
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY, withLogo(request(6, null, TECH_TAG_IDS), LOGO_ID));

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).save(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getValue().getLogoMediaId()).isEqualTo(LOGO_ID);
        assertThat(projectCaptor.getValue().getThumbnailMediaId()).isNull();
    }

    @Test
    @DisplayName("로고 용도가 아니거나 다른 사용자의 이미지를 로고로 쓰면 400을 던진다.")
    void rejectsInvalidLogo() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenValidSlugAndTags();
        when(mediaMetadataRepository.findById(THUMBNAIL_ID))
                .thenReturn(Optional.of(thumbnail(REGISTERED_BY, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.READY)));
        when(mediaMetadataRepository.findById(LOGO_ID))
                .thenReturn(Optional.of(media(LOGO_ID, REGISTERED_BY, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.READY)));

        assertInvalidLogo(withLogo(request(6, THUMBNAIL_ID, TECH_TAG_IDS), LOGO_ID), ProjectErrorCode.PROJECT_INVALID_LOGO);

        when(mediaMetadataRepository.findById(LOGO_ID))
                .thenReturn(Optional.of(media(LOGO_ID, 99L, MediaPurpose.PROJECT_LOGO, MediaStatus.READY)));

        assertInvalidLogo(withLogo(request(6, THUMBNAIL_ID, TECH_TAG_IDS), LOGO_ID), ProjectErrorCode.PROJECT_INVALID_LOGO);
    }

    @Test
    @DisplayName("처리가 끝나지 않은 로고면 처리 중 400을 던진다.")
    void rejectsLogoNotReady() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenValidSlugAndTags();
        when(mediaMetadataRepository.findById(LOGO_ID))
                .thenReturn(Optional.of(media(LOGO_ID, REGISTERED_BY, MediaPurpose.PROJECT_LOGO, MediaStatus.PROCESSING)));

        assertInvalidLogo(withLogo(request(6, null, TECH_TAG_IDS), LOGO_ID), ProjectErrorCode.PROJECT_LOGO_NOT_READY);
    }

    @Test
    @DisplayName("코치도 프로젝트를 등록할 수 있다.")
    void createsProjectByCoach() {
        givenRegistrant(UserType.WOOWACOURSE_COACH);
        givenValidSlugAndTags();
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        ProjectCreateResponse result = projectService.create(REGISTERED_BY, request(6, null, TECH_TAG_IDS));

        assertThat(result.slug()).isEqualTo("loop");
    }

    @Test
    @DisplayName("크루나 코치가 아닌 사용자가 등록하면 다른 검증 없이 403을 던진다.")
    void rejectsGeneralUser() {
        givenRegistrant(UserType.GENERAL);

        assertRegistrationForbidden();
    }

    @Test
    @DisplayName("등록자의 프로필이 없으면 403을 던진다.")
    void rejectsRegistrantWithoutProfile() {
        when(userProfileRepository.findByUserId(REGISTERED_BY)).thenReturn(Optional.empty());

        assertRegistrationForbidden();
    }

    @Test
    @DisplayName("팀원은 입력한 순서대로 저장되고, 코치도 팀원이 될 수 있다.")
    void keepsMemberOrderAndAcceptsCoach() {
        givenValidProjectExceptMembers();
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        givenMember("@coach-jack", 9L, UserType.WOOWACOURSE_COACH);
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY, request(List.of("@coach-jack", MEMBER_HANDLE)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> memberIdsCaptor = ArgumentCaptor.forClass(List.class);
        verify(projectRepository).save(any(Project.class), eq(TECH_TAG_IDS), memberIdsCaptor.capture());
        assertThat(memberIdsCaptor.getValue()).containsExactly(9L, MEMBER_ID);
    }

    @Test
    @DisplayName("대소문자만 다른 handle 로 같은 사용자를 두 번 넣으면 400을 던진다.")
    void rejectsDuplicateMemberIgnoringCase() {
        givenValidProjectExceptMembers();
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        givenMemberAccount("@ZzaeKKii", MEMBER_ID, UserStatus.ACTIVE);

        assertInvalidMember(List.of(MEMBER_HANDLE, "@ZzaeKKii"), ProjectErrorCode.PROJECT_DUPLICATE_MEMBER);
    }

    @Test
    @DisplayName("존재하지 않는 사용자를 팀원으로 넣으면 400을 던진다.")
    void rejectsUnknownMember() {
        givenValidProjectExceptMembers();
        when(userRepository.findByHandle(MEMBER_HANDLE)).thenReturn(Optional.empty());

        assertInvalidMember(List.of(MEMBER_HANDLE), ProjectErrorCode.PROJECT_INVALID_MEMBER);
    }

    @Test
    @DisplayName("활동 중이 아닌 사용자를 팀원으로 넣으면 400을 던진다.")
    void rejectsInactiveMember() {
        givenValidProjectExceptMembers();
        givenMemberAccount(MEMBER_HANDLE, MEMBER_ID, UserStatus.BANNED);

        assertInvalidMember(List.of(MEMBER_HANDLE), ProjectErrorCode.PROJECT_INVALID_MEMBER);
    }

    @Test
    @DisplayName("크루나 코치가 아닌 사용자를 팀원으로 넣으면 400을 던진다.")
    void rejectsGeneralMember() {
        givenValidProjectExceptMembers();
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.GENERAL);

        assertInvalidMember(List.of(MEMBER_HANDLE), ProjectErrorCode.PROJECT_INVALID_MEMBER);
    }

    @Test
    @DisplayName("본문이 참조한 이미지가 모두 등록자가 올린 처리 완료 본문 이미지면 등록한다. 같은 이미지는 한 번만 조회한다.")
    void acceptsOwnReadyDescriptionMedia() {
        givenValidProjectExceptMembers();
        givenMember(MEMBER_HANDLE, MEMBER_ID, UserType.WOOWACOURSE_CREW);
        when(mediaMetadataRepository.findById(21L))
                .thenReturn(Optional.of(media(21L, REGISTERED_BY, MediaPurpose.PROJECT_DESCRIPTION, MediaStatus.READY)));
        when(mediaMetadataRepository.findById(22L))
                .thenReturn(Optional.of(media(22L, REGISTERED_BY, MediaPurpose.PROJECT_DESCRIPTION, MediaStatus.READY)));
        when(projectRepository.save(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), 100L));

        projectService.create(REGISTERED_BY, requestWithDescription(
                "## 화면\n![목록](media://21)\n![상세](media://22)\n![목록 확대](media://21)"));

        verify(mediaMetadataRepository, times(1)).findById(21L);
        verify(projectRepository).save(any(Project.class), eq(TECH_TAG_IDS), anyList());
    }

    @Test
    @DisplayName("본문이 없는 이미지를 참조하면 400을 던진다.")
    void rejectsMissingDescriptionMedia() {
        givenValidProjectExceptMembers();
        when(mediaMetadataRepository.findById(21L)).thenReturn(Optional.empty());

        assertInvalidDescriptionMedia("![화면](media://21)", ProjectErrorCode.PROJECT_INVALID_DESCRIPTION_MEDIA);
    }

    @Test
    @DisplayName("본문 이미지가 media 참조가 아니면 외부 URL을 저장하지 않는다.")
    void rejectsUnsupportedDescriptionImageReference() {
        givenValidProjectExceptMembers();
        String descriptionMd = "![외부 이미지](https://external.example.com/image.png)";
        when(mediaUrlResolver.containsUnsupportedDescriptionImageReference(descriptionMd)).thenReturn(true);

        assertInvalidDescriptionMedia(descriptionMd, ProjectErrorCode.PROJECT_INVALID_DESCRIPTION_MEDIA);
    }

    @Test
    @DisplayName("본문이 다른 사용자의 이미지를 참조하면 없는 이미지와 같은 400을 던진다.")
    void rejectsOthersDescriptionMedia() {
        givenValidProjectExceptMembers();
        when(mediaMetadataRepository.findById(21L))
                .thenReturn(Optional.of(media(21L, 99L, MediaPurpose.PROJECT_DESCRIPTION, MediaStatus.READY)));

        assertInvalidDescriptionMedia("![화면](media://21)", ProjectErrorCode.PROJECT_INVALID_DESCRIPTION_MEDIA);
    }

    @Test
    @DisplayName("본문이 본문 용도가 아닌 이미지를 참조하면 400을 던진다.")
    void rejectsNonDescriptionPurposeMedia() {
        givenValidProjectExceptMembers();
        when(mediaMetadataRepository.findById(21L))
                .thenReturn(Optional.of(media(21L, REGISTERED_BY, MediaPurpose.PROJECT_THUMBNAIL, MediaStatus.READY)));

        assertInvalidDescriptionMedia("![화면](media://21)", ProjectErrorCode.PROJECT_INVALID_DESCRIPTION_MEDIA);
    }

    @Test
    @DisplayName("본문이 처리가 끝나지 않은 이미지를 참조하면 처리 중 400을 던진다.")
    void rejectsDescriptionMediaNotReady() {
        givenValidProjectExceptMembers();
        when(mediaMetadataRepository.findById(21L))
                .thenReturn(Optional.of(media(21L, REGISTERED_BY, MediaPurpose.PROJECT_DESCRIPTION, MediaStatus.PROCESSING)));

        assertInvalidDescriptionMedia("![화면](media://21)", ProjectErrorCode.PROJECT_DESCRIPTION_MEDIA_NOT_READY);
    }

    @Test
    @DisplayName("목록 요청의 검색어, 필터, 기술 주제, 정렬, 조회 개수, 커서를 정리해 조회 조건으로 넘긴다.")
    void findsProjectsWithResolvedCondition() {
        ProjectCursor cursor = ProjectCursor.popular(3L, NOW, 50L);
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        projectService.findAll(new ProjectFindAllRequest(
                " 모아 ", List.of(7, 6, 7), List.of(2L, 1L, 2L), " concurrency ", "POPULAR", 20, ProjectCursorCodec.encode(cursor)));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue()).isEqualTo(new ProjectSearchCondition(
                "모아", List.of(7, 6), List.of(2L, 1L), "concurrency", ProjectSort.POPULAR, 20, cursor));
        verify(projectRepository, never()).findPublicProjectNames();
    }

    @Test
    @DisplayName("검색어가 공개 프로젝트 이름과 대소문자, 공백, 구두점을 빼고 같으면 검색어 대신 그 프로젝트들만 조회한다.")
    void findsOnlyProjectsWhoseTitleEqualsKeyword() {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of(
                new PublicProjectName(1L, "Rilog.", "p1", "https://github.com/woowacourse-teams/2026-p1"),
                new PublicProjectName(2L, "Rilog 블로그", "p2", "https://github.com/woowacourse-teams/2026-p2"),
                new PublicProjectName(3L, "rilog", "p3", "https://github.com/woowacourse-teams/2026-p3")
        ));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        projectService.findAll(new ProjectFindAllRequest(" RILOG ", List.of(8), null, null, null, null, null));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue()).isEqualTo(new ProjectSearchCondition(
                null, List.of(8), List.of(), null, ProjectSort.LATEST, 8, null, List.of(1L, 3L)));
    }

    @Test
    @DisplayName("검색어가 연도 접두사를 뗀 저장소 이름과 같으면 그 프로젝트만 조회한다.")
    void findsOnlyProjectWhoseRepositoryNameEqualsKeyword() {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of(
                new PublicProjectName(13L, "히어릿", "hearit", "https://github.com/woowacourse-teams/2025-hearit"),
                new PublicProjectName(14L, "히어로", "hero", "https://github.com/woowacourse-teams/2025-hero")
        ));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        projectService.findAll(new ProjectFindAllRequest("hearit", null, null, null, "RELEVANCE", null, null));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue().projectIds()).containsExactly(13L);
        verifyNoInteractions(resourceSearchService);
    }

    @Test
    @DisplayName("이름도 기술 주제도 아니면 이름에 든 프로젝트, 자료 검색 순서의 프로젝트, 나머지 글자 일치 프로젝트 순으로 골라 조회한다.")
    void findsDirectSearchProjectsWhenKeywordIsNeitherTitleNorTopic() {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of(new PublicProjectName(1L, "Rilog.", "p1", "https://github.com/woowacourse-teams/2026-p1")));
        when(resourceSearchService.search("eda", null, 20))
                .thenReturn(List.of(searchHit(3L), searchHit(null), searchHit(1L), searchHit(3L)));
        when(projectRepository.findKeywordCandidates(
                new ProjectFilterCondition("eda", List.of(8), List.of()), List.of(3L, 1L)))
                .thenReturn(List.of(
                        new KeywordCandidate(1L, false, NOW),
                        new KeywordCandidate(3L, false, NOW),
                        new KeywordCandidate(4L, true, NOW),
                        new KeywordCandidate(5L, false, NOW)
                ));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        projectService.findAll(new ProjectFindAllRequest("eda", List.of(8), null, null, "RELEVANCE", null, null));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue()).isEqualTo(new ProjectSearchCondition(
                null, List.of(8), List.of(), null, ProjectSort.RELEVANCE, 8, null, List.of(4L, 3L, 1L, 5L)));
        verify(resourceSearchService).search("eda", null, 20);
    }

    @Test
    @DisplayName("직접 검색의 다음 페이지가 있으면 첫 페이지의 순위 목록과 마지막 카드의 위치를 커서로 내려준다.")
    void returnsRankedCursorForDirectSearch() {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of());
        when(resourceSearchService.search("eda", null, 20)).thenReturn(List.of(searchHit(3L), searchHit(1L)));
        when(projectRepository.findKeywordCandidates(new ProjectFilterCondition("eda", List.of(), List.of()), List.of(3L, 1L)))
                .thenReturn(List.of(
                        new KeywordCandidate(1L, false, NOW),
                        new KeywordCandidate(3L, false, NOW),
                        new KeywordCandidate(4L, true, NOW),
                        new KeywordCandidate(5L, false, NOW)
                ));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(summary(4L, 0L, NOW), summary(3L, 0L, NOW)), true, 4));

        ProjectFindAllResponse response = projectService.findAll(
                new ProjectFindAllRequest("eda", null, null, null, "RELEVANCE", 2, null));

        assertThat(ProjectCursorCodec.decode(response.meta().nextCursor(), ProjectSort.RELEVANCE))
                .isEqualTo(ProjectCursor.ranked(List.of(4L, 3L, 1L, 5L), 2, NormalizedKeyword.of("eda").fingerprint()));
    }

    @Test
    @DisplayName("순위 목록 커서로 다음 페이지를 요청하면 검색어를 다시 해석하지 않고 커서의 순위 목록을 이어 읽는다.")
    void continuesRankedCursorWithoutResolvingKeywordAgain() {
        ProjectCursor cursor = ProjectCursor.ranked(List.of(4L, 3L, 1L, 5L), 2, NormalizedKeyword.of("eda").fingerprint());
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 4));

        projectService.findAll(new ProjectFindAllRequest(
                " EDA ", List.of(8), null, null, "RELEVANCE", 2, ProjectCursorCodec.encode(cursor)));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue()).isEqualTo(new ProjectSearchCondition(
                null, List.of(8), List.of(), null, ProjectSort.RELEVANCE, 2, cursor, List.of(4L, 3L, 1L, 5L)));
        verify(projectRepository, never()).findPublicProjectNames();
        verifyNoInteractions(resourceSearchService);
    }

    @Test
    @DisplayName("다른 검색어에서 받은 순위 목록 커서를 보내면 다른 검색의 결과를 이어 읽지 않도록 400을 던진다.")
    void rejectsRankedCursorOfDifferentKeyword() {
        ProjectCursor edaCursor = ProjectCursor.ranked(List.of(4L, 3L), 1, NormalizedKeyword.of("eda").fingerprint());

        assertThatThrownBy(() -> projectService.findAll(new ProjectFindAllRequest(
                "redis", null, null, null, "RELEVANCE", 2, ProjectCursorCodec.encode(edaCursor))))
                .isInstanceOf(InvalidProjectCursorException.class);
        assertThatThrownBy(() -> projectService.findAll(new ProjectFindAllRequest(
                null, null, null, null, "RELEVANCE", 2, ProjectCursorCodec.encode(edaCursor))))
                .isInstanceOf(InvalidProjectCursorException.class);
        verify(projectRepository, never()).findAll(any(ProjectSearchCondition.class));
        verifyNoInteractions(resourceSearchService);
    }

    @Test
    @DisplayName("직접 검색인데 순위 목록이 없는 관련도순 커서를 보내면 이어 읽을 위치를 알 수 없어 400을 던진다.")
    void rejectsUnrankedCursorForDirectSearch() {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of());
        when(resourceSearchService.search("eda", null, 20)).thenReturn(List.of());
        when(projectRepository.findKeywordCandidates(new ProjectFilterCondition("eda", List.of(), List.of()), List.of()))
                .thenReturn(List.of(new KeywordCandidate(1L, false, NOW)));
        String unranked = ProjectCursorCodec.encode(ProjectCursor.relevance(NOW, 1L));

        assertThatThrownBy(() -> projectService.findAll(
                new ProjectFindAllRequest("eda", null, null, null, "RELEVANCE", 2, unranked)))
                .isInstanceOf(InvalidProjectCursorException.class);
        verify(projectRepository, never()).findAll(any(ProjectSearchCondition.class));
    }

    @Test
    @DisplayName("자료 검색의 임베딩 호출이 실패하면 글자 일치 프로젝트만으로 직접 검색 결과를 만든다.")
    void findsKeywordMatchesOnlyWhenEmbeddingFails(CapturedOutput output) {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of());
        when(resourceSearchService.search("eda", null, 20))
                .thenThrow(new EmbeddingException(null, "TRANSPORT_ERROR", true));
        when(projectRepository.findKeywordCandidates(new ProjectFilterCondition("eda", List.of(), List.of()), List.of()))
                .thenReturn(List.of(new KeywordCandidate(2L, false, NOW)));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        projectService.findAll(new ProjectFindAllRequest("eda", null, null, null, null, null, null));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue().projectIds()).containsExactly(2L);
        assertThat(output).contains("resourceSearchFailed=true");
    }

    @Test
    @DisplayName("자료 검색이 시간 제한이나 동시 실행 상한에 걸리면 글자 일치 프로젝트만으로 직접 검색 결과를 만든다.")
    void findsKeywordMatchesOnlyWhenResourceSearchIsUnavailable(CapturedOutput output) {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of());
        when(resourceSearchService.search("eda", null, 20))
                .thenThrow(new ServiceUnavailableException(ResourceSearchErrorCode.RESOURCE_SEARCH_TIMEOUT));
        when(projectRepository.findKeywordCandidates(new ProjectFilterCondition("eda", List.of(), List.of()), List.of()))
                .thenReturn(List.of(new KeywordCandidate(2L, false, NOW)));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        projectService.findAll(new ProjectFindAllRequest("eda", null, null, null, null, null, null));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue().projectIds()).containsExactly(2L);
        assertThat(output).contains("resourceSearchFailed=true");
    }

    @Test
    @DisplayName("검색어로 조회하면 검색 id를 응답에 담고, 같은 id로 해석 경로와 결과를 한 줄 로그로 남긴다.")
    void logsKeywordSearchWithSearchId(CapturedOutput output) {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of());
        when(resourceSearchService.search("EDA", null, 20)).thenReturn(List.of(searchHit(10L)));
        when(projectRepository.findKeywordCandidates(new ProjectFilterCondition("EDA", List.of(), List.of()), List.of(10L)))
                .thenReturn(List.of(new KeywordCandidate(10L, false, NOW)));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(summary(10L, 0L, NOW)), false, 1));

        ProjectFindAllResponse response = projectService.findAll(
                new ProjectFindAllRequest(" EDA ", null, null, null, "RELEVANCE", null, null));

        assertThat(response.meta().searchId()).isNotBlank();
        assertThat(response.items().getFirst().matchedResource())
                .isEqualTo(new ProjectFindAllResponse.MatchedResource(1L, "github-pr", "제목"));
        assertThat(output).contains(
                "project_search searchId=" + response.meta().searchId(),
                "keyword=\"eda\"",
                "match=SEARCH",
                "firstPage=true",
                "totalCount=1",
                "topProjectIds=[10]",
                "resourceSearchFailed=false"
        );
    }

    @Test
    @DisplayName("검색어가 없으면 검색 id를 만들지 않고 검색 로그도 남기지 않는다.")
    void doesNotLogWithoutKeyword(CapturedOutput output) {
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        ProjectFindAllResponse response = projectService.findAll(
                new ProjectFindAllRequest(null, null, null, null, null, null, null));

        assertThat(response.meta().searchId()).isNull();
        assertThat(output).doesNotContain("project_search");
    }

    @Test
    @DisplayName("검색어가 기술 주제 별칭과 맞으면 검색어 대신 그 주제로 조회하고, 응답에 해석한 주제를 담는다.")
    void findsTopicProjectsWhenKeywordMatchesTopicAlias() {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of(new PublicProjectName(1L, "Rilog.", "p1", "https://github.com/woowacourse-teams/2026-p1")));
        when(projectResourceQueryRepository.findTopic("concurrency")).thenReturn(Optional.of(
                new ResourceTopic("concurrency", "동시성 제어/락", "backend", "동시성, 트랜잭션")));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        ProjectFindAllResponse response = projectService.findAll(
                new ProjectFindAllRequest("동시성 문제", List.of(7), null, null, null, null, null));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue()).isEqualTo(new ProjectSearchCondition(
                null, List.of(7), List.of(), "concurrency", ProjectSort.LATEST, 8, null));
        assertThat(response.meta().matchedTopic()).isEqualTo(
                new ProjectFindAllResponse.MatchedTopic("concurrency", "동시성 제어/락", "backend"));
    }

    @Test
    @DisplayName("검색어가 프로젝트 이름과 같으면 기술 주제 별칭과 맞아도 이름을 먼저 따르고 주제를 담지 않는다.")
    void prefersProjectTitleOverTopicAlias() {
        when(projectRepository.findPublicProjectNames()).thenReturn(List.of(new PublicProjectName(5L, "동시성", "p5", "https://github.com/woowacourse-teams/2026-p5")));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(), false, 0));

        ProjectFindAllResponse response = projectService.findAll(
                new ProjectFindAllRequest("동시성", null, null, null, null, null, null));

        ArgumentCaptor<ProjectSearchCondition> conditionCaptor = ArgumentCaptor.forClass(ProjectSearchCondition.class);
        verify(projectRepository).findAll(conditionCaptor.capture());
        assertThat(conditionCaptor.getValue().projectIds()).containsExactly(5L);
        assertThat(response.meta().matchedTopic()).isNull();
        verifyNoInteractions(projectResourceQueryRepository);
    }

    @Test
    @DisplayName("다음 페이지가 있으면 이번 페이지 마지막 프로젝트의 위치를 다음 커서로 내려준다.")
    void returnsNextCursorOfLastProject() {
        ProjectSummary first = summaryWithMedia(10L, 5L, NOW);
        ProjectSummary last = summary(9L, 3L, NOW.minusSeconds(60));
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(first, last), true, 48));
        when(mediaUrlResolver.resolveAll(Set.of(THUMBNAIL_ID), MediaVariant.DISPLAY))
                .thenReturn(Map.of(THUMBNAIL_ID, URI.create("https://cdn.example.com/display")));
        when(mediaUrlResolver.resolveAll(Set.of(21L), MediaVariant.DISPLAY))
                .thenReturn(Map.of(21L, URI.create("https://cdn.example.com/avatar-21")));

        ProjectFindAllResponse response = projectService.findAll(
                new ProjectFindAllRequest(null, null, null, null, "POPULAR", 2, null));

        assertThat(response.items()).extracting(ProjectFindAllResponse.Item::slug).containsExactly("loop-10", "loop-9");
        assertThat(response.meta().hasNext()).isTrue();
        assertThat(response.meta().totalCount()).isEqualTo(48);
        assertThat(ProjectCursorCodec.decode(response.meta().nextCursor(), ProjectSort.POPULAR))
                .isEqualTo(ProjectCursor.popular(3L, NOW.minusSeconds(60), 9L));
        assertThat(response.items().getFirst().thumbnailUrl())
                .isEqualTo("https://cdn.example.com/display");
        assertThat(response.items().getFirst().thumbnailImageId()).isEqualTo(THUMBNAIL_ID);
        assertThat(response.items().getFirst().members().getFirst().avatarUrl())
                .isEqualTo("https://cdn.example.com/avatar-21");
        verify(mediaUrlResolver).resolveAll(Set.of(THUMBNAIL_ID), MediaVariant.DISPLAY);
        verify(mediaUrlResolver).resolveAll(Set.of(21L), MediaVariant.DISPLAY);
    }

    @Test
    @DisplayName("마지막 페이지면 다음 커서를 내려주지 않는다.")
    void returnsNullCursorOnLastPage() {
        when(projectRepository.findAll(any(ProjectSearchCondition.class)))
                .thenReturn(new ProjectPage(List.of(summary(10L, 0L, NOW)), false, 1));

        ProjectFindAllResponse response = projectService.findAll(
                new ProjectFindAllRequest(null, null, null, null, null, null, null));

        assertThat(response.meta().hasNext()).isFalse();
        assertThat(response.meta().nextCursor()).isNull();
        assertThat(response.meta().totalCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("사용자가 참여한 프로젝트를 최신순 커서 조건으로 조회한다.")
    void findsProjectsByUser() {
        ProjectCursor cursor = ProjectCursor.latest(NOW, 10L);
        User user = user(REGISTERED_BY, MEMBER_HANDLE, UserStatus.ACTIVE);
        UserProjectItem project = userProjectItem(9L, 3L, NOW.minusSeconds(60));
        when(userRepository.findByHandle(MEMBER_HANDLE)).thenReturn(Optional.of(user));
        when(userProjectQueryRepository.findAllByUserId(REGISTERED_BY, cursor, 20))
                .thenReturn(new UserProjectResult(List.of(project), true, 4L, Map.of()));
        when(mediaUrlResolver.resolveAll(Set.of(THUMBNAIL_ID), MediaVariant.DISPLAY))
                .thenReturn(Map.of(THUMBNAIL_ID, URI.create("https://cdn.example.com/display")));
        when(mediaUrlResolver.resolveAll(Set.of(21L), MediaVariant.DISPLAY))
                .thenReturn(Map.of(21L, URI.create("https://cdn.example.com/avatar-21")));

        UserProjectResult response = projectService.findAllByUser(
                MEMBER_HANDLE,
                new UserProjectFindRequest(20, ProjectCursorCodec.encode(cursor))
        );

        assertThat(response.projects()).extracting(UserProjectItem::id).containsExactly(9L);
        assertThat(response.hasNext()).isTrue();
        assertThat(response.totalCount()).isEqualTo(4L);
        assertThat(response.nextCursor()).isEqualTo(ProjectCursor.latest(NOW.minusSeconds(60), 9L));
        assertThat(response.mediaUrls())
                .containsEntry(THUMBNAIL_ID, URI.create("https://cdn.example.com/display"))
                .containsEntry(21L, URI.create("https://cdn.example.com/avatar-21"))
                .hasSize(2);
        verify(userProjectQueryRepository).findAllByUserId(REGISTERED_BY, cursor, 20);
        verify(mediaUrlResolver).resolveAll(Set.of(THUMBNAIL_ID), MediaVariant.DISPLAY);
        verify(mediaUrlResolver).resolveAll(Set.of(21L), MediaVariant.DISPLAY);
    }

    @Test
    @DisplayName("본인 프로젝트 조회일 때 모든 승인 상태 포함 여부를 조회 저장소에 전달한다.")
    void includesAllApprovalStatusesWhenViewingOwnProjects() {
        User user = user(REGISTERED_BY, MEMBER_HANDLE, UserStatus.ACTIVE);
        when(userRepository.findByHandle(MEMBER_HANDLE)).thenReturn(Optional.of(user));
        when(userProjectQueryRepository.findAllByUserId(
                REGISTERED_BY,
                REGISTERED_BY,
                true,
                null,
                20
        )).thenReturn(new UserProjectResult(List.of(), false, 0L, Map.of()));

        UserProjectResult response = projectService.findAllByUser(
                MEMBER_HANDLE,
                new UserProjectFindRequest(20, null),
                REGISTERED_BY
        );

        assertThat(response.projects()).isEmpty();
        verify(userProjectQueryRepository).findAllByUserId(
                REGISTERED_BY,
                REGISTERED_BY,
                true,
                null,
                20
        );
    }

    @Test
    @DisplayName("다른 사용자의 프로젝트 조회일 때 미승인 프로젝트를 제외하도록 조회 저장소에 전달한다.")
    void excludesUnapprovedProjectsWhenViewingOtherUserProjects() {
        User user = user(REGISTERED_BY, MEMBER_HANDLE, UserStatus.ACTIVE);
        when(userRepository.findByHandle(MEMBER_HANDLE)).thenReturn(Optional.of(user));
        when(userProjectQueryRepository.findAllByUserId(
                REGISTERED_BY,
                OTHER_USER_ID,
                false,
                null,
                20
        )).thenReturn(new UserProjectResult(List.of(), false, 0L, Map.of()));

        UserProjectResult response = projectService.findAllByUser(
                MEMBER_HANDLE,
                new UserProjectFindRequest(20, null),
                OTHER_USER_ID
        );

        assertThat(response.projects()).isEmpty();
        verify(userProjectQueryRepository).findAllByUserId(
                REGISTERED_BY,
                OTHER_USER_ID,
                false,
                null,
                20
        );
    }

    @Test
    @DisplayName("탈퇴한 사용자의 프로젝트 목록은 공개하지 않는다.")
    void returnsEmptyProjectsForDeletedUser() {
        when(userRepository.findByHandle(MEMBER_HANDLE))
                .thenReturn(Optional.of(user(REGISTERED_BY, MEMBER_HANDLE, UserStatus.DELETED)));

        UserProjectResult response = projectService.findAllByUser(
                MEMBER_HANDLE,
                new UserProjectFindRequest(null, null)
        );

        assertThat(response.projects()).isEmpty();
        assertThat(response.hasNext()).isFalse();
        assertThat(response.nextCursor()).isNull();
        verifyNoInteractions(userProjectQueryRepository);
    }

    @Test
    @DisplayName("존재하지 않는 handle의 프로젝트 목록은 조회할 수 없다.")
    void rejectsUnknownUserProjects() {
        when(userRepository.findByHandle(MEMBER_HANDLE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.findAllByUser(
                MEMBER_HANDLE,
                new UserProjectFindRequest(null, null)
        )).isInstanceOfSatisfying(EntityNotFoundException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(UserErrorCode.USER_NOT_FOUND));

        verifyNoInteractions(userProjectQueryRepository);
    }

    @Test
    @DisplayName("정의되지 않은 기수로 필터링하면 목록을 조회하지 않고 400을 던진다.")
    void rejectsUndefinedCohortFilter() {
        assertThatThrownBy(() -> projectService.findAll(
                new ProjectFindAllRequest(null, List.of(99), null, null, null, null, null)))
                .isInstanceOfSatisfying(InvalidCohortException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(CohortErrorCode.INVALID_COHORT));

        verifyNoInteractions(projectRepository);
    }

    @Test
    @DisplayName("정렬을 바꾸고 이전 정렬의 커서를 보내면 목록을 조회하지 않고 400을 던진다.")
    void rejectsCursorOfDifferentSort() {
        String latestCursor = ProjectCursorCodec.encode(ProjectCursor.latest(NOW, 10L));

        assertThatThrownBy(() -> projectService.findAll(
                new ProjectFindAllRequest(null, null, null, null, "POPULAR", null, latestCursor)))
                .isInstanceOf(InvalidProjectCursorException.class);

        verifyNoInteractions(projectRepository);
    }

    @Test
    @DisplayName("필터 옵션 요청의 검색어와 필터를 목록 조회와 같은 방식으로 정리해 조회 조건으로 넘긴다.")
    void findsFilterOptionsWithResolvedCondition() {
        when(projectRepository.findFilterOptions(any(ProjectFilterCondition.class)))
                .thenReturn(new ProjectFilterOptions(List.of(), List.of(), 0));

        projectService.findFilterOptions(new ProjectFilterOptionsRequest(" 모아 ", List.of(7, 6, 7), List.of(2L, 1L, 2L)));

        verify(projectRepository).findFilterOptions(new ProjectFilterCondition("모아", List.of(7, 6), List.of(2L, 1L)));
    }

    @Test
    @DisplayName("기수는 기수 번호와 연도를, 기술 스택은 id와 이름을 선택지별 프로젝트 수와 함께 응답으로 옮긴다.")
    void mapsFilterOptionsToResponse() {
        when(projectRepository.findFilterOptions(any(ProjectFilterCondition.class)))
                .thenReturn(new ProjectFilterOptions(
                        List.of(new CohortCount(Cohort.COHORT_6, 28L), new CohortCount(Cohort.COHORT_5, 0L)),
                        List.of(new TechTagCount(1L, "Spring Boot", 51L)),
                        8L
                ));

        ProjectFilterOptionsResponse response = projectService.findFilterOptions(
                new ProjectFilterOptionsRequest(null, null, null));

        assertThat(response.cohorts()).containsExactly(
                new ProjectFilterOptionsResponse.CohortItem(6, 2024, 28L),
                new ProjectFilterOptionsResponse.CohortItem(5, 2023, 0L));
        assertThat(response.techTags()).containsExactly(
                new ProjectFilterOptionsResponse.TechTagItem(1L, "Spring Boot", 51L));
        assertThat(response.matchedProjectCount()).isEqualTo(8L);
    }

    @Test
    @DisplayName("정의되지 않은 기수를 선택하면 필터 옵션을 조회하지 않고 400을 던진다.")
    void rejectsUndefinedCohortForFilterOptions() {
        assertThatThrownBy(() -> projectService.findFilterOptions(
                new ProjectFilterOptionsRequest(null, List.of(99), null)))
                .isInstanceOf(InvalidCohortException.class);

        verifyNoInteractions(projectRepository);
    }

    private static ProjectSummary summary(long id, long likeCount, Instant createdAt) {
        return new ProjectSummary(
                id, "loop-" + id, "루프", "한 줄 소개", 6, null, REGISTERED_BY, 128, likeCount, 0L,
                List.of(), List.of(), createdAt);
    }

    private static ProjectSummary summaryWithMedia(long id, long likeCount, Instant createdAt) {
        return new ProjectSummary(
                id,
                "loop-" + id,
                "루프",
                "한 줄 소개",
                6,
                THUMBNAIL_ID,
                REGISTERED_BY,
                128,
                likeCount,
                0L,
                List.of(),
                List.of(ProjectMemberProfile.user(
                        MEMBER_ID,
                        MEMBER_HANDLE,
                        "재키",
                        Cohort.COHORT_6,
                        Track.BACKEND,
                        21L
                )),
                createdAt
        );
    }

    private static UserProjectItem userProjectItem(long id, long likeCount, Instant createdAt) {
        return new UserProjectItem(
                id,
                "loop-" + id,
                "루프",
                "루프팀",
                "한 줄 소개",
                6,
                ServiceStatus.OPERATING,
                ApprovalStatus.APPROVED,
                THUMBNAIL_ID,
                REGISTERED_BY,
                128,
                likeCount,
                0L,
                List.of(),
                List.of(ProjectMemberProfile.user(
                        MEMBER_ID,
                        MEMBER_HANDLE,
                        "재키",
                        Cohort.COHORT_6,
                        Track.BACKEND,
                        21L
                )),
                createdAt
        );
    }

    private static User user(long id, String handle, UserStatus status) {
        return User.builder()
                .id(id)
                .handle(handle)
                .status(status)
                .role(UserRole.USER)
                .deletedAt(status == UserStatus.DELETED ? NOW : null)
                .build();
    }

    @Test
    @DisplayName("승인된 프로젝트는 비로그인 사용자도 상세 조회할 수 있고, 기술 스택과 팀원을 응답으로 옮긴다.")
    void findsApprovedProjectDetailForAnonymous() {
        when(projectRepository.findDetailBySlug(new Slug("loop"), null))
                .thenReturn(Optional.of(projectDetail(ApprovalStatus.APPROVED)));

        ProjectDetailResponse response = projectService.findDetail("loop", null);

        assertThat(response.slug()).isEqualTo("loop");
        assertThat(response.editable()).isFalse();
        assertThat(response.techTags()).containsExactly(new ProjectTechTagResponse(1L, "React"));
        assertThat(response.members()).containsExactly(new ProjectMemberProfileResponse(
                REGISTERED_BY,
                "@dhyepark",
                "박다혜",
                UserType.WOOWACOURSE_CREW,
                6,
                "BACKEND",
                null,
                null
        ));
    }

    @Test
    @DisplayName("프로젝트 상세 조회에서 썸네일과 본문 이미지의 ID와 URL, 팀원 아바타 URL을 반환한다.")
    void returnsMediaIdsAndUrlsInProjectDetail() {
        long descriptionMediaId = 21L;
        String storedDescription = "![화면](media://" + descriptionMediaId + ")";
        String descriptionUrl = "https://cdn.example.com/description-21";
        ProjectDetail detail = projectDetail(ApprovalStatus.APPROVED, storedDescription);
        Map<Long, URI> mediaUrls = Map.of(
                THUMBNAIL_ID, URI.create("https://cdn.example.com/thumbnail"),
                101L, URI.create("https://cdn.example.com/avatar-101"),
                descriptionMediaId, URI.create(descriptionUrl)
        );
        when(projectRepository.findDetailBySlug(new Slug("loop"), null)).thenReturn(Optional.of(detail));
        when(mediaUrlResolver.resolveAll(Set.of(THUMBNAIL_ID, 101L, descriptionMediaId)))
                .thenReturn(mediaUrls);
        when(mediaUrlResolver.replaceDescriptionReferences(storedDescription, mediaUrls))
                .thenReturn("![화면](" + descriptionUrl + ")");

        ProjectDetailResponse response = projectService.findDetail("loop", null);

        assertThat(response.thumbnailImageId()).isEqualTo(THUMBNAIL_ID);
        assertThat(response.imageUrl()).isEqualTo("https://cdn.example.com/thumbnail");
        assertThat(response.descriptionMedia()).containsExactly(
                new ProjectDetailResponse.DescriptionMedia(descriptionMediaId, descriptionUrl)
        );
        assertThat(response.members().getFirst().avatarUrl()).isEqualTo("https://cdn.example.com/avatar-101");
    }

    @Test
    @DisplayName("가입하지 않은 이관 팀원은 GitHub 프로필 이미지 URL을 avatarUrl로 반환한다.")
    void returnsGithubAvatarUrlAsAvatarUrlForArchivedMember() {
        String githubAvatarUrl = "https://avatars.githubusercontent.com/u/1";
        ProjectDetail detail = projectDetail(ApprovalStatus.APPROVED, DESCRIPTION, List.of(
                ProjectMemberProfile.archived("Archived Crew", 6, githubAvatarUrl, "https://github.com/archived-crew")
        ));
        when(projectRepository.findDetailBySlug(new Slug("loop"), null)).thenReturn(Optional.of(detail));

        ProjectDetailResponse response = projectService.findDetail("loop", null);

        assertThat(response.members().getFirst().avatarUrl()).isEqualTo(githubAvatarUrl);
    }

    @Test
    @DisplayName("가입한 팀원이 프로필 이미지를 정하지 않으면 GitHub 프로필 이미지를 기본값으로 반환한다.")
    void returnsGithubAvatarUrlForUserWithoutAvatar() {
        String githubAvatarUrl = "https://avatars.githubusercontent.com/u/1";
        ProjectDetail detail = projectDetail(ApprovalStatus.APPROVED, DESCRIPTION, List.of(new ProjectMemberProfile(
                REGISTERED_BY,
                "@dhyepark",
                "박다혜",
                UserType.WOOWACOURSE_CREW,
                Cohort.COHORT_6,
                Track.BACKEND,
                null,
                "https://avatars.githubusercontent.com/u/1",
                null
        )));
        when(projectRepository.findDetailBySlug(new Slug("loop"), null)).thenReturn(Optional.of(detail));
        when(oauthAccountRepository.findAllByUserIdsAndProvider(
                Set.of(REGISTERED_BY),
                OAuthProvider.GITHUB
        )).thenReturn(List.of(OAuthAccount.builder()
                .id(10L)
                .userId(REGISTERED_BY)
                .provider(OAuthProvider.GITHUB)
                .providerAccountId("12345678")
                .providerAvatarUrl(githubAvatarUrl)
                .build()));

        ProjectDetailResponse response = projectService.findDetail("loop", null);

        assertThat(response.members().getFirst().avatarUrl()).isEqualTo(githubAvatarUrl);
    }

    @Test
    @DisplayName("승인되지 않은 프로젝트도 등록자 본인은 상세 조회할 수 있다.")
    void findsUnapprovedProjectDetailForRegistrant() {
        when(projectRepository.findDetailBySlug(new Slug("loop"), REGISTERED_BY))
                .thenReturn(Optional.of(projectDetail(ApprovalStatus.REJECTED)));

        ProjectDetailResponse response = projectService.findDetail("loop", REGISTERED_BY);

        assertThat(response.approvalStatus()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(response.editable()).isTrue();
    }

    @Test
    @DisplayName("승인되지 않은 프로젝트를 등록자가 아닌 사용자가 조회하면 존재 여부를 숨기고 404를 던진다.")
    void hidesUnapprovedProjectFromOthers() {
        when(projectRepository.findDetailBySlug(new Slug("loop"), MEMBER_ID))
                .thenReturn(Optional.of(projectDetail(ApprovalStatus.PENDING)));

        assertProjectNotFound(() -> projectService.findDetail("loop", MEMBER_ID));
    }

    @Test
    @DisplayName("없거나 삭제된 프로젝트를 조회하면 404를 던진다.")
    void rejectsMissingProject() {
        when(projectRepository.findDetailBySlug(new Slug("loop"), null)).thenReturn(Optional.empty());

        assertProjectNotFound(() -> projectService.findDetail("loop", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Loop", "a_b", "-loop", ""})
    @DisplayName("slug 형식에 맞지 않는 값으로 조회하면 프로젝트를 찾지 않고 404를 던진다.")
    void rejectsMalformedSlug(String slug) {
        assertProjectNotFound(() -> projectService.findDetail(slug, null));

        verify(projectRepository, never()).findDetailBySlug(any(), any());
    }

    private static void assertProjectNotFound(ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isInstanceOfSatisfying(EntityNotFoundException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND));
    }

    private static ProjectDetail projectDetail(ApprovalStatus approvalStatus) {
        return projectDetail(approvalStatus, DESCRIPTION);
    }

    private static ProjectDetail projectDetail(ApprovalStatus approvalStatus, String descriptionMd) {
        return projectDetail(approvalStatus, descriptionMd, List.of(ProjectMemberProfile.user(
                REGISTERED_BY,
                "@dhyepark",
                "박다혜",
                Cohort.COHORT_6,
                Track.BACKEND,
                101L
        )));
    }

    private static ProjectDetail projectDetail(
            ApprovalStatus approvalStatus,
            String descriptionMd,
            List<ProjectMemberProfile> members
    ) {
        return new ProjectDetail(
                100L,
                "loop",
                "루프 (Loop)",
                "루프팀",
                "스프린트 회고와 액션 아이템을 하나로 엮은 실시간 협업 도구",
                6,
                THUMBNAIL_ID,
                null,
                descriptionMd,
                "https://github.com/woowacourse-teams/2026-loop",
                "https://loop.team",
                ServiceStatus.OPERATING,
                approvalStatus,
                null,
                REGISTERED_BY,
                0,
                null,
                0,
                0,
                false,
                false,
                0,
                List.of(new ProjectTechTag(1L, "React")),
                members,
                List.of("https://velog.io/@loop"),
                NOW,
                NOW
        );
    }

    private void assertInvalidDescriptionMedia(String descriptionMd, ProjectErrorCode expected) {
        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, requestWithDescription(descriptionMd)))
                .isInstanceOfSatisfying(InvalidDescriptionMediaException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(expected));
        verify(projectRepository, never()).save(any(), anyList(), anyList());
    }

    private void givenRegistrant(UserType userType) {
        when(userProfileRepository.findByUserId(REGISTERED_BY)).thenReturn(Optional.of(profile(REGISTERED_BY, userType)));
    }

    private void givenMember(String handle, long userId, UserType userType) {
        givenMemberAccount(handle, userId, UserStatus.ACTIVE);
        when(userProfileRepository.findByUserId(userId)).thenReturn(Optional.of(profile(userId, userType)));
    }

    /**
     * 탈퇴 상태는 탈퇴 시각과 함께 있어야 하므로, DELETED 일 때만 시각을 채운다.
     */
    private void givenMemberAccount(String handle, long userId, UserStatus status) {
        User user = User.builder()
                .id(userId)
                .handle(handle)
                .status(status)
                .role(UserRole.USER)
                .deletedAt(status == UserStatus.DELETED ? NOW : null)
                .build();
        when(userRepository.findByHandle(handle)).thenReturn(Optional.of(user));
    }

    /**
     * 팀원 검증 직전까지의 검증을 모두 통과하는 상황을 만든다.
     */
    private void givenValidProjectExceptMembers() {
        givenRegistrant(UserType.WOOWACOURSE_CREW);
        givenValidSlugAndTags();
    }

    private void assertInvalidMember(List<String> memberHandles, ProjectErrorCode expected) {
        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request(memberHandles)))
                .isInstanceOfSatisfying(InvalidProjectMemberException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(expected));
        verify(projectRepository, never()).save(any(), anyList(), anyList());
    }

    private static UserProfile profile(long userId, UserType userType) {
        boolean crew = userType == UserType.WOOWACOURSE_CREW;
        return UserProfile.builder()
                .userId(userId)
                .displayName("사용자" + userId)
                .userType(userType)
                .track(crew ? Track.BACKEND : null)
                .cohort(crew ? Cohort.COHORT_6 : null)
                .build();
    }

    private void assertRegistrationForbidden() {
        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request(6, null, TECH_TAG_IDS)))
                .isInstanceOfSatisfying(ProjectRegistrationForbiddenException.class,
                        error -> assertThat(error.getErrorCode())
                                .isEqualTo(ProjectErrorCode.PROJECT_REGISTRATION_FORBIDDEN));
        verifyNoInteractions(projectRepository, techTagRepository, mediaMetadataRepository);
    }

    private void givenValidSlugAndTags() {
        when(projectRepository.existsBySlug(new Slug("loop"))).thenReturn(false);
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
    }

    private void assertInvalidLogo(ProjectCreateRequest request, ProjectErrorCode expected) {
        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request))
                .isInstanceOfSatisfying(InvalidLogoException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(expected));
        verify(projectRepository, never()).save(any(), anyList(), anyList());
    }

    private void assertInvalidThumbnail(ProjectErrorCode expected) {
        assertThatThrownBy(() -> projectService.create(REGISTERED_BY, request(6, THUMBNAIL_ID, TECH_TAG_IDS)))
                .isInstanceOfSatisfying(InvalidThumbnailException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(expected));
        verify(projectRepository, never()).save(any(), anyList(), anyList());
    }


    @Test
    @DisplayName("반려된 프로젝트를 수정하면 재심사 요청으로 보고, 승인 대기로 되돌린다.")
    void updatesRejectedProjectToPending() {
        Project rejected = existingProject(ApprovalStatus.REJECTED);
        givenOwnedProject(rejected);
        givenMemberAccount(MEMBER_HANDLE, MEMBER_ID, UserStatus.ACTIVE);
        givenMember("@dhyepark", REGISTERED_BY, UserType.WOOWACOURSE_CREW);
        when(userProfileRepository.findByUserId(MEMBER_ID))
                .thenReturn(Optional.of(profile(MEMBER_ID, UserType.WOOWACOURSE_CREW)));
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        when(projectRepository.update(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ProjectUpdateResponse result = projectService.update(SLUG, REGISTERED_BY, updateRequest());

        assertThat(result.slug()).isEqualTo(SLUG);
        assertThat(result.approvalStatus()).isEqualTo(ApprovalStatus.PENDING);

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> memberIdsCaptor = ArgumentCaptor.forClass(List.class);
        verify(projectRepository).update(projectCaptor.capture(), eq(TECH_TAG_IDS), memberIdsCaptor.capture());
        assertThat(projectCaptor.getValue().getSlug()).isEqualTo(rejected.getSlug());
        assertThat(memberIdsCaptor.getValue()).containsExactly(REGISTERED_BY, MEMBER_ID);

        ArgumentCaptor<ProjectApprovalHistory> historyCaptor =
                ArgumentCaptor.forClass(ProjectApprovalHistory.class);
        verify(projectApprovalHistoryRepository).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getProjectId()).isEqualTo(PROJECT_ID);
        assertThat(historyCaptor.getValue().getChangedBy()).isEqualTo(REGISTERED_BY);
        assertThat(historyCaptor.getValue().getFromStatus()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(historyCaptor.getValue().getToStatus()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("수정 요청에서 썸네일 필드를 생략하면 기존 썸네일을 유지한다.")
    void keepsExistingThumbnailWhenUpdateOmitsThumbnail() {
        Project existing = existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID);
        givenValidProjectUpdate(existing);

        projectService.update(SLUG, REGISTERED_BY, updateRequestWithoutThumbnail());

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).update(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getValue().getThumbnailMediaId()).isEqualTo(THUMBNAIL_ID);
        verifyNoInteractions(mediaMetadataRepository);
    }

    @Test
    @DisplayName("수정 요청에서 팀 블로그 주소 필드를 생략하면 등록부를 건드리지 않는다.")
    void keepsTeamBlogUrlsWhenUpdateOmitsThem() {
        givenValidProjectUpdate(existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID));

        projectService.update(SLUG, REGISTERED_BY, updateRequestWithoutThumbnail());

        verifyNoInteractions(blogSourceRepository);
    }

    @Test
    @DisplayName("수정에서 레포 주소가 바뀌면 바뀐 레포 주소로 넣어 둔 팀 블로그를 이어 붙인다.")
    void attachesUnregisteredTeamBlogsWhenRepositoryChanges() {
        givenValidProjectUpdate(existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID));
        ProjectUpdateRequest request = updateRequestWithoutThumbnail();
        request.setGithubRepositoryUrl("https://github.com/woowacourse-teams/2026-loop-renewal");

        projectService.update(SLUG, REGISTERED_BY, request);

        verify(blogSourceRepository).attachUnregistered(
                PROJECT_ID, new GithubRepositoryUrl("https://github.com/woowacourse-teams/2026-loop-renewal"));
        verify(blogSourceRepository, never()).syncServiceInputs(anyLong(), any());
    }

    @Test
    @DisplayName("수정에서 레포 주소가 바뀌면 예전 레포의 기술 자료와 카드를 푼 뒤 새 레포로 다시 잇는다.")
    void relinksCollectedResourcesWhenRepositoryChanges() {
        givenValidProjectUpdate(existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID));
        ProjectUpdateRequest request = updateRequestWithoutThumbnail();
        request.setGithubRepositoryUrl("https://github.com/woowacourse-teams/2026-loop-renewal");

        projectService.update(SLUG, REGISTERED_BY, request);

        InOrder inOrder = inOrder(projectResourceLinkRepository);
        inOrder.verify(projectResourceLinkRepository).unlink(PROJECT_ID, GITHUB_REPOSITORY_URL);
        inOrder.verify(projectResourceLinkRepository).link(
                PROJECT_ID, new GithubRepositoryUrl("https://github.com/woowacourse-teams/2026-loop-renewal"));
    }

    @Test
    @DisplayName("수정에서 레포 주소가 그대로면 아무것도 풀지 않고, 더한 팀 블로그 글까지 잇도록 수집한 자료를 다시 잇는다.")
    void linksCollectedResourcesAfterSyncingTeamBlogsWhenRepositoryKept() {
        givenValidProjectUpdate(existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID));
        ProjectUpdateRequest request = updateRequestWithoutThumbnail();
        request.setTeamBlogUrls(List.of("https://velog.io/@loop"));

        projectService.update(SLUG, REGISTERED_BY, request);

        InOrder inOrder = inOrder(blogSourceRepository, projectResourceLinkRepository);
        inOrder.verify(blogSourceRepository).syncServiceInputs(PROJECT_ID, TeamBlogUrls.of(List.of("https://velog.io/@loop")));
        inOrder.verify(projectResourceLinkRepository).link(PROJECT_ID, GITHUB_REPOSITORY_URL);
        verify(projectResourceLinkRepository, never()).unlink(anyLong(), any());
    }

    @Test
    @DisplayName("수정 요청에 팀 블로그 주소를 보내면 받은 목록으로 등록부를 맞추고, 빈 목록이면 모두 해제한다.")
    void syncsTeamBlogUrlsWhenUpdateSendsThem() {
        givenValidProjectUpdate(existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID));
        ProjectUpdateRequest request = updateRequestWithoutThumbnail();
        request.setTeamBlogUrls(List.of("https://velog.io/@loop"));

        projectService.update(SLUG, REGISTERED_BY, request);

        verify(blogSourceRepository).syncServiceInputs(PROJECT_ID, TeamBlogUrls.of(List.of("https://velog.io/@loop")));
    }

    @Test
    @DisplayName("수정 요청에서 팀 블로그 주소에 null을 명시하면 모두 해제한다.")
    void clearsTeamBlogUrlsWhenUpdateSetsThemToNull() {
        givenValidProjectUpdate(existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID));
        ProjectUpdateRequest request = updateRequestWithoutThumbnail();
        request.setTeamBlogUrls(null);

        projectService.update(SLUG, REGISTERED_BY, request);

        verify(blogSourceRepository).syncServiceInputs(PROJECT_ID, TeamBlogUrls.empty());
    }

    @Test
    @DisplayName("수정 요청에서 썸네일에 null을 명시하면 기존 썸네일을 제거한다.")
    void removesExistingThumbnailWhenUpdateSetsThumbnailToNull() {
        Project existing = existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID);
        givenValidProjectUpdate(existing);

        projectService.update(SLUG, REGISTERED_BY, updateRequest());

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).update(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getValue().getThumbnailMediaId()).isNull();
        verifyNoInteractions(mediaMetadataRepository);
    }

    @Test
    @DisplayName("수정 요청에 새로운 썸네일 ID를 보내면 썸네일을 교체한다.")
    void replacesExistingThumbnailWhenUpdateSendsThumbnailId() {
        long newThumbnailId = 13L;
        Project existing = existingProject(ApprovalStatus.APPROVED, THUMBNAIL_ID);
        givenValidProjectUpdate(existing);
        when(mediaMetadataRepository.findById(newThumbnailId))
                .thenReturn(Optional.of(media(
                        newThumbnailId,
                        REGISTERED_BY,
                        MediaPurpose.PROJECT_THUMBNAIL,
                        MediaStatus.READY
                )));

        projectService.update(SLUG, REGISTERED_BY, updateRequest(newThumbnailId));

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).update(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getValue().getThumbnailMediaId()).isEqualTo(newThumbnailId);
    }

    @Test
    @DisplayName("수정 요청에서 로고 필드를 생략하면 기존 로고를 유지하고 미디어를 조회하지 않는다.")
    void keepsExistingLogoWhenUpdateOmitsLogo() {
        Project existing = existingProjectWithLogo(LOGO_ID);
        givenValidProjectUpdate(existing);

        projectService.update(SLUG, REGISTERED_BY, updateRequestWithoutThumbnail());

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).update(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getValue().getLogoMediaId()).isEqualTo(LOGO_ID);
        verifyNoInteractions(mediaMetadataRepository);
    }

    @Test
    @DisplayName("수정 요청이 지금 로고 ID를 그대로 보내면 다른 사람이 올린 로고여도 검사하지 않고 유지한다.")
    void keepsSameLogoWithoutValidation() {
        Project existing = existingProjectWithLogo(LOGO_ID);
        givenValidProjectUpdate(existing);
        ProjectUpdateRequest request = updateRequestWithoutThumbnail();
        request.setLogoImageId(LOGO_ID);

        projectService.update(SLUG, REGISTERED_BY, request);

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).update(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getValue().getLogoMediaId()).isEqualTo(LOGO_ID);
        verifyNoInteractions(mediaMetadataRepository);
    }

    @Test
    @DisplayName("수정 요청에 새 로고 ID를 보내면 검사한 뒤 교체하고, null을 보내면 로고를 지운다.")
    void replacesOrRemovesLogo() {
        long newLogoId = 15L;
        Project existing = existingProjectWithLogo(LOGO_ID);
        givenValidProjectUpdate(existing);
        when(mediaMetadataRepository.findById(newLogoId))
                .thenReturn(Optional.of(media(newLogoId, REGISTERED_BY, MediaPurpose.PROJECT_LOGO, MediaStatus.READY)));
        ProjectUpdateRequest replace = updateRequestWithoutThumbnail();
        replace.setLogoImageId(newLogoId);
        ProjectUpdateRequest remove = updateRequestWithoutThumbnail();
        remove.setLogoImageId(null);

        projectService.update(SLUG, REGISTERED_BY, replace);
        projectService.update(SLUG, REGISTERED_BY, remove);

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository, org.mockito.Mockito.times(2))
                .update(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getAllValues()).extracting(Project::getLogoMediaId)
                .containsExactly(newLogoId, null);
    }

    @Test
    @DisplayName("수정 요청에 다른 사람이 올린 새 로고를 보내면 400을 던진다.")
    void rejectsOthersLogoOnUpdate() {
        long newLogoId = 15L;
        givenOwnedProject(existingProjectWithLogo(LOGO_ID));
        when(mediaMetadataRepository.findById(newLogoId))
                .thenReturn(Optional.of(media(newLogoId, 99L, MediaPurpose.PROJECT_LOGO, MediaStatus.READY)));
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        ProjectUpdateRequest request = updateRequestWithoutThumbnail();
        request.setLogoImageId(newLogoId);

        assertThatThrownBy(() -> projectService.update(SLUG, REGISTERED_BY, request))
                .isInstanceOfSatisfying(InvalidLogoException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_INVALID_LOGO));
        verify(projectRepository, never()).update(any(), anyList(), anyList());
    }

    @Test
    @DisplayName("상세 조회에서 받은 본문 이미지 CDN URL을 수정할 때 media 참조로 되돌려 저장한다.")
    void normalizesDescriptionCdnUrlsBeforeUpdate() {
        long descriptionMediaId = 21L;
        String descriptionUrl = "https://cdn.example.com/media/project-description/object-21/display";
        Project existing = existingProject(
                ApprovalStatus.APPROVED,
                THUMBNAIL_ID,
                "![화면](media://" + descriptionMediaId + ")"
        );
        givenValidProjectUpdate(existing);
        when(mediaUrlResolver.resolveAll(List.of(descriptionMediaId)))
                .thenReturn(Map.of(descriptionMediaId, URI.create(descriptionUrl)));
        when(mediaUrlResolver.replaceDescriptionUrlsWithReferences(
                "![화면](" + descriptionUrl + ")",
                Map.of(descriptionMediaId, URI.create(descriptionUrl))
        )).thenReturn("![화면](media://" + descriptionMediaId + ")");
        when(mediaMetadataRepository.findById(descriptionMediaId))
                .thenReturn(Optional.of(media(
                        descriptionMediaId,
                        REGISTERED_BY,
                        MediaPurpose.PROJECT_DESCRIPTION,
                        MediaStatus.READY
                )));

        projectService.update(
                SLUG,
                REGISTERED_BY,
                updateRequestWithDescription("![화면](" + descriptionUrl + ")")
        );

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).update(projectCaptor.capture(), eq(TECH_TAG_IDS), anyList());
        assertThat(projectCaptor.getValue().getDescriptionMd())
                .isEqualTo("![화면](media://" + descriptionMediaId + ")");
    }

    @Test
    @DisplayName("상세 조회 응답과 매칭되지 않는 본문 이미지 URL은 저장하지 않는다.")
    void rejectsUnmatchedDescriptionImageUrlBeforeUpdate() {
        Project existing = existingProject(
                ApprovalStatus.APPROVED,
                THUMBNAIL_ID,
                "![화면](media://21)"
        );
        String descriptionMd = "![화면](https://external.example.com/image.png)";
        givenOwnedProject(existing);
        when(mediaUrlResolver.resolveAll(List.of(21L)))
                .thenReturn(Map.of(21L, URI.create("https://cdn.example.com/media/project-description/object-21/display")));
        when(mediaUrlResolver.replaceDescriptionUrlsWithReferences(descriptionMd, Map.of(
                21L,
                URI.create("https://cdn.example.com/media/project-description/object-21/display")
        ))).thenReturn(descriptionMd);
        when(mediaUrlResolver.containsUnsupportedDescriptionImageReference(descriptionMd)).thenReturn(true);

        assertThatThrownBy(() -> projectService.update(
                SLUG,
                REGISTERED_BY,
                updateRequestWithDescription(descriptionMd)
        )).isInstanceOfSatisfying(
                InvalidDescriptionMediaException.class,
                error -> assertThat(error.getErrorCode())
                        .isEqualTo(ProjectErrorCode.PROJECT_INVALID_DESCRIPTION_MEDIA)
        );

        verify(projectRepository, never()).update(any(Project.class), eq(TECH_TAG_IDS), anyList());
    }

    @Test
    @DisplayName("없는 프로젝트를 수정하면 404를 던진다.")
    void rejectsUpdateOfMissingProject() {
        when(projectRepository.findActiveById(PROJECT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.update(SLUG, REGISTERED_BY, updateRequest()))
                .isInstanceOfSatisfying(EntityNotFoundException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND));
    }

    @Test
    @DisplayName("다른 사람의 프로젝트를 수정하면, 존재 여부를 숨기고 404를 던진다.")
    void rejectsUpdateByNonRegistrant() {
        givenOwnedProject(existingProject(ApprovalStatus.APPROVED));

        assertThatThrownBy(() -> projectService.update(SLUG, OTHER_USER_ID, updateRequest()))
                .isInstanceOfSatisfying(EntityNotFoundException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_NOT_FOUND));

        verify(projectRepository, never()).update(any(), anyList(), anyList());
    }

    @Test
    @DisplayName("다른 프로젝트가 등록한 리포지토리로 바꾸면 409를 던진다.")
    void rejectsUpdateToDuplicateGithubRepository() {
        givenOwnedProject(existingProject(ApprovalStatus.APPROVED));
        when(projectRepository.existsByGithubRepositoryUrlExcluding(GITHUB_REPOSITORY_URL, PROJECT_ID))
                .thenReturn(true);

        assertThatThrownBy(() -> projectService.update(SLUG, REGISTERED_BY, updateRequest()))
                .isInstanceOfSatisfying(DuplicateEntityException.class, error -> assertThat(error.getErrorCode())
                        .isEqualTo(ProjectErrorCode.PROJECT_DUPLICATE_GITHUB_REPOSITORY));
    }

    @Test
    @DisplayName("이미 팀원인 사용자가 탈퇴했어도, 목록에 그대로 두면 수정할 수 있다.")
    void keepsWithdrawnMemberAlreadyOnProject() {
        givenOwnedProject(existingProject(ApprovalStatus.APPROVED));
        givenMemberAccount(MEMBER_HANDLE, MEMBER_ID, UserStatus.DELETED);
        givenMemberAccount("@dhyepark", REGISTERED_BY, UserStatus.ACTIVE);
        when(projectRepository.findMemberIds(PROJECT_ID)).thenReturn(List.of(REGISTERED_BY, MEMBER_ID));
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        when(projectRepository.update(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        projectService.update(SLUG, REGISTERED_BY, updateRequest());

        verify(userProfileRepository, never()).findByUserId(MEMBER_ID);
    }

    @Test
    @DisplayName("탈퇴한 사용자를 팀원으로 새로 추가하면 400을 던진다.")
    void rejectsWithdrawnMemberNewlyAdded() {
        givenOwnedProject(existingProject(ApprovalStatus.APPROVED));
        givenMemberAccount(MEMBER_HANDLE, MEMBER_ID, UserStatus.DELETED);
        givenMemberAccount("@dhyepark", REGISTERED_BY, UserStatus.ACTIVE);
        when(projectRepository.findMemberIds(PROJECT_ID)).thenReturn(List.of(REGISTERED_BY));
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));

        assertThatThrownBy(() -> projectService.update(SLUG, REGISTERED_BY, updateRequest()))
                .isInstanceOfSatisfying(InvalidProjectMemberException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ProjectErrorCode.PROJECT_INVALID_MEMBER));
    }

    @Test
    @DisplayName("이미 달려 있던 기술 스택은 비활성이어도 그대로 둘 수 있고, 새로 추가하는 것만 검사한다.")
    void keepsInactiveTechTagAlreadyOnProject() {
        givenOwnedProject(existingProject(ApprovalStatus.APPROVED));
        givenMemberAccount(MEMBER_HANDLE, MEMBER_ID, UserStatus.ACTIVE);
        givenMember("@dhyepark", REGISTERED_BY, UserType.WOOWACOURSE_CREW);
        when(userProfileRepository.findByUserId(MEMBER_ID))
                .thenReturn(Optional.of(profile(MEMBER_ID, UserType.WOOWACOURSE_CREW)));
        when(projectRepository.findTechTagIds(PROJECT_ID)).thenReturn(List.of(1L));
        when(techTagRepository.findAllActiveByIds(List.of(2L))).thenReturn(activeTags(2L));
        when(projectRepository.update(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        projectService.update(SLUG, REGISTERED_BY, updateRequest());

        verify(techTagRepository).findAllActiveByIds(List.of(2L));
    }

    @Test
    @DisplayName("배포 URL 없이 운영 중으로 수정하면 400을 던지고, 조회 외에는 아무것도 하지 않는다.")
    void rejectsUpdateToOperatingWithoutDeploymentUrl() {
        givenOwnedProject(existingProject(ApprovalStatus.APPROVED));

        assertThatThrownBy(() -> projectService.update(
                SLUG,
                REGISTERED_BY,
                updateRequest(null, ServiceStatus.OPERATING)
        ))
                .isInstanceOfSatisfying(DomainValidationException.class, error -> assertThat(error.getErrorCode())
                        .isEqualTo(ProjectErrorCode.PROJECT_INVALID_SERVICE_STATUS));

        verifyNoInteractions(techTagRepository, mediaMetadataRepository);
    }

    private void givenOwnedProject(Project project) {
        when(projectRepository.findActiveById(PROJECT_ID)).thenReturn(Optional.of(project));
    }

    private void givenValidProjectUpdate(Project project) {
        givenOwnedProject(project);
        givenMemberAccount(MEMBER_HANDLE, MEMBER_ID, UserStatus.ACTIVE);
        givenMember("@dhyepark", REGISTERED_BY, UserType.WOOWACOURSE_CREW);
        when(userProfileRepository.findByUserId(MEMBER_ID))
                .thenReturn(Optional.of(profile(MEMBER_ID, UserType.WOOWACOURSE_CREW)));
        when(techTagRepository.findAllActiveByIds(TECH_TAG_IDS)).thenReturn(activeTags(1L, 2L));
        when(projectRepository.update(any(Project.class), eq(TECH_TAG_IDS), anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static Project existingProject(ApprovalStatus approvalStatus) {
        return existingProject(approvalStatus, null);
    }

    private static Project existingProject(ApprovalStatus approvalStatus, Long thumbnailMediaId) {
        return existingProject(approvalStatus, thumbnailMediaId, null);
    }

    private static Project existingProject(
            ApprovalStatus approvalStatus,
            Long thumbnailMediaId,
            String descriptionMd
    ) {
        return Project.builder()
                .id(PROJECT_ID)
                .cohort(Cohort.COHORT_6)
                .registeredBy(REGISTERED_BY)
                .teamName(new TeamName("루프팀"))
                .slug(new Slug("loop"))
                .title(new Title("루프 (Loop)"))
                .tagline("한 줄 소개")
                .descriptionMd(descriptionMd)
                .serviceStatus(ServiceStatus.CLOSED)
                .approvalStatus(approvalStatus)
                .githubRepositoryUrl(GITHUB_REPOSITORY_URL)
                .thumbnailMediaId(thumbnailMediaId)
                .build();
    }

    private static Project existingProjectWithLogo(Long logoMediaId) {
        Project project = existingProject(ApprovalStatus.APPROVED);
        return Project.builder()
                .id(project.getId())
                .cohort(project.getCohort())
                .registeredBy(project.getRegisteredBy())
                .teamName(project.getTeamName())
                .slug(project.getSlug())
                .title(project.getTitle())
                .tagline(project.getTagline())
                .serviceStatus(project.getServiceStatus())
                .approvalStatus(project.getApprovalStatus())
                .githubRepositoryUrl(project.getGithubRepositoryUrl())
                .logoMediaId(logoMediaId)
                .build();
    }

    private static ProjectUpdateRequest updateRequest() {
        return updateRequest("https://loop.team", ServiceStatus.OPERATING);
    }

    private static ProjectUpdateRequest updateRequest(long thumbnailMediaId) {
        return new ProjectUpdateRequest(
                "루프 (Loop)",
                "루프팀",
                "바뀐 한 줄 소개",
                6,
                thumbnailMediaId,
                GITHUB_REPOSITORY_URL.value(),
                "https://loop.team",
                DESCRIPTION,
                ServiceStatus.OPERATING,
                TECH_TAG_IDS,
                List.of("@dhyepark", MEMBER_HANDLE)
        );
    }

    private static ProjectUpdateRequest updateRequestWithDescription(String descriptionMd) {
        return new ProjectUpdateRequest(
                "루프 (Loop)",
                "루프팀",
                "바뀐 한 줄 소개",
                6,
                null,
                GITHUB_REPOSITORY_URL.value(),
                "https://loop.team",
                descriptionMd,
                ServiceStatus.OPERATING,
                TECH_TAG_IDS,
                List.of("@dhyepark", MEMBER_HANDLE)
        );
    }

    private static ProjectUpdateRequest updateRequestWithoutThumbnail() {
        ProjectUpdateRequest request = new ProjectUpdateRequest();
        request.setTitle("루프 (Loop)");
        request.setTeamName("루프팀");
        request.setTagline("바뀐 한 줄 소개");
        request.setCohort(6);
        request.setGithubRepositoryUrl(GITHUB_REPOSITORY_URL.value());
        request.setDeploymentUrl("https://loop.team");
        request.setDescriptionMd(DESCRIPTION);
        request.setServiceStatus(ServiceStatus.OPERATING);
        request.setTechTagIds(TECH_TAG_IDS);
        request.setMemberHandles(List.of("@dhyepark", MEMBER_HANDLE));
        return request;
    }

    private static ProjectUpdateRequest updateRequest(String deploymentUrl, ServiceStatus serviceStatus) {
        return new ProjectUpdateRequest(
                "루프 (Loop)",
                "루프팀",
                "바뀐 한 줄 소개",
                6,
                null,
                GITHUB_REPOSITORY_URL.value(),
                deploymentUrl,
                DESCRIPTION,
                serviceStatus,
                TECH_TAG_IDS,
                List.of("@dhyepark", MEMBER_HANDLE)
        );
    }

    private static ProjectCreateRequest request(List<String> memberHandles) {
        return request(6, null, TECH_TAG_IDS, memberHandles, DESCRIPTION);
    }

    private static ProjectCreateRequest requestWithDescription(String descriptionMd) {
        return request(6, null, TECH_TAG_IDS, List.of(MEMBER_HANDLE), descriptionMd);
    }

    private static ProjectCreateRequest request(int cohort, Long thumbnailMediaId, List<Long> techTagIds) {
        return request(cohort, thumbnailMediaId, techTagIds, List.of(MEMBER_HANDLE), DESCRIPTION);
    }

    private static ProjectCreateRequest request(
            int cohort,
            Long thumbnailMediaId,
            List<Long> techTagIds,
            List<String> memberHandles,
            String descriptionMd
    ) {
        return request(cohort, thumbnailMediaId, techTagIds, memberHandles, descriptionMd, ServiceStatus.OPERATING);
    }

    private static ProjectCreateRequest request(
            int cohort,
            Long thumbnailMediaId,
            List<Long> techTagIds,
            List<String> memberHandles,
            String descriptionMd,
            ServiceStatus serviceStatus
    ) {
        return new ProjectCreateRequest(
                "루프 (Loop)",
                "루프팀",
                "스프린트 회고와 액션 아이템을 하나로 엮은 실시간 협업 도구",
                cohort,
                thumbnailMediaId,
                null,
                "https://github.com/woowacourse-teams/2026-loop",
                "https://loop.team",
                descriptionMd,
                serviceStatus,
                techTagIds,
                memberHandles,
                null
        );
    }

    private static ProjectCreateRequest withLogo(ProjectCreateRequest request, Long logoImageId) {
        return new ProjectCreateRequest(
                request.title(),
                request.teamName(),
                request.tagline(),
                request.cohort(),
                request.thumbnailImageId(),
                logoImageId,
                request.githubRepositoryUrl(),
                request.deploymentUrl(),
                request.descriptionMd(),
                request.serviceStatus(),
                request.techTagIds(),
                request.memberHandles(),
                request.teamBlogUrls()
        );
    }

    private static ProjectCreateRequest withTeamBlogUrls(ProjectCreateRequest request, List<String> teamBlogUrls) {
        return new ProjectCreateRequest(
                request.title(),
                request.teamName(),
                request.tagline(),
                request.cohort(),
                request.thumbnailImageId(),
                request.logoImageId(),
                request.githubRepositoryUrl(),
                request.deploymentUrl(),
                request.descriptionMd(),
                request.serviceStatus(),
                request.techTagIds(),
                request.memberHandles(),
                teamBlogUrls
        );
    }

    private static List<TechTag> activeTags(Long... ids) {
        return java.util.Arrays.stream(ids)
                .map(id -> TechTag.builder().id(id).slug("tag-" + id).displayName("Tag" + id).active(true).build())
                .toList();
    }

    private static MediaMetadata thumbnail(Long uploadedBy, MediaPurpose purpose, MediaStatus status) {
        return media(THUMBNAIL_ID, uploadedBy, purpose, status);
    }

    private static MediaMetadata media(Long id, Long uploadedBy, MediaPurpose purpose, MediaStatus status) {
        return MediaMetadata.reconstitute(
                id,
                uploadedBy,
                purpose,
                "media/test/" + id + ".webp",
                "thumbnail.webp",
                "image/webp",
                1024L,
                status,
                NOW.plusSeconds(600),
                null,
                NOW,
                NOW,
                NOW
        );
    }

    private static Project withId(Project project, Long id) {
        return Project.builder()
                .id(id)
                .cohort(project.getCohort())
                .registeredBy(project.getRegisteredBy())
                .teamName(project.getTeamName())
                .slug(project.getSlug())
                .title(project.getTitle())
                .tagline(project.getTagline())
                .serviceStatus(project.getServiceStatus())
                .approvalStatus(project.getApprovalStatus())
                .descriptionMd(project.getDescriptionMd())
                .githubRepositoryUrl(project.getGithubRepositoryUrl())
                .deploymentUrl(project.getDeploymentUrl())
                .thumbnailMediaId(project.getThumbnailMediaId())
                .build();
    }

    private static SearchHit searchHit(Long projectId) {
        return new SearchHit(1L, "key", projectId, "repo", "제목", "요약", "github-pr",
                ResourceTrack.BE, "https://example.com", 0.5, List.of());
    }
}
