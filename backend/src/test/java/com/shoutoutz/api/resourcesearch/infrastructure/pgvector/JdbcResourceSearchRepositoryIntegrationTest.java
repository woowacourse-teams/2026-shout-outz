package com.shoutoutz.api.resourcesearch.infrastructure.pgvector;

import static com.shoutoutz.api.resourcesearch.support.ResourceSearchFixture.MODEL;
import static com.shoutoutz.api.resourcesearch.support.ResourceSearchFixture.vector;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.shoutoutz.api.resourcesearch.application.search.semantic.ResourceSearchRepository;
import com.shoutoutz.api.resourcesearch.application.search.lexical.LexicalChunk;
import com.shoutoutz.api.resourcesearch.application.dto.RankedResource;
import com.shoutoutz.api.resourcesearch.application.search.semantic.ResourceSearchCandidate;
import com.shoutoutz.api.resourcesearch.application.search.semantic.SearchCandidates;
import com.shoutoutz.api.resourcesearch.domain.ResourceTrack;
import com.shoutoutz.api.resourcesearch.support.ResourceDocumentFixture;
import com.shoutoutz.api.resourcesearch.support.ResourceSearchFixture;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@ActiveProfiles("test")
@SpringBootTest
@Transactional
class JdbcResourceSearchRepositoryIntegrationTest {

    @Autowired
    private ResourceSearchRepository resourceSearchRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ResourceSearchFixture fixture;
    private ResourceDocumentFixture documents;

    @BeforeEach
    void setUp() {
        fixture = new ResourceSearchFixture(jdbcTemplate);
        documents = new ResourceDocumentFixture(jdbcTemplate);
    }

