package com.shoutoutz.api.project.application;

import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_DESCRIPTION_MEDIA_NOT_READY;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_DUPLICATE_GITHUB_REPOSITORY;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_DUPLICATE_SLUG;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_DUPLICATE_TECH_TAG;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_INVALID_DESCRIPTION_MEDIA;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_INVALID_LOGO;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_INVALID_MEMBER;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_INVALID_TECH_TAG;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_INVALID_THUMBNAIL;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_LOGO_NOT_READY;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_NOT_FOUND;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_RESTORE_DEADLINE_EXPIRED;
import static com.shoutoutz.api.project.domain.ProjectErrorCode.PROJECT_THUMBNAIL_NOT_READY;
import static com.shoutoutz.api.user.domain.account.UserErrorCode.USER_NOT_FOUND;

import com.shoutoutz.api.cohort.domain.Cohort;
import com.shoutoutz.api.common.embedding.EmbeddingException;
import com.shoutoutz.api.common.exception.custom.ConflictException;
import com.shoutoutz.api.common.exception.custom.DuplicateEntityException;
import com.shoutoutz.api.common.exception.custom.EntityNotFoundException;
import com.shoutoutz.api.common.exception.custom.ServiceUnavailableException;
import com.shoutoutz.api.media.application.MediaUrlResolver;
import com.shoutoutz.api.media.domain.MediaMetadata;
import com.shoutoutz.api.media.domain.MediaMetadataRepository;
import com.shoutoutz.api.media.domain.MediaPurpose;
import com.shoutoutz.api.media.domain.MediaStatus;
import com.shoutoutz.api.media.infrastructure.s3.MediaVariant;
import com.shoutoutz.api.project.application.dto.UserProjectItem;
import com.shoutoutz.api.project.application.dto.UserProjectResult;
import com.shoutoutz.api.project.domain.ApprovalStatus;
import com.shoutoutz.api.project.domain.BlogSourceRepository;
import com.shoutoutz.api.project.domain.DeletedProject;
import com.shoutoutz.api.project.domain.DeploymentUrl;
import com.shoutoutz.api.project.domain.DescriptionMediaReferences;
import com.shoutoutz.api.project.domain.GithubRepositoryUrl;
import com.shoutoutz.api.project.domain.ProjectApprovalHistory;
import com.shoutoutz.api.project.domain.ProjectApprovalHistoryRepository;
import com.shoutoutz.api.project.domain.Project;
import com.shoutoutz.api.project.domain.ProjectCursor;
import com.shoutoutz.api.project.domain.ProjectDeletion;
import com.shoutoutz.api.project.domain.ProjectDeletionRepository;
import com.shoutoutz.api.project.domain.ProjectDetail;
import com.shoutoutz.api.project.domain.ProjectFilterCondition;
import com.shoutoutz.api.project.domain.ProjectFilterOptions;
import com.shoutoutz.api.project.domain.ProjectMemberProfile;
import com.shoutoutz.api.project.domain.KeywordCandidates;
import com.shoutoutz.api.project.domain.NormalizedKeyword;
import com.shoutoutz.api.project.domain.ProjectMembers;
import com.shoutoutz.api.project.domain.ProjectPage;
import com.shoutoutz.api.project.domain.ProjectRepository;
import com.shoutoutz.api.project.domain.ProjectSearchCondition;
import com.shoutoutz.api.project.domain.ProjectSort;
import com.shoutoutz.api.project.domain.ProjectSummary;
import com.shoutoutz.api.project.domain.PublicProjectName;
import com.shoutoutz.api.project.domain.RestorableProject;
import com.shoutoutz.api.project.domain.RestoredProject;
import com.shoutoutz.api.project.domain.Slug;
import com.shoutoutz.api.project.domain.TeamBlogUrls;
import com.shoutoutz.api.project.domain.TeamName;
import com.shoutoutz.api.project.domain.Title;
import com.shoutoutz.api.project.domain.TopicAliases;
import com.shoutoutz.api.project.domain.exception.InvalidDescriptionMediaException;
import com.shoutoutz.api.project.domain.exception.InvalidLogoException;
import com.shoutoutz.api.project.domain.exception.InvalidProjectCursorException;
import com.shoutoutz.api.project.domain.exception.InvalidProjectMemberException;
import com.shoutoutz.api.project.domain.exception.InvalidTechTagException;
import com.shoutoutz.api.project.domain.exception.InvalidThumbnailException;
import com.shoutoutz.api.project.domain.exception.ProjectRegistrationForbiddenException;
import com.shoutoutz.api.project.presentation.dto.request.ProjectCreateRequest;
import com.shoutoutz.api.project.presentation.dto.request.ProjectFilterOptionsRequest;
import com.shoutoutz.api.project.presentation.dto.request.ProjectFindAllRequest;
import com.shoutoutz.api.project.presentation.dto.request.ProjectUpdateRequest;
import com.shoutoutz.api.project.presentation.dto.request.UserProjectFindRequest;
import com.shoutoutz.api.project.presentation.dto.response.ProjectCreateResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectDetailResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectFilterOptionsResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectFindAllResponse;
import com.shoutoutz.api.project.presentation.dto.response.ProjectUpdateResponse;
import com.shoutoutz.api.projectresource.application.ProjectResourceLinkRepository;
import com.shoutoutz.api.projectresource.application.ProjectResourceQueryRepository;
import com.shoutoutz.api.projectresource.domain.ResourceTopic;
import com.shoutoutz.api.resourcesearch.application.search.ResourceSearchService;
import com.shoutoutz.api.resourcesearch.application.search.SearchHit;
import com.shoutoutz.api.techtag.domain.TechTagRepository;
import com.shoutoutz.api.user.domain.account.User;
import com.shoutoutz.api.user.domain.account.UserRepository;
import com.shoutoutz.api.user.domain.account.UserStatus;
import com.shoutoutz.api.user.application.UserAvatarUrlResolver;
import com.shoutoutz.api.user.domain.profile.UserProfile;
import com.shoutoutz.api.user.domain.profile.UserProfileRepository;
import com.shoutoutz.api.user.domain.profile.UserType;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectService {

    /**
     * 직접 검색에서 읽는 자료 수와 남기는 프로젝트 수. 벡터 검색은 맞는 자료가 없어도 가까운 자료를 돌려주므로,
     * 관련이 약한 프로젝트가 끝없이 붙지 않게 상한을 둔다. 실데이터에서 자료 100건이면 결과가 늘 30개를 채우고 뒤쪽 연관이 약해
     * 20건으로 줄였다. 데모 검색 로그를 보고 다시 정하는 초안 값이다.
     */
    private static final int DIRECT_SEARCH_RESOURCES = 20;
    private static final int DIRECT_SEARCH_PROJECTS = ProjectCursor.MAX_RANKED_IDS;
    private static final int LOGGED_PROJECTS = 10;
    private static final Pattern WHITESPACES = Pattern.compile("\\s+");

    private final ProjectRepository projectRepository;
    private final ProjectSlugResolver projectSlugResolver;
    private final TechTagRepository techTagRepository;
    private final MediaMetadataRepository mediaMetadataRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserRepository userRepository;
    private final ProjectApprovalHistoryRepository projectApprovalHistoryRepository;
    private final ProjectDeletionRepository projectDeletionRepository;
    private final UserProjectQueryRepository userProjectQueryRepository;
    private final MediaUrlResolver mediaUrlResolver;
    private final UserAvatarUrlResolver userAvatarUrlResolver;
    private final BlogSourceRepository blogSourceRepository;
    private final TopicAliases topicAliases;
    private final ProjectResourceQueryRepository projectResourceQueryRepository;
    private final ProjectResourceLinkRepository projectResourceLinkRepository;
    private final ResourceSearchService resourceSearchService;
    private final Clock clock;

    @Transactional
    public ProjectCreateResponse create(long registeredBy, ProjectCreateRequest request) {
        validateRegistrant(registeredBy);
        Project project = Project.register(
                Cohort.from(request.cohort()),
                registeredBy,
                new TeamName(request.teamName()),
                new Title(request.title()),
                request.tagline(),
                request.descriptionMd(),
                new GithubRepositoryUrl(request.githubRepositoryUrl()),
                request.deploymentUrl() == null ? null : new DeploymentUrl(request.deploymentUrl()),
                request.serviceStatus(),
                request.thumbnailImageId(),
                request.logoImageId()
        );
        validateGithubRepositoryNotDuplicated(project.getGithubRepositoryUrl());
        validateSlugNotDuplicated(project.getSlug());
        validateTechTags(request.techTagIds());
        validateThumbnail(request.thumbnailImageId(), registeredBy);
        validateLogo(request.logoImageId(), registeredBy);
        validateDescriptionMediaUrls(request.descriptionMd());
        validateDescriptionMedia(request.descriptionMd(), registeredBy);
        List<Long> memberIds = request.memberHandles().stream()
                .map(this::resolveMemberId)
                .toList();
        ProjectMembers members = ProjectMembers.of(memberIds);
        TeamBlogUrls teamBlogUrls = TeamBlogUrls.of(request.teamBlogUrls());

        Project savedProject = projectRepository.save(project, request.techTagIds(), members.getUserIds());
        blogSourceRepository.attachUnregistered(savedProject.getId(), savedProject.getGithubRepositoryUrl());
        blogSourceRepository.syncServiceInputs(savedProject.getId(), teamBlogUrls);
        projectResourceLinkRepository.link(savedProject.getId(), savedProject.getGithubRepositoryUrl());
        projectApprovalHistoryRepository.save(
                ProjectApprovalHistory.initial(savedProject.getId(), clock.instant())
        );
        return new ProjectCreateResponse(savedProject.getSlug().value());
    }

    /**
     * 작성자가 프로젝트를 수정한다.
     * 반려된 프로젝트를 수정하면 재심사 요청으로 보고 승인 대기로 되돌린다.
     * 기술 스택과 팀원은 받은 목록으로 통째로 바꾼다.
     * 팀 블로그 주소는 필드를 보낸 경우에만 받은 목록으로 맞춘다.
     * 레포 주소가 바뀌면, 바뀐 레포 주소로 넣어 둔 프로젝트 없는 팀 블로그를 이 프로젝트에 이어 붙인다.
     * 수집한 기술 자료와 전체 경험 카드는 수정할 때마다 지금 레포 주소와 팀 블로그 주소로 다시 잇는다(팀 블로그를 더하면 그 글도 이어진다).
     * 레포 주소가 바뀌면 예전 레포의 자료와 카드는 먼저 푼다.
     */
    @Transactional
    public ProjectUpdateResponse update(String slug, long loginUserId, ProjectUpdateRequest request) {
        long projectId = projectSlugResolver.resolveId(slug);
        Project project = findOwnedProject(projectId, loginUserId);
        Long thumbnailMediaId = request.isThumbnailImageIdProvided()
                ? request.thumbnailImageId()
                : project.getThumbnailMediaId();
        Long logoMediaId = request.isLogoImageIdProvided()
                ? request.logoImageId()
                : project.getLogoMediaId();
        String descriptionMd = normalizeDescriptionReferences(project, request.descriptionMd());
        validateDescriptionMediaUrls(descriptionMd);
        Project updated = project.update(
                Cohort.from(request.cohort()),
                new TeamName(request.teamName()),
                new Title(request.title()),
                request.tagline(),
                descriptionMd,
                new GithubRepositoryUrl(request.githubRepositoryUrl()),
                request.deploymentUrl() == null ? null : new DeploymentUrl(request.deploymentUrl()),
                request.serviceStatus(),
                thumbnailMediaId,
                logoMediaId
        );
        validateGithubRepositoryNotDuplicated(updated.getGithubRepositoryUrl(), projectId);
        validateTechTags(request.techTagIds(), projectRepository.findTechTagIds(projectId));
        if (request.isThumbnailImageIdProvided()) {
            validateThumbnail(request.thumbnailImageId(), loginUserId);
        }
        if (!Objects.equals(logoMediaId, project.getLogoMediaId())) {
            validateLogo(logoMediaId, loginUserId);
        }
        validateDescriptionMedia(descriptionMd, loginUserId);
        List<Long> memberIds = resolveMemberIds(request.memberHandles(), projectRepository.findMemberIds(projectId));
        ProjectMembers members = ProjectMembers.of(memberIds);
        TeamBlogUrls teamBlogUrls = request.isTeamBlogUrlsProvided()
                ? TeamBlogUrls.of(request.teamBlogUrls())
                : null;

        Project savedProject = projectRepository.update(updated, request.techTagIds(), members.getUserIds());
        boolean repositoryChanged = !updated.getGithubRepositoryUrl().equals(project.getGithubRepositoryUrl());
        if (repositoryChanged) {
            blogSourceRepository.attachUnregistered(projectId, updated.getGithubRepositoryUrl());
        }
        if (teamBlogUrls != null) {
            blogSourceRepository.syncServiceInputs(projectId, teamBlogUrls);
        }
        if (repositoryChanged) {
            projectResourceLinkRepository.unlink(projectId, project.getGithubRepositoryUrl());
        }
        projectResourceLinkRepository.link(projectId, updated.getGithubRepositoryUrl());
        if (project.getApprovalStatus() == ApprovalStatus.REJECTED
                && savedProject.getApprovalStatus() == ApprovalStatus.PENDING) {
            projectApprovalHistoryRepository.save(
                    ProjectApprovalHistory.resubmission(projectId, loginUserId, clock.instant())
            );
        }
        return ProjectUpdateResponse.from(savedProject);
    }

    /**
     * 승인된 프로젝트 목록을 검색어, 필터, 정렬 조건으로 한 페이지 조회한다.
     * 요청 값은 기본값과 검증을 거친 resolved 메서드로만 꺼내 쓴다.
     * 트랜잭션으로 묶지 않는다. 직접 검색은 외부 임베딩 API 응답(읽기 제한 30초)을 기다리는데, 트랜잭션 안이면 그동안 DB 커넥션을
     * 붙잡아 다른 API 가 커넥션을 기다리게 된다. 각 조회는 커넥션을 짧게 쓰고 바로 돌려준다.
     * 조회는 모두 읽기 한 번씩이고, PostgreSQL 기본 격리 수준(READ COMMITTED)에서는 한 트랜잭션 안에서도 조회마다 시점이 달라
     * 묶지 않아도 읽는 결과의 일관성은 같다.
     */
    public ProjectFindAllResponse findAll(ProjectFindAllRequest request) {
        return findAll(request, null);
    }

    public ProjectFindAllResponse findAll(ProjectFindAllRequest request, Long viewerId) {
        long startedAt = System.nanoTime();
        ProjectSort sort = request.resolvedSort();
        ResolvedKeyword resolved = resolveKeyword(new ProjectSearchCondition(
                request.keyword(),
                request.resolvedCohorts(),
                request.resolvedTechTagIds(),
                request.topicId(),
                sort,
                request.resolvedSize(),
                request.resolvedCursor()
        ));
        ProjectSearchCondition condition = resolved.condition();
        validateRankedCursor(condition);
        ProjectPage page = viewerId == null
                ? projectRepository.findAll(condition)
                : projectRepository.findAll(condition, viewerId);
        ProjectCursor nextCursor = nextCursor(condition, page, request.keyword());
        Map<Long, URI> mediaUrls = resolveProjectMediaUrls(page.items());
        Map<Long, String> userAvatarUrls = resolveProjectSummaryUserAvatarUrls(page.items());
        String searchId = null;
        if (request.keyword() != null) {
            searchId = UUID.randomUUID().toString();
            logSearch(searchId, request, resolved, page, System.nanoTime() - startedAt);
        }
        return ProjectFindAllResponse.of(
                page,
                nextCursor == null ? null : ProjectCursorCodec.encode(nextCursor),
                mediaUrls,
                userAvatarUrls,
                resolved.matchedTopic(),
                searchId,
                resolved.matchedResources()
        );
    }

    /**
     * 순위 목록으로 조회하면 다음 페이지도 같은 목록을 이어 읽도록 순위 목록과 마지막 카드의 위치를 커서에 담는다.
     */
    private ProjectCursor nextCursor(ProjectSearchCondition condition, ProjectPage page, String keyword) {
        if (!page.hasNext() || page.items().isEmpty()) {
            return null;
        }
        if (isRanked(condition)) {
            long lastId = page.items().getLast().id();
            return ProjectCursor.ranked(
                    condition.projectIds(),
                    condition.projectIds().indexOf(lastId) + 1,
                    NormalizedKeyword.of(keyword).fingerprint()
            );
        }
        return page.nextCursor(condition.sort());
    }

    /**
     * 순위 목록으로 조회하는데 순위 목록이 없는 커서가 오면 이어 읽을 위치를 알 수 없다.
     * 검색어를 바꾸면서 다른 결과의 커서를 함께 보낸 경우라 처음부터 다시 요청해야 한다.
     */
    private static void validateRankedCursor(ProjectSearchCondition condition) {
        ProjectCursor cursor = condition.cursor();
        if (isRanked(condition) && cursor != null && !cursor.isRanked()) {
            throw new InvalidProjectCursorException();
        }
    }

    /**
     * 검색어를 바꾸면서 이전 검색의 커서를 함께 보내면 다른 검색의 결과를 이어 읽게 되므로 거부한다.
     */
    private static void validateSameKeyword(ProjectCursor cursor, String keyword) {
        if (keyword == null || !NormalizedKeyword.of(keyword).fingerprint().equals(cursor.keywordKey())) {
            throw new InvalidProjectCursorException();
        }
    }

    private static boolean isRanked(ProjectSearchCondition condition) {
        return condition.sort() == ProjectSort.RELEVANCE
                && condition.projectIds() != null
                && !condition.projectIds().isEmpty();
    }

    /**
     * 검색 품질을 나중에 실제 사용 기록으로 평가하기 위해, 검색어로 조회할 때마다 한 줄을 남긴다.
     * 화면의 결과 클릭 기록과는 searchId로 잇는다. 줄바꿈과 따옴표를 정리해 검색어가 로그 형식을 깨지 못하게 한다.
     */
    private void logSearch(
            String searchId,
            ProjectFindAllRequest request,
            ResolvedKeyword resolved,
            ProjectPage page,
            long elapsedNanos
    ) {
        String keyword = WHITESPACES.matcher(request.keyword().strip()).replaceAll(" ")
                .toLowerCase(Locale.ROOT)
                .replace("\"", "'");
        List<Long> topProjectIds = page.items().stream()
                .map(ProjectSummary::id)
                .limit(LOGGED_PROJECTS)
                .toList();
        log.info("project_search searchId={} keyword=\"{}\" match={} topicId={} sort={} firstPage={} "
                        + "cohorts={} techTagIds={} totalCount={} topProjectIds={} "
                        + "resourceSearchMs={} resourceSearchFailed={} totalMs={}",
                searchId,
                keyword,
                resolved.match(),
                resolved.condition().topicId(),
                request.resolvedSort(),
                request.cursor() == null,
                request.resolvedCohorts(),
                request.resolvedTechTagIds(),
                page.totalCount(),
                topProjectIds,
                resolved.resourceSearchMillis(),
                resolved.resourceSearchFailed(),
                elapsedNanos / 1_000_000);
    }

    /**
     * 프로젝트 탭 검색어를 해석한다. 기술 주제를 함께 고르면 주제 안에서 부분 일치로 찾으므로 해석하지 않는다.
     * 검색어가 공개 프로젝트 이름과 같으면 그 프로젝트로 가려는 입력으로 보고, 검색어 대신 그 프로젝트들만 조회한다.
     * 이름이 아니고 기술 주제 별칭과 맞는 주제가 하나면, 사이드바에서 그 주제를 고른 것과 같게 조회하고 해석한 주제를 알린다.
     * 둘 다 아니면 글자 일치와 자료 검색으로 직접 찾는다.
     * 순위 목록 커서로 다음 페이지를 요청하면 다시 해석하지 않고 커서의 순위 목록을 이어 읽는다.
     */
    private ResolvedKeyword resolveKeyword(ProjectSearchCondition condition) {
        ProjectCursor cursor = condition.cursor();
        if (cursor != null && cursor.isRanked()) {
            validateSameKeyword(cursor, condition.keyword());
            return ResolvedKeyword.of(condition.onlyProjects(cursor.rankedIds()), KeywordMatch.CONTINUED);
        }
        if (condition.keyword() == null) {
            return ResolvedKeyword.of(condition, KeywordMatch.NONE);
        }
        if (condition.topicId() != null) {
            return ResolvedKeyword.of(condition, KeywordMatch.IN_TOPIC);
        }
        NormalizedKeyword keyword = NormalizedKeyword.of(condition.keyword());
        if (keyword.isEmpty()) {
            return ResolvedKeyword.of(condition, KeywordMatch.PLAIN);
        }
        List<Long> nameMatchedIds = PublicProjectName.pointedBy(projectRepository.findPublicProjectNames(), keyword)
                .stream()
                .map(PublicProjectName::id)
                .toList();
        if (!nameMatchedIds.isEmpty()) {
            return ResolvedKeyword.of(condition.onlyProjects(nameMatchedIds), KeywordMatch.PROJECT_NAME);
        }
        Optional<ResourceTopic> matchedTopic = topicAliases.match(keyword)
                .flatMap(projectResourceQueryRepository::findTopic);
        if (matchedTopic.isPresent()) {
            return new ResolvedKeyword(
                    condition.inTopic(matchedTopic.get().topicId()),
                    KeywordMatch.TOPIC,
                    matchedTopic.get(),
                    Map.of(),
                    null,
                    false
            );
        }
        long resourceSearchStartedAt = System.nanoTime();
        ResourceSearchResult resourceSearch = searchResourceProjectIds(condition.keyword());
        List<Long> resourceProjectIds = List.copyOf(resourceSearch.firstHitByProject().keySet());
        KeywordCandidates candidates = new KeywordCandidates(
                projectRepository.findKeywordCandidates(condition.filter(), resourceProjectIds),
                resourceProjectIds
        );
        return new ResolvedKeyword(
                condition.onlyProjects(candidates.rankedIds(DIRECT_SEARCH_PROJECTS)),
                KeywordMatch.SEARCH,
                null,
                resourceSearch.firstHitByProject(),
                (System.nanoTime() - resourceSearchStartedAt) / 1_000_000,
                resourceSearch.failed()
        );
    }

    /**
     * 프로젝트마다 자료 검색에 처음 나온 자료를, 프로젝트가 처음 나온 순서대로 모은다. 팀이 없는 자료(테코톡 등)는 건너뛴다.
     * 처음 나온 자료가 그 프로젝트의 근거 자료가 된다.
     * 외부 임베딩 호출이 실패하거나 자료 검색이 시간 제한, 동시 실행 상한에 걸리면 자료 검색 없이 글자 일치 결과만 보여 주고,
     * 실패는 로그로 남긴다.
     */
    private ResourceSearchResult searchResourceProjectIds(String keyword) {
        try {
            Map<Long, SearchHit> firstHitByProject = new LinkedHashMap<>();
            resourceSearchService.search(keyword, null, DIRECT_SEARCH_RESOURCES).stream()
                    .filter(hit -> hit.projectId() != null)
                    .forEach(hit -> firstHitByProject.putIfAbsent(hit.projectId(), hit));
            return new ResourceSearchResult(Collections.unmodifiableMap(firstHitByProject), false);
        } catch (EmbeddingException exception) {
            log.warn("Project direct search without resource search: errorCode={}, httpStatus={}",
                    exception.errorCode(), exception.httpStatus());
            return new ResourceSearchResult(Map.of(), true);
        } catch (ServiceUnavailableException exception) {
            log.warn("Project direct search without resource search: errorCode={}", exception.getErrorCode());
            return new ResourceSearchResult(Map.of(), true);
        }
    }

    /**
     * 검색어를 어떤 경로로 해석했는지. 검색 로그에서 경로별 클릭률과 재검색률을 나눠 보는 기준이다.
     */
    private enum KeywordMatch {
        NONE,
        CONTINUED,
        IN_TOPIC,
        PLAIN,
        PROJECT_NAME,
        TOPIC,
        SEARCH
    }

    /**
     * @param matchedTopic         검색어를 기술 주제로 해석했을 때의 주제. 아니면 null
     * @param matchedResources     직접 검색에서 프로젝트 id별 근거 자료. 직접 검색이 아니면 비어 있다
     * @param resourceSearchMillis 직접 검색의 자료 검색과 후보 조회 시간. 직접 검색이 아니면 null
     */
    private record ResolvedKeyword(
            ProjectSearchCondition condition,
            KeywordMatch match,
            ResourceTopic matchedTopic,
            Map<Long, SearchHit> matchedResources,
            Long resourceSearchMillis,
            boolean resourceSearchFailed
    ) {

        static ResolvedKeyword of(ProjectSearchCondition condition, KeywordMatch match) {
            return new ResolvedKeyword(condition, match, null, Map.of(), null, false);
        }
    }

    /**
     * @param firstHitByProject 프로젝트가 자료 검색에 처음 나온 순서를 지키는 불변 맵
     */
    private record ResourceSearchResult(Map<Long, SearchHit> firstHitByProject, boolean failed) {
    }

    /**
     * 사용자가 참여한 프로젝트를 최신순으로 조회한다.
     * 본인 조회일 때만 모든 승인 상태의 프로젝트를 포함하고, 탈퇴한 사용자의 프로젝트는 공개하지 않는다.
     */
    @Transactional(readOnly = true)
    public UserProjectResult findAllByUser(String handle, UserProjectFindRequest request) {
        return findAllByUser(handle, request, null);
    }

    @Transactional(readOnly = true)
    public UserProjectResult findAllByUser(
            String handle,
            UserProjectFindRequest request,
            Long viewerId
    ) {
        User user = userRepository.findByHandle(handle)
                .orElseThrow(() -> new EntityNotFoundException(USER_NOT_FOUND));
        if (user.isDeleted()) {
            return new UserProjectResult(List.of(), false, 0L, Map.of());
        }

        UserProjectResult result = viewerId == null
                ? userProjectQueryRepository.findAllByUserId(
                        user.getId(),
                        request.resolvedCursor(),
                        request.resolvedSize()
                )
                : userProjectQueryRepository.findAllByUserId(
                        user.getId(),
                        viewerId,
                        Objects.equals(user.getId(), viewerId),
                        request.resolvedCursor(),
                        request.resolvedSize()
                );
        return new UserProjectResult(
                result.projects(),
                result.hasNext(),
                result.totalCount(),
                resolveUserProjectMediaUrls(result.projects()),
                resolveUserProjectUserAvatarUrls(result.projects())
        );
    }

    /**
     * 필터 모달에 보여줄 기수 및 기술 스택 목록과, 각 항목을 골랐을 때 나오는 프로젝트 수를 조회한다.
     * 검색어는 프로젝트 이름, 한 줄 소개, 크루 이름의 부분 일치로만 센다. 목록 조회의 검색어 해석(이름과 저장소 이름 일치,
     * 기술 주제, 자료 검색)은 반영하지 않으므로, 검색어가 있으면 목록 전체 개수와 다를 수 있다.
     */
    @Transactional(readOnly = true)
    public ProjectFilterOptionsResponse findFilterOptions(ProjectFilterOptionsRequest request) {
        ProjectFilterOptions options = projectRepository.findFilterOptions(new ProjectFilterCondition(
                request.keyword(),
                request.resolvedCohorts(),
                request.resolvedTechTagIds()
        ));
        return ProjectFilterOptionsResponse.from(options);
    }

    /**
     * 승인된 프로젝트는 누구나, 승인되지 않았거나 삭제된 프로젝트는 등록자 본인만 조회할 수 있다.
     * slug 형식에 맞지 않는 값은 그런 프로젝트가 없는 것과 같으므로 404로 응답한다.
     */
    @Transactional(readOnly = true)
    public ProjectDetailResponse findDetail(String slug, Long loginUserId) {
        ProjectDetail detail = Slug.parse(slug)
                .flatMap(value -> projectRepository.findDetailBySlug(value, loginUserId))
                .filter(project -> project.isVisibleTo(loginUserId))
                .orElseThrow(() -> new EntityNotFoundException(PROJECT_NOT_FOUND));
        Map<Long, URI> mediaUrls = resolveProjectMediaUrls(detail);
        Map<Long, String> userAvatarUrls = resolveProjectMemberUserAvatarUrls(detail.members());
        String descriptionMd = mediaUrlResolver.replaceDescriptionReferences(
                detail.descriptionMd(),
                mediaUrls
        );
        if (descriptionMd == null && detail.descriptionMd() != null) {
            descriptionMd = detail.descriptionMd();
        }
        return ProjectDetailResponse.from(
                detail,
                mediaUrls,
                userAvatarUrls,
                descriptionMd,
                loginUserId
        );
    }

    private Map<Long, String> resolveProjectSummaryUserAvatarUrls(List<ProjectSummary> projects) {
        return userAvatarUrlResolver.resolveAll(projects.stream()
                .flatMap(project -> project.members().stream())
                .map(this::avatarReference)
                .toList());
    }

    private Map<Long, String> resolveUserProjectUserAvatarUrls(List<UserProjectItem> projects) {
        return userAvatarUrlResolver.resolveAll(projects.stream()
                .flatMap(project -> project.members().stream())
                .map(this::avatarReference)
                .toList());
    }

    private Map<Long, String> resolveProjectMemberUserAvatarUrls(List<ProjectMemberProfile> members) {
        return userAvatarUrlResolver.resolveAll(members.stream()
                .map(this::avatarReference)
                .toList());
    }

    private UserAvatarUrlResolver.AvatarReference avatarReference(ProjectMemberProfile member) {
        return new UserAvatarUrlResolver.AvatarReference(
                member.userId(),
                member.avatarImageId()
        );
    }

    private Map<Long, URI> resolveProjectMediaUrls(List<ProjectSummary> projects) {
        Set<Long> thumbnailIds = new HashSet<>();
        Set<Long> avatarIds = new HashSet<>();
        projects.forEach(project -> {
            if (project.thumbnailMediaId() != null) {
                thumbnailIds.add(project.thumbnailMediaId());
            }
            project.members().stream()
                    .map(ProjectMemberProfile::avatarImageId)
                    .filter(Objects::nonNull)
                    .forEach(avatarIds::add);
        });
        return resolveProjectListMediaUrls(thumbnailIds, avatarIds);
    }

    private Map<Long, URI> resolveUserProjectMediaUrls(List<UserProjectItem> projects) {
        Set<Long> thumbnailIds = new HashSet<>();
        Set<Long> avatarIds = new HashSet<>();
        projects.forEach(project -> {
            if (project.thumbnailMediaId() != null) {
                thumbnailIds.add(project.thumbnailMediaId());
            }
            project.members().stream()
                    .map(ProjectMemberProfile::avatarImageId)
                    .filter(Objects::nonNull)
                    .forEach(avatarIds::add);
        });
        return resolveProjectListMediaUrls(thumbnailIds, avatarIds);
    }

    private Map<Long, URI> resolveProjectListMediaUrls(Set<Long> thumbnailIds, Set<Long> avatarIds) {
        Map<Long, URI> mediaUrls = new HashMap<>();
        if (!thumbnailIds.isEmpty()) {
            mediaUrls.putAll(mediaUrlResolver.resolveAll(thumbnailIds, MediaVariant.DISPLAY));
        }
        if (!avatarIds.isEmpty()) {
            mediaUrls.putAll(mediaUrlResolver.resolveAll(avatarIds, MediaVariant.DISPLAY));
        }
        return Map.copyOf(mediaUrls);
    }

    private Map<Long, URI> resolveProjectMediaUrls(ProjectDetail detail) {
        Set<Long> mediaIds = new HashSet<>(
                DescriptionMediaReferences.extractMediaIds(detail.descriptionMd())
        );
        if (detail.thumbnailMediaId() != null) {
            mediaIds.add(detail.thumbnailMediaId());
        }
        if (detail.logoMediaId() != null) {
            mediaIds.add(detail.logoMediaId());
        }
        detail.members().stream()
                .map(com.shoutoutz.api.project.domain.ProjectMemberProfile::avatarImageId)
                .filter(java.util.Objects::nonNull)
                .forEach(mediaIds::add);
        return mediaUrlResolver.resolveAll(mediaIds);
    }

    private String normalizeDescriptionReferences(Project project, String descriptionMd) {
        List<Long> existingMediaIds = DescriptionMediaReferences.extractMediaIds(project.getDescriptionMd());
        if (existingMediaIds.isEmpty()) {
            return descriptionMd;
        }
        Map<Long, URI> mediaUrls = mediaUrlResolver.resolveAll(existingMediaIds);
        return mediaUrlResolver.replaceDescriptionUrlsWithReferences(descriptionMd, mediaUrls);
    }

    /**
     * 등록자 본인만 자신의 프로젝트를 삭제할 수 있다. (심사 중이어도 삭제 가능)
     * 프로젝트 삭제와 이력 기록은 같은 시각을 쓰고 한 트랜잭션으로 처리한다.
     */
    @Transactional
    public ProjectDeletion delete(String slug, long registeredBy) {
        long projectId = projectSlugResolver.resolveId(slug);
        Instant deletedAt = clock.instant();
        DeletedProject deletedProject = projectRepository.softDelete(projectId, registeredBy, deletedAt)
                .orElseThrow(() -> new EntityNotFoundException(PROJECT_NOT_FOUND));
        return projectDeletionRepository.save(ProjectDeletion.selfDelete(deletedProject, registeredBy, deletedAt));
    }

    /**
     * 등록자 본인만 복구 기한 안에 자신의 프로젝트를 복구할 수 있다. 승인 상태는 삭제 이전 값을 그대로 유지한다.
     * 프로젝트 복구와 이력 기록은 같은 시각을 쓰고 한 트랜잭션으로 처리한다.
     */
    @Transactional
    public RestoredProject restore(String slug, long registeredBy) {
        long projectId = projectSlugResolver.resolveId(slug);
        Instant restoredAt = clock.instant();
        RestorableProject restorable = projectRepository.findRestorable(projectId, registeredBy)
                .orElseThrow(() -> new EntityNotFoundException(PROJECT_NOT_FOUND));
        if (!restorable.isRestorable(restoredAt)) {
            throw new ConflictException(PROJECT_RESTORE_DEADLINE_EXPIRED);
        }
        ApprovalStatus approvalStatus = projectRepository.restore(projectId, restoredAt)
                .orElseThrow(() -> new EntityNotFoundException(PROJECT_NOT_FOUND));
        projectDeletionRepository.markRestored(restorable.deletionId(), registeredBy, restoredAt);
        return new RestoredProject(slug, approvalStatus, restoredAt);
    }

    /**
     * 작성자만 수정할 수 있다.
     */
    private Project findOwnedProject(long projectId, long loginUserId) {
        return projectRepository.findActiveById(projectId)
                .filter(project -> project.isRegisteredBy(loginUserId))
                .orElseThrow(() -> new EntityNotFoundException(PROJECT_NOT_FOUND));
    }

    /**
     * 우아한테크코스 크루와 코치만 프로젝트를 등록할 수 있다.
     */
    private void validateRegistrant(Long registeredBy) {
        userProfileRepository.findByUserId(registeredBy)
                .map(UserProfile::getUserType)
                .filter(ProjectService::isWoowacourseMember)
                .orElseThrow(ProjectRegistrationForbiddenException::new);
    }

    /**
     * 프로젝트 등록자와 팀원은 우아한테크코스 크루나 코치여야 한다.
     */
    private static boolean isWoowacourseMember(UserType userType) {
        return userType == UserType.WOOWACOURSE_CREW || userType == UserType.WOOWACOURSE_COACH;
    }

    /**
     * 같은 리포지토리를 두 프로젝트가 가리킬 수 없다.
     * slug 검사보다 먼저 해, 리포지토리가 겹칠 때 주소 중복이 아니라 리포지토리 중복으로 응답한다.
     */
    private void validateGithubRepositoryNotDuplicated(GithubRepositoryUrl githubRepositoryUrl) {
        if (projectRepository.existsByGithubRepositoryUrl(githubRepositoryUrl)) {
            throw new DuplicateEntityException(PROJECT_DUPLICATE_GITHUB_REPOSITORY);
        }
    }

    /**
     * 수정 중인 프로젝트 자신은 중복으로 보지 않는다. 리포지토리를 그대로 두는 수정이 막히기 때문이다.
     */
    private void validateGithubRepositoryNotDuplicated(GithubRepositoryUrl githubRepositoryUrl, long projectId) {
        if (projectRepository.existsByGithubRepositoryUrlExcluding(githubRepositoryUrl, projectId)) {
            throw new DuplicateEntityException(PROJECT_DUPLICATE_GITHUB_REPOSITORY);
        }
    }

    /**
     * owner가 달라도 리포지토리 이름이 같으면 slug 가 겹치므로, 리포지토리 중복과 따로 검사한다.
     */
    private void validateSlugNotDuplicated(Slug slug) {
        if (projectRepository.existsBySlug(slug)) {
            throw new DuplicateEntityException(PROJECT_DUPLICATE_SLUG);
        }
    }

    /**
     * 중복이 없고, 모든 id가 선택 가능한 태그여야 한다.
     * 없는 id나 비활성 태그는 조회 결과에서 빠지므로 개수로 비교한다.
     */
    private void validateTechTags(List<Long> techTagIds) {
        validateTechTagsNotDuplicated(techTagIds);
        validateTechTagsSelectable(techTagIds);
    }

    /**
     * 이미 달려 있던 태그는 그 사이 비활성화됐더라도 목록에 그대로 둘 수 있다.
     * 비활성화된 태그 하나 때문에 프로젝트 수정 자체가 막히기 때문이다.
     * 새로 추가하는 태그만 선택 가능한지 확인한다.
     */
    private void validateTechTags(List<Long> techTagIds, List<Long> currentTechTagIds) {
        validateTechTagsNotDuplicated(techTagIds);
        validateTechTagsSelectable(techTagIds.stream()
                .filter(techTagId -> !currentTechTagIds.contains(techTagId))
                .toList());
    }

    private void validateTechTagsNotDuplicated(List<Long> techTagIds) {
        if (new HashSet<>(techTagIds).size() != techTagIds.size()) {
            throw new InvalidTechTagException(PROJECT_DUPLICATE_TECH_TAG);
        }
    }

    private void validateTechTagsSelectable(List<Long> techTagIds) {
        if (techTagIds.isEmpty()) {
            return;
        }
        if (techTagRepository.findAllActiveByIds(techTagIds).size() != techTagIds.size()) {
            throw new InvalidTechTagException(PROJECT_INVALID_TECH_TAG);
        }
    }

    /**
     * 썸네일은 선택 입력이다. 입력했다면 본인이 올린 프로젝트 썸네일 용도의 처리 완료 이미지여야 한다.
     * 없는 이미지, 다른 사람의 이미지, 다른 용도의 이미지는 같은 에러로 응답해, 다른 사용자의 미디어 id 존재 여부가 드러나지 않게 한다.
     */
    private void validateThumbnail(Long thumbnailMediaId, Long registeredBy) {
        if (thumbnailMediaId == null) {
            return;
        }
        MediaMetadata thumbnail = findUploadedMedia(thumbnailMediaId, registeredBy, MediaPurpose.PROJECT_THUMBNAIL)
                .orElseThrow(() -> new InvalidThumbnailException(PROJECT_INVALID_THUMBNAIL));
        if (thumbnail.getStatus() != MediaStatus.READY) {
            throw new InvalidThumbnailException(PROJECT_THUMBNAIL_NOT_READY);
        }
    }

    /**
     * 로고는 선택 입력이다. 입력했다면 본인이 올린 프로젝트 로고 용도의 처리 완료 이미지여야 한다.
     * 수정할 때는 로고가 바뀐 경우에만 검사한다. 관리자가 넣어 둔 로고를 수정 화면이 그대로 다시 보내도 막히지 않게 하기 위해서다.
     */
    private void validateLogo(Long logoMediaId, Long uploadedBy) {
        if (logoMediaId == null) {
            return;
        }
        MediaMetadata logo = findUploadedMedia(logoMediaId, uploadedBy, MediaPurpose.PROJECT_LOGO)
                .orElseThrow(() -> new InvalidLogoException(PROJECT_INVALID_LOGO));
        if (logo.getStatus() != MediaStatus.READY) {
            throw new InvalidLogoException(PROJECT_LOGO_NOT_READY);
        }
    }

    /**
     * 본문 이미지는 Markdown 안에 media://{mediaId} 형식으로 참조한다.
     * 참조한 이미지는 모두 등록자가 본문 용도로 올린 처리 완료 이미지여야 한다.
     * 검증하지 않으면 다른 사용자의 비공개 이미지를 본문에 참조해 노출할 수 있다.
     */
    private void validateDescriptionMedia(String descriptionMd, Long registeredBy) {
        for (Long mediaId : DescriptionMediaReferences.extractMediaIds(descriptionMd)) {
            MediaMetadata media = findUploadedMedia(mediaId, registeredBy, MediaPurpose.PROJECT_DESCRIPTION)
                    .orElseThrow(() -> new InvalidDescriptionMediaException(PROJECT_INVALID_DESCRIPTION_MEDIA));
            if (media.getStatus() != MediaStatus.READY) {
                throw new InvalidDescriptionMediaException(PROJECT_DESCRIPTION_MEDIA_NOT_READY);
            }
        }
    }

    private void validateDescriptionMediaUrls(String descriptionMd) {
        if (mediaUrlResolver.containsUnsupportedDescriptionImageReference(descriptionMd)) {
            throw new InvalidDescriptionMediaException(PROJECT_INVALID_DESCRIPTION_MEDIA);
        }
    }

    /**
     * 등록자가 해당 용도로 올린 미디어만 찾는다.
     * 없는 이미지, 다른 사람의 이미지, 다른 용도의 이미지는 모두 비어 있는 결과로 돌려, 다른 사용자의 미디어 id 존재 여부가 드러나지 않게 한다.
     */
    private Optional<MediaMetadata> findUploadedMedia(Long mediaId, Long uploadedBy, MediaPurpose purpose) {
        return mediaMetadataRepository.findById(mediaId)
                .filter(media -> uploadedBy.equals(media.getUploadedBy()))
                .filter(media -> media.getPurpose() == purpose);
    }

    /**
     * 팀원 handle을 사용자 id로 바꾼다. 팀원은 활동 중인 우아한테크코스 크루나 코치여야 한다.
     * handle 조회는 대소문자를 구분하지 않으므로, 대소문자만 다른 handle은 같은 사용자로 조회되어 ProjectMembers 에서 중복으로 걸러진다.
     */
    private Long resolveMemberId(String handle) {
        User member = findUser(handle);
        validateSelectableMember(member);
        return member.getId();
    }

    /**
     * 이미 팀원인 사용자는 그 사이 탈퇴했더라도 목록에 그대로 둘 수 있다.
     * 탈퇴한 팀원 한 명 때문에 프로젝트 수정 자체가 막히기 때문이다.
     * 새로 추가하는 팀원만 활동 중인 크루나 코치인지 확인한다.
     */
    private List<Long> resolveMemberIds(List<String> handles, List<Long> currentMemberIds) {
        return handles.stream()
                .map(handle -> resolveMemberId(handle, currentMemberIds))
                .toList();
    }

    private Long resolveMemberId(String handle, List<Long> currentMemberIds) {
        User member = findUser(handle);
        if (currentMemberIds.contains(member.getId())) {
            return member.getId();
        }
        validateSelectableMember(member);
        return member.getId();
    }

    private User findUser(String handle) {
        return userRepository.findByHandle(handle)
                .orElseThrow(() -> new InvalidProjectMemberException(PROJECT_INVALID_MEMBER));
    }

    private void validateSelectableMember(User member) {
        if (member.getStatus() != UserStatus.ACTIVE) {
            throw new InvalidProjectMemberException(PROJECT_INVALID_MEMBER);
        }
        validateWoowacourseMember(member.getId());
    }

    private void validateWoowacourseMember(Long userId) {
        userProfileRepository.findByUserId(userId)
                .map(UserProfile::getUserType)
                .filter(ProjectService::isWoowacourseMember)
                .orElseThrow(() -> new InvalidProjectMemberException(PROJECT_INVALID_MEMBER));
    }
}
