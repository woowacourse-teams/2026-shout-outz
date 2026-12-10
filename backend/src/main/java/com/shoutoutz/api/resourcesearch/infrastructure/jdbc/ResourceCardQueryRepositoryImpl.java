package com.shoutoutz.api.resourcesearch.infrastructure.jdbc;

import com.shoutoutz.api.resourcesearch.application.resource.ResourceCardQueryRepository;
import com.shoutoutz.api.resourcesearch.application.explore.ProjectResourceCursor;
import com.shoutoutz.api.resourcesearch.application.resource.ResourceCard;
import com.shoutoutz.api.resourcesearch.domain.ResourceSection;
import com.shoutoutz.api.resourcesearch.domain.ResourceTrack;
import com.shoutoutz.api.resourcesearch.infrastructure.pgvector.JdbcResourceSearchRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ResourceCardQueryRepositoryImpl implements ResourceCardQueryRepository {

    static final String CARD_COLUMNS = """
            d.id, d.source, d.title, d.url, d.summary, d.published_at,
            d.extra ->> 'platform' AS platform,
            CASE WHEN d.project_id IS NULL THEN d.extra ->> 'project_name' END AS collected_team_name,
            CASE WHEN d.project_id IS NULL THEN d.repo END AS unlinked_repository,
            p.title AS project_title, p.slug, p.logo_media_id
            """;

    static final String VISIBLE_PROJECT_JOIN = """
            LEFT JOIN projects p
                ON p.id = d.project_id
               AND p.approval_status = 'APPROVED'
               AND p.deleted_at IS NULL
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    @Override
    public List<ResourceCard> findByIds(List<Long> resourceIds) {
        if (resourceIds.isEmpty()) {
            return List.of();
        }
        String sql = """
                SELECT %s
                FROM resource_documents d
                %s
                WHERE d.id IN (:resourceIds)
                  AND d.deleted_at IS NULL
                  %s
                """.formatted(CARD_COLUMNS, VISIBLE_PROJECT_JOIN, JdbcResourceSearchRepository.NOT_REMOVED_BY_REPORT);
        List<ResourceCard> cards = jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("resourceIds", resourceIds),
                (resultSet, rowNumber) -> mapCard(resultSet)
        );
        return inRequestedOrder(resourceIds, cards);
    }

    @Override
    public List<ResourceCard> findRecent(ResourceSection kind, int size) {
        String sql = """
                SELECT %s
                FROM (
                    SELECT d.*,
                           ROW_NUMBER() OVER (
                               PARTITION BY %s
                               ORDER BY d.published_at DESC, d.id DESC
                           ) AS author_rank
                    FROM resource_documents d
                    WHERE d.source IN (:sources)
                      AND d.deleted_at IS NULL
                      AND d.published_at IS NOT NULL
                      AND NULLIF(btrim(d.summary), '') IS NOT NULL
                      %s
                ) d
                %s
                WHERE d.author_rank = 1
                ORDER BY d.published_at DESC, d.id DESC
                LIMIT :size
                """.formatted(CARD_COLUMNS, onePerAuthorKey(kind), JdbcResourceSearchRepository.NOT_REMOVED_BY_REPORT,
                VISIBLE_PROJECT_JOIN);
        return jdbcTemplate.query(
                sql,
                new MapSqlParameterSource()
                        .addValue("sources", kind.sources())
                        .addValue("size", size),
                (resultSet, rowNumber) -> mapCard(resultSet)
        );
    }

    @Override
    public List<ResourceCard> findLatestByProjects(
            List<Long> projectIds,
            ResourceSection section,
            ResourceTrack track,
            ProjectResourceCursor cursor,
            int size
    ) {
        if (projectIds.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource parameters = new MapSqlParameterSource("limit", size);
        String sql = "SELECT " + CARD_COLUMNS + projectResourcesFrom(projectIds, section, track, parameters)
                + afterCursor(cursor, parameters)
                + " ORDER BY d.published_at DESC NULLS LAST, d.id DESC LIMIT :limit";
        return jdbcTemplate.query(sql, parameters, (resultSet, rowNumber) -> mapCard(resultSet));
    }

    @Override
    public long countByProjects(List<Long> projectIds, ResourceSection section, ResourceTrack track) {
        if (projectIds.isEmpty()) {
            return 0;
        }
        MapSqlParameterSource parameters = new MapSqlParameterSource();
        String sql = "SELECT count(*) " + projectResourcesFrom(projectIds, section, track, parameters);
        return jdbcTemplate.queryForObject(sql, parameters, Long.class);
    }

    private String projectResourcesFrom(
            List<Long> projectIds,
            ResourceSection section,
            ResourceTrack track,
            MapSqlParameterSource parameters
    ) {
        String sql = """
                FROM resource_documents d
                %s
                WHERE d.project_id IN (:projectIds)
                  AND p.id IS NOT NULL
                  AND d.source IN (:sources)
                  AND d.deleted_at IS NULL
                  %s
                """.formatted(VISIBLE_PROJECT_JOIN, JdbcResourceSearchRepository.NOT_REMOVED_BY_REPORT);
        parameters.addValue("projectIds", projectIds)
                .addValue("sources", section.sources());
        if (track != null && track != ResourceTrack.ALL) {
            sql += " AND (d.track = :track OR d.track = :commonTrack OR d.track IS NULL)";
            parameters.addValue("track", track.name())
                    .addValue("commonTrack", ResourceTrack.ALL.name());
        }
        return sql;
    }

    /**
     * 정렬이 발행 시각 내림차순(없는 자료는 맨 뒤), ID 내림차순이라 커서 뒤는 세 구간이다.
     * 발행 시각이 더 이른 자료, 발행 시각이 같고 ID가 더 작은 자료, 발행 시각이 없는 자료.
     * 커서가 이미 발행 시각이 없는 구간이면 그 안에서 ID가 더 작은 자료만 남는다.
     */
    private String afterCursor(ProjectResourceCursor cursor, MapSqlParameterSource parameters) {
        if (cursor == null) {
            return "";
        }
        parameters.addValue("cursorId", cursor.resourceId());
        if (cursor.publishedAt() == null) {
            return " AND d.published_at IS NULL AND d.id < :cursorId";
        }
        parameters.addValue("cursorPublishedAt", Timestamp.from(cursor.publishedAt()));
        return """
                 AND (d.published_at < :cursorPublishedAt
                      OR (d.published_at = :cursorPublishedAt AND d.id < :cursorId)
                      OR d.published_at IS NULL)
                """;
    }

    private String onePerAuthorKey(ResourceSection kind) {
        return switch (kind) {
            case BLOG -> "COALESCE('project:' || d.project_id, 'team:' || NULLIF(btrim(d.extra ->> 'project_name'), ''), "
                    + "'repo:' || NULLIF(btrim(d.repo), ''), 'resource:' || d.id)";
            case TALK -> "COALESCE('speaker:' || NULLIF(btrim(d.extra ->> 'speaker'), ''), 'resource:' || d.id)";
            case DOCUMENT -> throw new IllegalArgumentException("최근 자료는 블로그와 테코톡만 조회할 수 있습니다.");
        };
    }

    static ResourceCard mapCard(ResultSet resultSet) throws SQLException {
        return new ResourceCard(
                resultSet.getLong("id"),
                resultSet.getString("source"),
                resultSet.getString("title"),
                resultSet.getString("url"),
                resultSet.getString("summary"),
                toInstant(resultSet.getTimestamp("published_at")),
                resultSet.getString("platform"),
                teamOf(resultSet)
        );
    }

    /**
     * 승인된 프로젝트, 수집 때 저장한 팀 이름, 저장소 이름 순으로 팀을 정한다.
     * 승인 전이거나 삭제된 프로젝트의 자료는 project_id가 있어 뒤의 둘을 읽지 않으므로 팀이 null로 남아 노출되지 않는다.
     */
    private static ResourceCard.Team teamOf(ResultSet resultSet) throws SQLException {
        String projectSlug = resultSet.getString("slug");
        if (projectSlug != null) {
            return new ResourceCard.Team(
                    resultSet.getString("project_title"),
                    projectSlug,
                    resultSet.getObject("logo_media_id", Long.class)
            );
        }
        String collectedTeamName = resultSet.getString("collected_team_name");
        if (collectedTeamName != null && !collectedTeamName.isBlank()) {
            return new ResourceCard.Team(collectedTeamName, null, null);
        }
        return ResourceCard.Team.fromRepository(resultSet.getString("unlinked_repository"));
    }

    private static Instant toInstant(Timestamp timestamp) {
        if (timestamp == null) {
            return null;
        }
        return timestamp.toInstant();
    }

    private List<ResourceCard> inRequestedOrder(List<Long> resourceIds, List<ResourceCard> cards) {
        Map<Long, ResourceCard> cardsById = cards.stream()
                .collect(Collectors.toMap(ResourceCard::resourceId, Function.identity()));
        return resourceIds.stream()
                .map(cardsById::get)
                .filter(Objects::nonNull)
                .toList();
    }
}