    @Test
    void 코사인_유사도순으로_후보를_제한한다() {
        long distant = fixture.intro(fixture.document(ResourceTrack.BE), vector(0, 1));
        long nearest = fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));
        long middle = fixture.intro(fixture.document(ResourceTrack.BE), vector(0.8f, 0.6f));

        List<ResourceSearchCandidate> result = search(ResourceTrack.BE, 2);

        assertThat(result).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(nearest, middle);
        assertThat(result.getFirst().chunk().similarityScore()).isCloseTo(1, within(0.000001));
        // 점수는 16비트 실수(halfvec)로 계산해 원본 정밀도와 소수 넷째 자리쯤에서 달라진다.
        assertThat(result.getLast().chunk().similarityScore()).isCloseTo(0.8, within(0.001));
        assertThat(result).noneMatch(candidate -> candidate.chunk().chunkId() == distant);
    }

    @Test
    void 트랙은_후보_제한_전에_적용하고_공통과_미분류도_포함한다() {
        fixture.intro(fixture.document(ResourceTrack.FE), vector(1, 0));
        long backend = fixture.intro(fixture.document(ResourceTrack.BE), vector(0.8f, 0.6f));
        long common = fixture.intro(fixture.document(ResourceTrack.ALL), vector(0.6f, 0.8f));
        long unknown = fixture.intro(fixture.document(null), vector(0, 1));

        List<ResourceSearchCandidate> result = search(ResourceTrack.BE, 3);

        assertThat(result).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(backend, common, unknown);
        assertThat(result).extracting(ResourceSearchCandidate::track).containsExactly(ResourceTrack.BE, ResourceTrack.ALL, null);
    }

    @Test
    void ALL과_null_요청은_모든_트랙을_검색한다() {
        for (ResourceTrack track : List.of(ResourceTrack.BE, ResourceTrack.FE, ResourceTrack.AN, ResourceTrack.ALL)) {
            fixture.intro(fixture.document(track), vector(1, 0));
        }
        fixture.intro(fixture.document(null), vector(1, 0));

        assertThat(search(ResourceTrack.ALL, 10)).hasSize(5);
        assertThat(search(null, 10)).hasSize(5);
    }

    @Test
    void 삭제된_문서와_조각_및_다른_모델을_제외한다() {
        long deletedDocument = fixture.document(ResourceTrack.BE);
        fixture.intro(deletedDocument, vector(1, 0));
        jdbcTemplate.update("UPDATE resource_documents SET deleted_at = now() WHERE id = ?", deletedDocument);
        long deletedChunk = fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));
        jdbcTemplate.update("UPDATE resource_chunks SET deleted_at = now() WHERE id = ?", deletedChunk);
        fixture.chunk(fixture.document(ResourceTrack.BE), 0, "intro", "다른 모델", vector(1, 0), "other@1024");
        long available = fixture.intro(fixture.document(ResourceTrack.BE), vector(0, 1));

        assertThat(search(ResourceTrack.BE, 10)).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(available);
    }

    @Test
    void 제보로_삭제가_승인된_자료는_제외하고_대기와_거절된_제보의_자료는_남긴다() {
        long accepted = fixture.document(ResourceTrack.BE);
        fixture.intro(accepted, vector(1, 0));
        documents.removalReport(accepted, "ACCEPTED");
        long open = fixture.document(ResourceTrack.BE);
        long openChunk = fixture.intro(open, vector(1, 0));
        documents.removalReport(open, "OPEN");
        long rejected = fixture.document(ResourceTrack.BE);
        long rejectedChunk = fixture.intro(rejected, vector(1, 0));
        documents.removalReport(rejected, "REJECTED");

        assertThat(search(ResourceTrack.BE, 10)).extracting(candidate -> candidate.chunk().chunkId())
                .containsExactly(openChunk, rejectedChunk);
    }

    @Test
    void 원본_식별자와_문서_메타데이터를_반환하고_null을_보존한다() {
        long connected = fixture.document("github-pr", ResourceTrack.BE, 42L, "example/backend", "연결된 자료");
        fixture.intro(connected, vector(1, 0));
        fixture.intro(fixture.document("blog-post", null, null, null, "독립 블로그"), vector(0, 1));

        List<ResourceSearchCandidate> result = search(null, 10);

        ResourceSearchCandidate first = result.getFirst();
        assertThat(first.documentId()).isEqualTo(connected);
        assertThat(first.projectId()).isEqualTo(42L);
        assertThat(first.repo()).isEqualTo("example/backend");
        assertThat(first.externalKey()).isEqualTo(jdbcTemplate.queryForObject(
                "SELECT external_key FROM resource_documents WHERE id = ?", String.class, connected));
        assertThat(first.source()).isEqualTo("github-pr");
        assertThat(first.title()).isEqualTo("연결된 자료");
        assertThat(first.url()).startsWith("https://example.com/");
        ResourceSearchCandidate last = result.getLast();
        assertThat(last.projectId()).isNull();
        assertThat(last.repo()).isNull();
        assertThat(last.summary()).isNull();
        assertThat(last.track()).isNull();
    }

    @Test
    void 같은_유사도는_조각_ID순으로_반환한다() {
        long first = fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));
        long second = fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));

        assertThat(search(null, 10)).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(first, second);
    }

    @Test
    void 벡터의_크기가_달라도_방향이_같으면_유사도는_같다() {
        fixture.intro(fixture.document(ResourceTrack.BE), vector(4, 0));

        assertThat(resourceSearchRepository.findCandidates(vector(2, 0), MODEL, null, 1, List.of()).nearest()
                .getFirst().chunk().similarityScore()).isCloseTo(1, within(0.000001));
    }

    @Test
    void 색인할_조각을_본문과_트랙과_함께_ID순으로_읽는다() {
        long beDocument = fixture.document("blog-post", ResourceTrack.BE, 42L, "example/repo", "캐시 기록");
        long beChunk = fixture.chunk(beDocument, 0, "intro", "캐시 무효화", vector(1, 0), MODEL);
        long unclassifiedDocument = fixture.document(null);
        long unclassifiedChunk = fixture.chunk(unclassifiedDocument, 0, "intro", "분산 락", vector(1, 0), MODEL);
        String unclassifiedSource = jdbcTemplate.queryForObject(
                "SELECT source FROM resource_documents WHERE id = ?", String.class, unclassifiedDocument);

        assertThat(resourceSearchRepository.findLexicalChunks(MODEL)).containsExactly(
                new LexicalChunk(beChunk, "캐시 무효화", ResourceTrack.BE, new RankedResource(beDocument, 42L, "blog-post")),
                new LexicalChunk(unclassifiedChunk, "분산 락", null,
                        new RankedResource(unclassifiedDocument, null, unclassifiedSource))
        );
    }

    @Test
    void 색인할_조각에서_삭제된_문서와_조각_및_다른_모델을_제외한다() {
        long deletedDocument = fixture.document(ResourceTrack.BE);
        fixture.intro(deletedDocument, vector(1, 0));
        jdbcTemplate.update("UPDATE resource_documents SET deleted_at = now() WHERE id = ?", deletedDocument);
        long deletedChunk = fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));
        jdbcTemplate.update("UPDATE resource_chunks SET deleted_at = now() WHERE id = ?", deletedChunk);
        fixture.chunk(fixture.document(ResourceTrack.BE), 0, "intro", "다른 모델", vector(1, 0), "other@1024");
        long available = fixture.intro(fixture.document(ResourceTrack.BE), vector(0, 1));

        assertThat(resourceSearchRepository.findLexicalChunks(MODEL))
                .extracting(LexicalChunk::chunkId).containsExactly(available);
    }

    @Test
    void 색인할_조각에서_제보로_삭제가_승인된_자료를_제외한다() {
        long accepted = fixture.document(ResourceTrack.BE);
        fixture.intro(accepted, vector(1, 0));
        documents.removalReport(accepted, "ACCEPTED");
        long open = fixture.document(ResourceTrack.BE);
        long openChunk = fixture.intro(open, vector(1, 0));
        documents.removalReport(open, "OPEN");

        assertThat(resourceSearchRepository.findLexicalChunks(MODEL))
                .extracting(LexicalChunk::chunkId).containsExactly(openChunk);
    }

    @Test
    void 색인할_조각에서_본문이_공백뿐인_조각을_제외한다() {
        fixture.chunk(fixture.document(ResourceTrack.BE), 0, "intro", "   ", vector(1, 0), MODEL);
        long available = fixture.intro(fixture.document(ResourceTrack.BE), vector(0, 1));

        assertThat(resourceSearchRepository.findLexicalChunks(MODEL))
                .extracting(LexicalChunk::chunkId).containsExactly(available);
    }

    @Test
    void 색인할_조각에서_본문이_개행과_탭뿐인_조각을_제외한다() {
        fixture.chunk(fixture.document(ResourceTrack.BE), 0, "intro", "\n\t", vector(1, 0), MODEL);
        long available = fixture.intro(fixture.document(ResourceTrack.BE), vector(0, 1));

        assertThat(resourceSearchRepository.findLexicalChunks(MODEL))
                .extracting(LexicalChunk::chunkId).containsExactly(available);
    }

    @Test
    void 색인할_조각에서_트랙을_알_수_없는_조각만_제외한다() {
        long unknownDocument = fixture.document(ResourceTrack.BE);
        fixture.intro(unknownDocument, vector(1, 0));
        jdbcTemplate.update("UPDATE resource_chunks SET track = 'UNKNOWN' WHERE document_id = ?", unknownDocument);
        long available = fixture.intro(fixture.document(ResourceTrack.BE), vector(0, 1));

        assertThat(resourceSearchRepository.findLexicalChunks(MODEL))
                .extracting(LexicalChunk::chunkId).containsExactly(available);
    }

    @Test
    void 단어_검색이_찾은_조각_중_가까운_조각에_없는_것을_문서_정보와_유사도와_함께_읽는다() {
        long nearDocument = fixture.document(ResourceTrack.BE);
        long near = fixture.chunk(nearDocument, 0, "intro", "캐시 적재", vector(1, 0), MODEL);
        long farDocument = fixture.document(ResourceTrack.FE);
        long far = fixture.chunk(farDocument, 0, "intro", "캐시 무효화", vector(0.8f, 0.6f), MODEL);

        SearchCandidates result = resourceSearchRepository.findCandidates(vector(1, 0), MODEL, null, 1, List.of(near, far));

        assertThat(result.nearest()).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(near);
        assertThat(result.lexicalOnly()).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(far);
        ResourceSearchCandidate lexicalOnly = result.lexicalOnly().getFirst();
        assertThat(lexicalOnly.documentId()).isEqualTo(farDocument);
        assertThat(lexicalOnly.track()).isEqualTo(ResourceTrack.FE);
        assertThat(lexicalOnly.chunk().text()).isEqualTo("캐시 무효화");
        assertThat(lexicalOnly.chunk().similarityScore()).isCloseTo(0.8, within(0.001));
    }

    @Test
    void 단어_검색이_찾은_조각은_트랙_조건과_상관없이_읽는다() {
        long frontend = fixture.intro(fixture.document(ResourceTrack.FE), vector(0, 1));
        fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));

        SearchCandidates result = resourceSearchRepository.findCandidates(
                vector(1, 0), MODEL, ResourceTrack.BE, 10, List.of(frontend)
        );

        assertThat(result.lexicalOnly()).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(frontend);
    }

    @Test
    void 단어_검색이_찾은_조각에서_삭제된_문서와_조각_및_다른_모델을_제외한다() {
        long deletedDocument = fixture.document(ResourceTrack.BE);
        long chunkOfDeletedDocument = fixture.intro(deletedDocument, vector(1, 0));
        jdbcTemplate.update("UPDATE resource_documents SET deleted_at = now() WHERE id = ?", deletedDocument);
        long deletedChunk = fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));
        jdbcTemplate.update("UPDATE resource_chunks SET deleted_at = now() WHERE id = ?", deletedChunk);
        long otherModel = fixture.chunk(fixture.document(ResourceTrack.BE), 0, "intro", "다른 모델", vector(1, 0), "other@1024");
        long available = fixture.intro(fixture.document(ResourceTrack.BE), vector(0, 1));
        fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));

        SearchCandidates result = resourceSearchRepository.findCandidates(
                vector(1, 0), MODEL, null, 1, List.of(chunkOfDeletedDocument, deletedChunk, otherModel, available)
        );

        assertThat(result.lexicalOnly()).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(available);
    }

    @Test
    void 단어_검색이_찾은_조각에서_제보로_삭제가_승인된_자료를_제외한다() {
        long accepted = fixture.document(ResourceTrack.BE);
        long acceptedChunk = fixture.intro(accepted, vector(0, 1));
        documents.removalReport(accepted, "ACCEPTED");
        long openChunk = fixture.intro(fixture.document(ResourceTrack.BE), vector(0, 1));
        fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));

        SearchCandidates result = resourceSearchRepository.findCandidates(
                vector(1, 0), MODEL, null, 1, List.of(acceptedChunk, openChunk)
        );

        assertThat(result.lexicalOnly()).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(openChunk);
    }

    @Test
    void 단어_검색이_찾은_조각이_없으면_가까운_조각만_읽는다() {
        fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));

        SearchCandidates result = resourceSearchRepository.findCandidates(vector(1, 0), MODEL, null, 10, List.of());

        assertThat(result.nearest()).hasSize(1);
        assertThat(result.lexicalOnly()).isEmpty();
    }

    @Test
    void 해당_모델의_후보가_없으면_빈_목록을_반환한다() {
        assertThat(search(null, 10)).isEmpty();
    }

    @Test
    void 알수없는_DB_트랙을_미분류로_숨기지_않는다() {
        long documentId = fixture.document(ResourceTrack.BE);
        fixture.intro(documentId, vector(1, 0));
        jdbcTemplate.update("UPDATE resource_documents SET track = 'UNKNOWN' WHERE id = ?", documentId);
        jdbcTemplate.update("UPDATE resource_chunks SET track = 'UNKNOWN' WHERE document_id = ?", documentId);

        assertThatThrownBy(() -> search(null, 10))
                .isInstanceOf(InvalidDataAccessApiUsageException.class)
                .hasCauseInstanceOf(IllegalArgumentException.class)
                .hasRootCauseMessage("지원하지 않는 자료 트랙입니다: UNKNOWN");
    }

    @Test
    void 차원과_영벡터_및_유한하지_않은_벡터를_거절한다() {
        assertThatThrownBy(() -> resourceSearchRepository.findCandidates(new float[2], MODEL, null, 1, List.of()))
                .isInstanceOf(InvalidDataAccessApiUsageException.class)
                .hasCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resourceSearchRepository.findCandidates(new float[1024], MODEL, null, 1, List.of()))
                .isInstanceOf(InvalidDataAccessApiUsageException.class)
                .hasCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resourceSearchRepository.findCandidates(vector(Float.NaN, 0), MODEL, null, 1, List.of()))
                .isInstanceOf(InvalidDataAccessApiUsageException.class)
                .hasCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resourceSearchRepository.findCandidates(vector(Float.POSITIVE_INFINITY, 0), MODEL, null, 1, List.of()))
                .isInstanceOf(InvalidDataAccessApiUsageException.class)
                .hasCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 조회를_마치면_호출자가_같은_트랜잭션에_걸어_둔_제한_시간으로_되돌린다() {
        fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));
        jdbcTemplate.execute("SET LOCAL statement_timeout = '750ms'");

        search(null, 10);

        assertThat(jdbcTemplate.queryForObject("SELECT current_setting('statement_timeout')", String.class))
                .isEqualTo("750ms");
    }

    @Test
    void 가까운_조각을_저장한_반정밀도_벡터_열의_인덱스로_찾는다() {
        fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));

        search(null, 10);

        assertThat(scans("resource_chunks_embedding_half_col_idx")).isPositive();
        assertThat(scans("resource_chunks_embedding_half_idx")).isZero();
    }

    @Test
    void 조회는_행_밖에_저장된_원본_벡터를_읽지_않는다() {
        fixture.intro(fixture.document(ResourceTrack.BE), incompressibleVector(1));
        long lexicalOnly = fixture.intro(fixture.document(ResourceTrack.BE), incompressibleVector(2));
        long before = toastBlocksFetched();

        SearchCandidates result = resourceSearchRepository.findCandidates(
                incompressibleVector(1), MODEL, null, 1, List.of(lexicalOnly));

        // 가까운 조각은 근사 탐색이라 테스트 DB의 인덱스 상태에 따라 달라질 수 있어, ID로 읽는 조각으로 거리 계산이 일어났음을 확인한다.
        assertThat(result.lexicalOnly()).extracting(candidate -> candidate.chunk().chunkId()).containsExactly(lexicalOnly);
        assertThat(toastBlocksFetched()).isEqualTo(before);
    }

    @Test
    void 조회를_마치면_같은_트랜잭션의_탐색_설정을_되돌린다() {
        fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));

        search(null, 10);

        assertThat(setting("hnsw.ef_search")).isEqualTo("40");
        assertThat(setting("hnsw.iterative_scan")).isEqualTo("off");
        assertThat(setting("enable_sort")).isEqualTo("on");
        assertThat(setting("jit")).isEqualTo("on");
    }

    @Test
    void 조회를_마치면_호출자가_같은_트랜잭션에_걸어_둔_탐색_설정으로_되돌린다() {
        fixture.intro(fixture.document(ResourceTrack.BE), vector(1, 0));
        jdbcTemplate.execute("SET LOCAL hnsw.ef_search = 77");
        jdbcTemplate.execute("SET LOCAL hnsw.iterative_scan = strict_order");
        jdbcTemplate.execute("SET LOCAL enable_sort = off");
        jdbcTemplate.execute("SET LOCAL jit = off");

        search(null, 10);

        assertThat(setting("hnsw.ef_search")).isEqualTo("77");
        assertThat(setting("hnsw.iterative_scan")).isEqualTo("strict_order");
        assertThat(setting("enable_sort")).isEqualTo("off");
        assertThat(setting("jit")).isEqualTo("off");
    }

    @Test
    void 조각을_넣으면_반정밀도_벡터가_원본에서_계산되어_함께_저장된다() {
        long chunkId = fixture.intro(fixture.document(ResourceTrack.BE), vector(0.8f, 0.6f));

        Boolean same = jdbcTemplate.queryForObject(
                "SELECT embedding_half = embedding::halfvec(1024) FROM resource_chunks WHERE id = ?",
                Boolean.class,
                chunkId
        );

        assertThat(same).isTrue();
    }

    private List<ResourceSearchCandidate> search(ResourceTrack track, int limit) {
        return resourceSearchRepository.findCandidates(vector(1, 0), MODEL, track, limit, List.of()).nearest();
    }

    private Long scans(String indexName) {
        return jdbcTemplate.queryForObject("SELECT pg_stat_get_xact_numscans(?::regclass)", Long.class, indexName);
    }

    // 이 트랜잭션이 조각 테이블의 행 밖 저장 공간(TOAST)에서 읽은 블록 수
    private Long toastBlocksFetched() {
        return jdbcTemplate.queryForObject("""
                SELECT pg_stat_get_xact_blocks_fetched(reltoastrelid)
                FROM pg_class
                WHERE relname = 'resource_chunks'
                """, Long.class);
    }

    // 0이 많은 벡터는 압축되어 행 안에 남는다. 실제 임베딩처럼 압축되지 않아 행 밖에 저장되는 벡터를 만든다.
    private float[] incompressibleVector(long seed) {
        Random random = new Random(seed);
        float[] values = new float[1024];
        for (int index = 0; index < values.length; index++) {
            values[index] = random.nextFloat() - 0.5f;
        }
        return values;
    }

    private String setting(String name) {
        return jdbcTemplate.queryForObject("SELECT current_setting(?)", String.class, name);
    }
}
